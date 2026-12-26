package com.yash.remotecontrol.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Brightness3
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.domain.model.ThemeMode
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.FigmaPurple
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    currentHost: String,
    sfxEnabled: Boolean,
    hapticsEnabled: Boolean,
    sensitivity: Float,
    themeMode: ThemeMode,
    onSaveHost: (String) -> Unit,
    onToggleSfx: () -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onThemeModeChange: (ThemeMode) -> Unit,
    onOpenAod: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalWayTouchColors.current
    var hostInput by remember(currentHost) { mutableStateOf(currentHost) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        contentColor = colors.ink,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "WayTouch Settings",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.ink
            )

            // Host IP Section
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "PC Host IP Address",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkSecondary
                )
                OutlinedTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    singleLine = true,
                    placeholder = { Text("192.168.1.5") },
                    textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("192.168.1.5", "192.168.1.64").forEach { preset ->
                        FilterChip(
                            selected = hostInput.trim() == preset,
                            onClick = { hostInput = preset },
                            label = { Text(preset, fontFamily = FontFamily.Monospace, fontSize = 11.5.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = FigmaBlue.copy(alpha = 0.16f),
                                selectedLabelColor = FigmaBlue
                            )
                        )
                    }
                }
            }

            // Sensitivity Slider
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceAlt,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Trackpad Speed",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.ink
                        )
                        Text(
                            text = String.format("%.2fx", sensitivity),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = FigmaBlue,
                            fontSize = 13.sp
                        )
                    }
                    Slider(
                        value = sensitivity,
                        onValueChange = onSensitivityChange,
                        valueRange = 0.6f..3.0f,
                        colors = SliderDefaults.colors(
                            thumbColor = FigmaBlue,
                            activeTrackColor = FigmaBlue
                        )
                    )
                }
            }

            // Toggles
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceAlt,
                border = BorderStroke(1.dp, colors.border)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sound Effects", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                        Switch(
                            checked = sfxEnabled,
                            onCheckedChange = { onToggleSfx() },
                            colors = SwitchDefaults.colors(checkedTrackColor = FigmaGreen)
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Haptic Feedback", style = MaterialTheme.typography.labelLarge, color = colors.ink)
                        Switch(
                            checked = hapticsEnabled,
                            onCheckedChange = onToggleHaptics,
                            colors = SwitchDefaults.colors(checkedTrackColor = FigmaPurple)
                        )
                    }
                }
            }

            // Theme Picker
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Appearance",
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.inkSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeMode.entries.forEach { mode ->
                        val selected = themeMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onThemeModeChange(mode) },
                            label = {
                                Text(
                                    mode.name.lowercase().replaceFirstChar { it.uppercase() },
                                    fontWeight = FontWeight.Bold
                                )
                            },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = FigmaPurple,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            // Actions Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenAod()
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Rounded.NightlightRound, contentDescription = null, modifier = Modifier.padding(end = 6.dp))
                    Text("AOD Clock", fontWeight = FontWeight.Bold)
                }

                Button(
                    onClick = {
                        onSaveHost(hostInput)
                        onDismiss()
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FigmaBlue, contentColor = Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save & Reconnect", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
