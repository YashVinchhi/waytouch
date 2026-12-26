package com.yash.remotecontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.domain.model.ProcInfo
import com.yash.remotecontrol.domain.model.SysStats
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaCoral
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.FigmaPurple
import com.yash.remotecontrol.ui.theme.FigmaYellow
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors

@Composable
fun MonitorScreen(
    stats: SysStats,
    isOnline: Boolean,
    onKillProcess: (pid: Int, name: String) -> Unit,
    onOpenAod: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var pendingKill by remember { mutableStateOf<ProcInfo?>(null) }

    pendingKill?.let { proc ->
        AlertDialog(
            onDismissRequest = { pendingKill = null },
            title = { Text("End Task?", fontWeight = FontWeight.Bold) },
            text = { Text("Terminate ${proc.name} (PID ${proc.pid}) on your PC?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onKillProcess(proc.pid, proc.name)
                        pendingKill = null
                    }
                ) {
                    Text("End Task", color = FigmaCoral, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingKill = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Live Telemetry Header
        item(key = "header", contentType = "header") {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = colors.surface,
                border = BorderStroke(1.5.dp, colors.border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(9.dp)
                                    .clip(CircleShape)
                                    .background(if (isOnline) FigmaGreen else FigmaCoral)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isOnline) "LIVE PC TELEMETRY" else "TELEMETRY OFFLINE",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp,
                                color = if (isOnline) FigmaGreen else FigmaCoral
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = stats.cpuModel.ifBlank { "Waiting for port 45931..." },
                            color = colors.ink,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (stats.cores > 0) {
                            Text(
                                text = "${stats.cores} cores • ${String.format("%.2f GHz", stats.cpuGhz)} • Up ${formatUptime(stats.uptimeSec)}",
                                color = colors.inkSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onOpenAod,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.NightlightRound,
                            contentDescription = "AOD Clock",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("AOD", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Primary Gauges Row
        item(key = "gauges", contentType = "gauges") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MetricTile(
                    label = "CPU",
                    value = "${stats.cpu.toInt()}%",
                    progress = (stats.cpu / 100f).coerceIn(0f, 1f),
                    accent = FigmaYellow,
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = "RAM",
                    value = "${stats.memPct.toInt()}%",
                    subtitle = if (stats.memTotalMb > 0) "${stats.memUsedMb / 1024}/${stats.memTotalMb / 1024}G" else "",
                    progress = (stats.memPct / 100f).coerceIn(0f, 1f),
                    accent = FigmaPurple,
                    modifier = Modifier.weight(1f)
                )
                val netTotal = stats.netRxKbps + stats.netTxKbps
                val netStr = if (netTotal >= 1024f) String.format("%.1fM", netTotal / 1024f) else "${netTotal.toInt()}K"
                MetricTile(
                    label = "NET",
                    value = netStr,
                    subtitle = "KB/s",
                    progress = (netTotal / 2048f).coerceIn(0f, 1f),
                    accent = FigmaBlue,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // GPUs & Disks
        if (stats.gpus.isNotEmpty() || stats.disks.isNotEmpty()) {
            item(key = "hw", contentType = "hw") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colors.surface,
                    border = BorderStroke(1.5.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        stats.gpus.forEach { gpu ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = gpu.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = colors.ink,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${gpu.util.toInt()}% • ${gpu.temp.toInt()}°C",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        color = FigmaCoral,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (gpu.util / 100f).coerceIn(0f, 1f) },
                                    color = FigmaCoral,
                                    trackColor = colors.surfaceAlt,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            }
                        }

                        stats.disks.forEach { disk ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Disk ${disk.mount}",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.5.sp,
                                        color = colors.ink
                                    )
                                    Text(
                                        text = "${disk.usedGb.toInt()}/${disk.totalGb.toInt()} GB (${disk.pct.toInt()}%)",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.5.sp,
                                        color = colors.inkSecondary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { (disk.pct / 100f).coerceIn(0f, 1f) },
                                    color = FigmaGreen,
                                    trackColor = colors.surfaceAlt,
                                    strokeCap = StrokeCap.Round,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Top Processes Header
        if (stats.procs.isNotEmpty()) {
            item(key = "proc_title", contentType = "proc_title") {
                Text(
                    text = "TOP PROCESSES",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 11.5.sp,
                    color = colors.inkSecondary,
                    letterSpacing = 1.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                )
            }

            items(
                items = stats.procs,
                key = { it.pid },
                contentType = { "proc_row" }
            ) { proc ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surface,
                    border = BorderStroke(1.dp, colors.border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = proc.name,
                                color = colors.ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "PID ${proc.pid} • CPU ${String.format("%.1f%%", proc.cpu)} • RAM ${String.format("%.1f%%", proc.mem)}",
                                color = colors.inkMuted,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = FigmaCoral.copy(alpha = 0.14f)
                        ) {
                            IconButton(
                                onClick = { pendingKill = proc },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "End ${proc.name}",
                                    tint = FigmaCoral,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    progress: Float,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String = ""
) {
    val colors = LocalWayTouchColors.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.border),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = label,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp,
                color = colors.inkSecondary
            )
            Text(
                text = value,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 22.sp,
                color = colors.ink
            )
            LinearProgressIndicator(
                progress = { progress },
                color = accent,
                trackColor = colors.surfaceAlt,
                strokeCap = StrokeCap.Round,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.5.sp,
                    color = colors.inkMuted
                )
            }
        }
    }
}

private fun formatUptime(sec: Long): String {
    val h = sec / 3600
    val m = (sec % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}
