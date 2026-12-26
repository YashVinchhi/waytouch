package com.yash.remotecontrol

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.yash.remotecontrol.ui.MainViewModel
import com.yash.remotecontrol.ui.NavTab
import com.yash.remotecontrol.ui.UiEvent
import com.yash.remotecontrol.ui.components.FigmaBottomNavBar
import com.yash.remotecontrol.ui.components.SettingsSheet
import com.yash.remotecontrol.ui.components.TopControlBar
import com.yash.remotecontrol.ui.screens.AppsScreen
import com.yash.remotecontrol.ui.screens.KeyboardScreen
import com.yash.remotecontrol.ui.screens.MonitorScreen
import com.yash.remotecontrol.ui.screens.ServicesScreen
import com.yash.remotecontrol.ui.screens.TrackpadScreen
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors
import com.yash.remotecontrol.ui.theme.WayTouchTheme
import java.util.concurrent.TimeUnit

class MainActivity : AppCompatActivity() {

    private val viewModel: MainViewModel by viewModels()
    private lateinit var feedback: FeedbackManager

    private val idleHandler = Handler(Looper.getMainLooper())
    private var isPowerSaveMode by mutableStateOf(false)
    private val idleRunnable = Runnable {
        isPowerSaveMode = true
        window.attributes = window.attributes.apply { screenBrightness = 0.01f }
    }
    private var lastVolumeUpTime = 0L
    private var lastTickTime = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(Intent(this, PhoneControlService::class.java))
        } else {
            startService(Intent(this, PhoneControlService::class.java))
        }

        feedback = FeedbackManager(this)
        resetIdleTimer()

        val work = PeriodicWorkRequestBuilder<ServiceCheckWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "service_check",
            ExistingPeriodicWorkPolicy.KEEP,
            work
        )

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            feedback.sfxEnabled = uiState.sfxEnabled
            feedback.hapticsEnabled = uiState.hapticsEnabled

            WayTouchTheme(themeMode = uiState.themeMode) {
                WayTouchApp(
                    viewModel = viewModel,
                    feedback = feedback,
                    isPowerSave = isPowerSaveMode,
                    onExitPowerSave = { exitPowerSaveMode() },
                    onRequestUnlock = { authenticateAndUnlock() },
                    onOpenUrl = { url ->
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        } catch (_: Exception) {
                        }
                    },
                    onOpenAod = {
                        val intent = Intent(this, AodActivity::class.java).apply {
                            putExtra("server_ip", uiState.host)
                        }
                        startActivity(intent)
                    }
                )
            }
        }
    }

    private fun authenticateAndUnlock() {
        val executor = ContextCompat.getMainExecutor(this)
        val prompt = BiometricPrompt(
            this,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val pass = getSharedPreferences("rc_prefs", MODE_PRIVATE).getString("pc_pass", "") ?: ""
                    viewModel.unlockPc(pass)
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    feedback.playError()
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock PC")
            .setSubtitle("Authenticate with fingerprint to unlock your laptop")
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            val now = System.currentTimeMillis()
            if (isPowerSaveMode && now - lastVolumeUpTime < 450L) {
                exitPowerSaveMode()
                return true
            }
            lastVolumeUpTime = now
            viewModel.sendKey("volumeup")
            return true
        } else if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            viewModel.sendKey("volumedown")
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (ev != null && (ev.action == MotionEvent.ACTION_DOWN || ev.action == MotionEvent.ACTION_MOVE)) {
            if (isPowerSaveMode) {
                exitPowerSaveMode()
                return true
            }
            resetIdleTimer()
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetIdleTimer() {
        idleHandler.removeCallbacks(idleRunnable)
        idleHandler.postDelayed(idleRunnable, 60_000L)
    }

    private fun exitPowerSaveMode() {
        if (isPowerSaveMode) {
            isPowerSaveMode = false
            window.attributes = window.attributes.apply {
                screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
        }
        resetIdleTimer()
    }

    override fun onResume() {
        super.onResume()
        resetIdleTimer()
    }

    override fun onPause() {
        idleHandler.removeCallbacks(idleRunnable)
        super.onPause()
    }
}

@Composable
private fun WayTouchApp(
    viewModel: MainViewModel,
    feedback: FeedbackManager,
    isPowerSave: Boolean,
    onExitPowerSave: () -> Unit,
    onRequestUnlock: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onOpenAod: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val colors = LocalWayTouchColors.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> {
                    if (event.isError) feedback.playError() else feedback.playSuccess()
                    snackbarHostState.showSnackbar(event.message)
                }
                UiEvent.UnlockSuccess -> feedback.playUnlock()
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = colors.bg,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                TopControlBar(
                    host = uiState.host,
                    connectionState = uiState.connectionState,
                    connectionLabel = uiState.connectionLabel,
                    sfxEnabled = uiState.sfxEnabled,
                    onHostClick = {
                        feedback.playTap()
                        viewModel.openSettings()
                    },
                    onToggleSfx = {
                        viewModel.toggleSfx()
                        if (!uiState.sfxEnabled) feedback.playTap()
                    },
                    onOpenSettings = {
                        feedback.playTap()
                        viewModel.openSettings()
                    },
                    onUnlockClick = {
                        feedback.playTap()
                        onRequestUnlock()
                    }
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp)
                ) {
                    Crossfade(
                        targetState = uiState.selectedTab,
                        animationSpec = tween(durationMillis = 180),
                        label = "tabCrossfade"
                    ) { tab ->
                        when (tab) {
                            NavTab.TRACKPAD -> TrackpadScreen(
                                sensitivity = uiState.trackpadSensitivity,
                                onMove = { dx, dy -> viewModel.sendMouseMove(dx, dy) },
                                onScroll = { dy, dx -> viewModel.sendScroll(dy, dx) },
                                onLeftClick = { state -> viewModel.sendMouseClick(isRight = false, state = state) },
                                onRightClick = { viewModel.sendMouseClick(isRight = true, state = 2) },
                                onSendText = { txt -> viewModel.sendText(txt) },
                                onTapFeedback = { feedback.playTap() },
                                onRightClickFeedback = { feedback.playRightClick() },
                                onTickFeedback = { feedback.playTick() }
                            )

                            NavTab.APPS -> AppsScreen(
                                apps = uiState.apps,
                                appIcons = uiState.appIcons,
                                isLoading = uiState.appsLoading,
                                errorMessage = uiState.appsError,
                                onLaunchApp = { app ->
                                    feedback.playTap()
                                    viewModel.launchApp(app)
                                },
                                onRefresh = {
                                    feedback.playTap()
                                    viewModel.refreshApps()
                                },
                                onOpenSettings = {
                                    feedback.playTap()
                                    viewModel.openSettings()
                                }
                            )

                            NavTab.SERVICES -> ServicesScreen(
                                services = uiState.services,
                                favicons = uiState.serviceFavicons,
                                isLoading = uiState.servicesLoading,
                                errorMessage = uiState.servicesError,
                                onToggleService = { svc ->
                                    feedback.playTap()
                                    viewModel.toggleService(svc)
                                },
                                onOpenUrl = { url ->
                                    feedback.playTap()
                                    onOpenUrl(url)
                                },
                                onRefresh = {
                                    feedback.playTap()
                                    viewModel.refreshServices()
                                },
                                onOpenSettings = {
                                    feedback.playTap()
                                    viewModel.openSettings()
                                }
                            )

                            NavTab.KEYBOARD -> KeyboardScreen(
                                onSendText = { txt -> viewModel.sendText(txt) },
                                onSendKey = { combo -> viewModel.sendKey(combo) },
                                onTapFeedback = { feedback.playTap() }
                            )

                            NavTab.MONITOR -> MonitorScreen(
                                stats = uiState.sysStats,
                                isOnline = uiState.statsOnline,
                                onKillProcess = { pid, name ->
                                    feedback.playTap()
                                    viewModel.killProcess(pid, name)
                                },
                                onOpenAod = {
                                    feedback.playTap()
                                    onOpenAod()
                                }
                            )
                        }
                    }
                }

                FigmaBottomNavBar(
                    selectedTab = uiState.selectedTab,
                    onSelectTab = { tab ->
                        feedback.playTabSwitch()
                        viewModel.selectTab(tab)
                    }
                )
            }
        }

        if (uiState.showSettingsSheet) {
            SettingsSheet(
                currentHost = uiState.host,
                sfxEnabled = uiState.sfxEnabled,
                hapticsEnabled = uiState.hapticsEnabled,
                sensitivity = uiState.trackpadSensitivity,
                themeMode = uiState.themeMode,
                onSaveHost = { newHost -> viewModel.updateHost(newHost) },
                onToggleSfx = { viewModel.toggleSfx() },
                onToggleHaptics = { viewModel.setHapticsEnabled(it) },
                onSensitivityChange = { viewModel.setTrackpadSensitivity(it) },
                onThemeModeChange = { viewModel.setThemeMode(it) },
                onOpenAod = onOpenAod,
                onDismiss = { viewModel.closeSettings() }
            )
        }

        if (isPowerSave) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onExitPowerSave
                    )
            )
        }
    }
}
