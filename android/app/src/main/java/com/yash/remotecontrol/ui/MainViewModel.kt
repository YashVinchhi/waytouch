package com.yash.remotecontrol.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yash.remotecontrol.core.PrefsManager
import com.yash.remotecontrol.data.remote.WayTouchClient
import com.yash.remotecontrol.domain.model.ConnectionState
import com.yash.remotecontrol.domain.model.RemoteApp
import com.yash.remotecontrol.domain.model.RemoteService
import com.yash.remotecontrol.domain.model.SysStats
import com.yash.remotecontrol.domain.model.ThemeMode
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

enum class NavTab(val label: String) {
    TRACKPAD("Pad"),
    APPS("Apps"),
    SERVICES("Services"),
    KEYBOARD("Keys"),
    MONITOR("Monitor")
}

data class MainUiState(
    val host: String = PrefsManager.DEFAULT_HOST,
    val sfxEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val trackpadSensitivity: Float = 1.45f,
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val connectionState: ConnectionState = ConnectionState.CHECKING,
    val connectionLabel: String = "Checking host...",
    val selectedTab: NavTab = NavTab.TRACKPAD,
    val apps: List<RemoteApp> = emptyList(),
    val appsLoading: Boolean = false,
    val appsError: String? = null,
    val appIcons: Map<String, Bitmap> = emptyMap(),
    val services: List<RemoteService> = emptyList(),
    val servicesLoading: Boolean = false,
    val servicesError: String? = null,
    val serviceFavicons: Map<String, Bitmap> = emptyMap(),
    val sysStats: SysStats = SysStats(),
    val statsOnline: Boolean = false,
    val showSettingsSheet: Boolean = false
)

sealed interface UiEvent {
    data class ShowMessage(val message: String, val isError: Boolean = false) : UiEvent
    data object UnlockSuccess : UiEvent
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PrefsManager(application)
    private val client = WayTouchClient()

    private val _uiState = MutableStateFlow(
        MainUiState(
            host = prefs.host,
            sfxEnabled = prefs.sfxEnabled,
            hapticsEnabled = prefs.hapticsEnabled,
            trackpadSensitivity = prefs.trackpadSensitivity,
            themeMode = prefs.themeMode
        )
    )
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var statsJob: Job? = null

    init {
        checkConnection()
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        when (tab) {
            NavTab.APPS -> refreshApps()
            NavTab.SERVICES -> refreshServices()
            NavTab.MONITOR -> startStatsPolling()
            else -> stopStatsPolling()
        }
        if (tab != NavTab.MONITOR) {
            stopStatsPolling()
        }
    }

