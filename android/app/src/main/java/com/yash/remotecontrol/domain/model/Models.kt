package com.yash.remotecontrol.domain.model

enum class ConnectionState {
    CHECKING,
    ONLINE,
    OFFLINE
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

data class RemoteApp(
    val name: String,
    val cmd: String,
    val iconName: String
)

data class RemoteService(
    val name: String,
    val unit: String,
    val running: Boolean,
    val url: String
)

data class ProcInfo(
    val pid: Int,
    val name: String,
    val cpu: Float,
    val mem: Float
)

data class DiskInfo(
    val mount: String,
    val dev: String,
    val usedGb: Float,
    val totalGb: Float,
    val pct: Float,
    val ioPct: Float
)

data class GpuInfo(
    val name: String,
    val util: Float,
    val memUsedMb: Float,
    val memTotalMb: Float,
    val temp: Float
)

data class SysStats(
    val cpu: Float = 0f,
    val cpuModel: String = "CPU",
    val cpuGhz: Float = 0f,
    val cores: Int = 0,
    val memUsedMb: Long = 0L,
    val memTotalMb: Long = 0L,
    val memCachedMb: Long = 0L,
    val memPct: Float = 0f,
    val netRxKbps: Float = 0f,
    val netTxKbps: Float = 0f,
    val uptimeSec: Long = 0L,
    val disks: List<DiskInfo> = emptyList(),
    val gpus: List<GpuInfo> = emptyList(),
    val procs: List<ProcInfo> = emptyList()
)