    fun openSettings() {
        _uiState.update { it.copy(showSettingsSheet = true) }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettingsSheet = false) }
    }

    fun updateHost(newHost: String) {
        val cleaned = newHost.trim().ifBlank { PrefsManager.DEFAULT_HOST }
        prefs.host = cleaned
        _uiState.update { it.copy(host = cleaned) }
        checkConnection()
        when (_uiState.value.selectedTab) {
            NavTab.APPS -> refreshApps()
            NavTab.SERVICES -> refreshServices()
            else -> Unit
        }
    }

    fun toggleSfx() {
        val next = !_uiState.value.sfxEnabled
        prefs.sfxEnabled = next
        _uiState.update { it.copy(sfxEnabled = next) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.hapticsEnabled = enabled
        _uiState.update { it.copy(hapticsEnabled = enabled) }
    }

    fun setTrackpadSensitivity(value: Float) {
        prefs.trackpadSensitivity = value
        _uiState.update { it.copy(trackpadSensitivity = prefs.trackpadSensitivity) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.themeMode = mode
        _uiState.update { it.copy(themeMode = mode) }
    }

    fun checkConnection() {
        val host = _uiState.value.host
        _uiState.update {
            it.copy(
                connectionState = ConnectionState.CHECKING,
                connectionLabel = "Connecting..."
            )
        }
        viewModelScope.launch {
            val result = client.fetchServices(host)
            result.onSuccess { list ->
                val runningCount = list.count { it.running }
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.ONLINE,
                        connectionLabel = "Online • $runningCount/${list.size} services"
                    )
                }
            }.onFailure {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.OFFLINE,
                        connectionLabel = "Offline • Tap to edit IP"
                    )
                }
            }
        }
    }

    fun sendMouseMove(dx: Int, dy: Int) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.sendUdp(host, 1, dx, dy, 0)
        }
    }

    fun sendMouseClick(isRight: Boolean, state: Int = 2) {
        val host = _uiState.value.host
        val type = if (isRight) 3 else 2
        viewModelScope.launch {
            client.sendUdp(host, type, 0, 0, state)
        }
    }

    fun sendScroll(deltaY: Int = 0, deltaX: Int = 0) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.sendUdp(host, 4, deltaY, deltaX, 0)
        }
    }

    fun sendText(text: String) {
        if (text.isEmpty()) return
        val host = _uiState.value.host
        viewModelScope.launch {
            client.postJson(host, "/type", JSONObject().put("text", text))
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("Type failed: ${err.message}", isError = true))
                }
        }
    }

    fun sendKey(combo: String) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.postJson(host, "/key", JSONObject().put("key", combo))
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("Key failed: ${err.message}", isError = true))
                }
        }
    }

    fun unlockPc(password: String) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.postJson(host, "/unlock", JSONObject().put("password", password))
                .onSuccess {
                    _events.tryEmit(UiEvent.UnlockSuccess)
                    _events.tryEmit(UiEvent.ShowMessage("PC Unlocked!"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("Unlock failed: ${err.message}", isError = true))
                }
        }
    }

    fun refreshApps() {
        val host = _uiState.value.host
        _uiState.update { it.copy(appsLoading = true, appsError = null) }
        viewModelScope.launch {
            client.fetchApps(host)
                .onSuccess { apps ->
                    _uiState.update {
                        it.copy(
                            apps = apps,
                            appsLoading = false,
                            appsError = null,
                            connectionState = ConnectionState.ONLINE
                        )
                    }
                    apps.forEach { app ->
                        if (app.iconName.isNotBlank() && !_uiState.value.appIcons.containsKey(app.iconName)) {
                            launch {
                                val bmp = client.fetchAppIcon(host, app.iconName)
                                if (bmp != null) {
                                    _uiState.update { state ->
                                        state.copy(appIcons = state.appIcons + (app.iconName to bmp))
                                    }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            appsLoading = false,
                            appsError = "Could not load apps from $host:9877 (${err.message ?: "Network error"})"
                        )
                    }
                }
        }
    }

    fun launchApp(app: RemoteApp) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.postJson(host, "/app", JSONObject().put("cmd", app.cmd))
                .onSuccess {
                    _events.tryEmit(UiEvent.ShowMessage("Launched ${app.name}"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("Launch failed: ${err.message}", isError = true))
                }
        }
    }

    fun refreshServices() {
        val host = _uiState.value.host
        _uiState.update { it.copy(servicesLoading = true, servicesError = null) }
        viewModelScope.launch {
            client.fetchServices(host)
                .onSuccess { list ->
                    val runningCount = list.count { it.running }
                    _uiState.update {
                        it.copy(
                            services = list,
                            servicesLoading = false,
                            servicesError = null,
                            connectionState = ConnectionState.ONLINE,
                            connectionLabel = "Online • $runningCount/${list.size} services"
                        )
                    }
                    list.forEach { svc ->
                        if (svc.url.isNotBlank() && !_uiState.value.serviceFavicons.containsKey(svc.url)) {
                            launch {
                                val bmp = client.fetchServiceFavicon(svc.url)
                                if (bmp != null) {
                                    _uiState.update { state ->
                                        state.copy(serviceFavicons = state.serviceFavicons + (svc.url to bmp))
                                    }
                                }
                            }
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            servicesLoading = false,
                            servicesError = "Could not reach $host:9877 (${err.message ?: "Network error"})",
                            connectionState = ConnectionState.OFFLINE,
                            connectionLabel = "Offline • Tap to edit IP"
                        )
                    }
                }
        }
    }

    fun toggleService(service: RemoteService) {
        val host = _uiState.value.host
        val action = if (service.running) "stop" else "start"
        viewModelScope.launch {
            client.postJson(
                host,
                "/service",
                JSONObject().put("unit", service.unit).put("action", action)
            ).onSuccess {
                _events.tryEmit(UiEvent.ShowMessage("${service.name}: ${action}ed"))
                delay(450)
                refreshServices()
            }.onFailure { err ->
                _events.tryEmit(UiEvent.ShowMessage("Action failed: ${err.message}", isError = true))
            }
        }
    }

    fun killProcess(pid: Int, name: String) {
        val host = _uiState.value.host
        viewModelScope.launch {
            client.killProcess(host, pid)
                .onSuccess {
                    _events.tryEmit(UiEvent.ShowMessage("Ended $name (PID $pid)"))
                }
                .onFailure { err ->
                    _events.tryEmit(UiEvent.ShowMessage("Kill failed: ${err.message}", isError = true))
                }
        }
    }

    private fun startStatsPolling() {
        if (statsJob?.isActive == true) return
        statsJob = viewModelScope.launch {
            while (isActive) {
                val host = _uiState.value.host
                client.fetchSysStats(host)
                    .onSuccess { stats ->
                        _uiState.update { it.copy(sysStats = stats, statsOnline = true) }
                    }
                    .onFailure {
                        _uiState.update { it.copy(statsOnline = false) }
                    }
                delay(1000)
            }
        }
    }

    private fun stopStatsPolling() {
        statsJob?.cancel()
        statsJob = null
    }

    override fun onCleared() {
        stopStatsPolling()
        super.onCleared()
    }
}
