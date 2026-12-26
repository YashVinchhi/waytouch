package com.yash.remotecontrol.ui.screens

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.KeyboardReturn
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaCoral
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.FigmaPurple
import com.yash.remotecontrol.ui.theme.FigmaYellow
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors

private data class ShortcutSpec(
    val title: String,
    val badge: String,
    val combo: String,
    val accent: Color
)

private val MODIFIER_KEYS = listOf(
    "Ctrl" to "ctrl",
    "Shift" to "shift",
    "Alt" to "alt",
    "Super" to "super"
)

private val SHORTCUT_CARDS = listOf(
    ShortcutSpec("Copy", "Ctrl+C", "ctrl+c", FigmaBlue),
    ShortcutSpec("Paste", "Ctrl+V", "ctrl+v", FigmaGreen),
    ShortcutSpec("Cut", "Ctrl+X", "ctrl+x", FigmaCoral),
    ShortcutSpec("Undo", "Ctrl+Z", "ctrl+z", FigmaPurple),
    ShortcutSpec("Redo", "Ctrl+Y", "ctrl+y", FigmaPurple),
    ShortcutSpec("Select All", "Ctrl+A", "ctrl+a", FigmaBlue),
    ShortcutSpec("Save", "Ctrl+S", "ctrl+s", FigmaGreen),
    ShortcutSpec("Close Tab", "Ctrl+W", "ctrl+w", FigmaCoral),
    ShortcutSpec("New Tab", "Ctrl+T", "ctrl+t", FigmaBlue),
    ShortcutSpec("Reopen Tab", "Ctrl+⇧+T", "ctrl+shift+t", FigmaYellow),
    ShortcutSpec("Switch App", "Alt+Tab", "alt+tab", FigmaPurple),
    ShortcutSpec("Desktop", "Super+D", "super+d", FigmaGreen),
    ShortcutSpec("Terminal", "Ctrl+Alt+T", "ctrl+alt+t", FigmaBlue),
    ShortcutSpec("Close Win", "Alt+F4", "alt+f4", FigmaCoral)
)

private val SYSTEM_KEYS = listOf(
    ShortcutSpec("Screenshot", "PrtSc", "prtsc", FigmaBlue),
    ShortcutSpec("Lock PC", "Super+L", "super+l", FigmaCoral),
    ShortcutSpec("Overview", "Super", "super", FigmaPurple),
    ShortcutSpec("CapsLock", "Caps", "capslock", FigmaYellow),
    ShortcutSpec("NumLock", "Num", "numlock", FigmaGreen),
    ShortcutSpec("Insert", "Ins", "insert", FigmaBlue)
)

@Composable
fun KeyboardScreen(
    onSendText: (String) -> Unit,
    onSendKey: (String) -> Unit,
    onTapFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var liveText by remember { mutableStateOf("") }
    val latchedModifiers = remember { mutableStateListOf<String>() }
    var selectedDeck by remember { mutableIntStateOf(0) }

    fun sendWithModifiers(baseKey: String) {
        onTapFeedback()
        if (latchedModifiers.isNotEmpty()) {
            val combo = (latchedModifiers + baseKey).joinToString("+")
            onSendKey(combo)
            latchedModifiers.clear()
        } else {
            onSendKey(baseKey)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Live Type-to-PC Bar with integrated Clear & Enter
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(1.5.dp, colors.border),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (liveText.isEmpty()) {
                        Text(
                            text = "Type live to PC...",
                            color = colors.inkMuted,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = liveText,
                        onValueChange = { newValue ->
                            if (newValue.length < liveText.length) {
                                repeat(liveText.length - newValue.length) {
                                    onSendKey("backspace")
                                }
                            } else if (newValue.length > liveText.length) {
                                val added = newValue.substring(liveText.length)
                                if (added.isNotEmpty()) {
                                    onSendText(added)
                                }
                            }
                            liveText = newValue
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                        cursorBrush = SolidColor(FigmaPurple),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                onTapFeedback()
                                onSendKey("enter")
                                liveText = ""
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (liveText.isNotEmpty()) {
                    IconButton(
                        onClick = { liveText = "" },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Clear,
                            contentDescription = "Clear",
                            tint = colors.inkMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Surface(
                    onClick = {
                        onTapFeedback()
                        onSendKey("enter")
                        liveText = ""
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = FigmaPurple
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardReturn,
                            contentDescription = "Enter",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Enter",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.5.sp
                        )
                    }
                }
            }
        }

        // 2. Sticky Modifier Strip (Latch Ctrl / Shift / Alt / Super for easy combos)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = colors.surface,
            border = BorderStroke(
                1.5.dp,
                if (latchedModifiers.isNotEmpty()) FigmaPurple else colors.border
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MODIFIER_KEYS.forEach { (label, keyName) ->
                        val active = latchedModifiers.contains(keyName)
                        val bg by animateColorAsState(
                            targetValue = if (active) FigmaPurple else colors.surfaceAlt,
                            label = "modBg"
                        )
                        val fg by animateColorAsState(
                            targetValue = if (active) Color.White else colors.ink,
                            label = "modFg"
                        )

                        Surface(
                            onClick = {
                                onTapFeedback()
                                if (active) latchedModifiers.remove(keyName)
                                else latchedModifiers.add(keyName)
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = bg,
                            border = BorderStroke(
                                1.dp,
                                if (active) FigmaPurple else colors.border
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = label,
                                    color = fg,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.5.sp
                                )
                            }
                        }
                    }
                }

                if (latchedModifiers.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Armed: ${latchedModifiers.joinToString(" + ").uppercase()} + next key",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = FigmaPurple,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            onClick = {
                                onTapFeedback()
                                onSendKey(latchedModifiers.joinToString("+"))
                                latchedModifiers.clear()
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = FigmaPurple.copy(alpha = 0.14f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Send,
                                    contentDescription = null,
                                    tint = FigmaPurple,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    "Send Now",
                                    color = FigmaPurple,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Ergonomic Core Keys + 2D Arrow D-Pad
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = colors.surface,
            border = BorderStroke(1.5.dp, colors.border),
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Top Row: Esc, Tab, Home, End, Delete
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    KeyCapButton("Esc", modifier = Modifier.weight(1f), accent = FigmaCoral) {
                        sendWithModifiers("esc")
                    }
                    KeyCapButton("Tab", modifier = Modifier.weight(1f)) {
                        sendWithModifiers("tab")
                    }
                    KeyCapButton("Home", modifier = Modifier.weight(1f)) {
                        sendWithModifiers("home")
                    }
                    KeyCapButton("End", modifier = Modifier.weight(1f)) {
                        sendWithModifiers("end")
                    }
                    KeyCapButton("Del", modifier = Modifier.weight(1f), accent = FigmaCoral) {
                        sendWithModifiers("delete")
                    }
                }

                // Middle Zone: 2D D-Pad on Left + PgUp/PgDn on Right
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 2D Arrow Pad
                    Column(
                        modifier = Modifier.weight(2.2f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Spacer(modifier = Modifier.weight(1f))
                            ArrowKeyCap(
                                icon = Icons.Rounded.KeyboardArrowUp,
                                contentDescription = "Up",
                                modifier = Modifier.weight(1f)
                            ) { sendWithModifiers("up") }
                            Spacer(modifier = Modifier.weight(1f))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            ArrowKeyCap(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "Left",
                                modifier = Modifier.weight(1f)
                            ) { sendWithModifiers("left") }
                            ArrowKeyCap(
                                icon = Icons.Rounded.KeyboardArrowDown,
                                contentDescription = "Down",
                                modifier = Modifier.weight(1f)
                            ) { sendWithModifiers("down") }
                            ArrowKeyCap(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "Right",
                                modifier = Modifier.weight(1f)
                            ) { sendWithModifiers("right") }
                        }
                    }

                    // PgUp & PgDn Stack
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        KeyCapButton("PgUp", modifier = Modifier.fillMaxWidth()) {
                            sendWithModifiers("pageup")
                        }
                        KeyCapButton("PgDn", modifier = Modifier.fillMaxWidth()) {
                            sendWithModifiers("pagedown")
                        }
                    }
                }

                // Bottom Action Row: Wide Spacebar + Backspace + Enter
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        onClick = { sendWithModifiers("space") },
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceAlt,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .weight(2f)
                            .height(48.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SpaceBar,
                                contentDescription = "Space",
                                tint = colors.inkSecondary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Space",
                                color = colors.ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }

                    Surface(
                        onClick = { sendWithModifiers("backspace") },
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceAlt,
                        border = BorderStroke(1.dp, colors.border),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                contentDescription = "Backspace",
                                tint = colors.ink,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = { sendWithModifiers("enter") },
                        shape = RoundedCornerShape(14.dp),
                        color = FigmaGreen,
                        modifier = Modifier
                            .weight(1.2f)
                            .height(48.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardReturn,
                                contentDescription = "Enter",
                                tint = Color.Black,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Enter",
                                color = Color.Black,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }

        // 4. Segmented Deck Switcher (Shortcuts | F1-F12 | System)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = colors.surfaceAlt,
            border = BorderStroke(1.dp, colors.border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf("Shortcuts", "Media", "F1–F12", "System").forEachIndexed { index, title ->
                    val selected = selectedDeck == index
                    Surface(
                        onClick = {
                            onTapFeedback()
                            selectedDeck = index
                        },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) colors.surface else Color.Transparent,
                        shadowElevation = if (selected) 2.dp else 0.dp,
                        modifier = Modifier
                            .weight(1f)
                            .height(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = title,
                                color = if (selected) FigmaPurple else colors.inkSecondary,
                                fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.SemiBold,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                }
            }
        }

        // Deck Content
        when (selectedDeck) {
            0 -> ShortcutBentoGrid(
                items = SHORTCUT_CARDS,
                onClick = { combo ->
                    onTapFeedback()
                    onSendKey(combo)
                }
            )

            1 -> MediaControlDeck(
                onSendKey = { key ->
                    onTapFeedback()
                    onSendKey(key)
                }
            )

            2 -> {
                val fRows = (1..12).map { "F$it" to "f$it" }.chunked(4)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    fRows.forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (label, keyName) ->
                                KeyCapButton(
                                    label = label,
                                    modifier = Modifier.weight(1f),
                                    accent = FigmaPurple
                                ) {
                                    sendWithModifiers(keyName)
                                }
                            }
                        }
                    }
                }
            }

            else -> ShortcutBentoGrid(
                items = SYSTEM_KEYS,
                onClick = { combo ->
                    onTapFeedback()
                    onSendKey(combo)
                }
            )
        }
    }
}

@Composable
private fun KeyCapButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: () -> Unit
) {
    val colors = LocalWayTouchColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = accent?.copy(alpha = 0.12f) ?: colors.surfaceAlt,
        border = BorderStroke(1.dp, accent?.copy(alpha = 0.35f) ?: colors.border),
        modifier = modifier.height(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 4.dp)) {
            Text(
                text = label,
                color = accent ?: colors.ink,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ArrowKeyCap(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalWayTouchColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = FigmaBlue.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, FigmaBlue.copy(alpha = 0.35f)),
        modifier = modifier.height(44.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = FigmaBlue,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@Composable
private fun ShortcutBentoGrid(
    items: List<ShortcutSpec>,
    onClick: (String) -> Unit
) {
    val colors = LocalWayTouchColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    Surface(
                        onClick = { onClick(item.combo) },
                        shape = RoundedCornerShape(16.dp),
                        color = colors.surface,
                        border = BorderStroke(1.5.dp, colors.border),
                        shadowElevation = 1.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = item.title,
                                color = colors.ink,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(item.accent.copy(alpha = 0.14f))
                                    .padding(horizontal = 7.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = item.badge,
                                    color = item.accent,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 10.5.sp
                                )
                            }
                        }
                    }
                }
                if (rowItems.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MediaControlDeck(
    onSendKey: (String) -> Unit
) {
    val colors = LocalWayTouchColors.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Transport Controls: Prev, Play/Pause, Next, Stop
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaIconButton(
                icon = Icons.Rounded.SkipPrevious,
                label = "Prev",
                accent = FigmaPurple,
                modifier = Modifier.weight(1f)
            ) { onSendKey("prev") }

            Surface(
                onClick = { onSendKey("playpause") },
                shape = RoundedCornerShape(16.dp),
                color = FigmaBlue,
                shadowElevation = 2.dp,
                modifier = Modifier
                    .weight(1.4f)
                    .height(60.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = "Play or Pause",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Play/Pause",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                }
            }

            MediaIconButton(
                icon = Icons.Rounded.SkipNext,
                label = "Next",
                accent = FigmaPurple,
                modifier = Modifier.weight(1f)
            ) { onSendKey("next") }

            MediaIconButton(
                icon = Icons.Rounded.Stop,
                label = "Stop",
                accent = FigmaCoral,
                modifier = Modifier.weight(1f)
            ) { onSendKey("stop") }
        }

        // Volume Controls: Vol -, Mute, Vol +
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            MediaIconButton(
                icon = Icons.AutoMirrored.Rounded.VolumeDown,
                label = "Vol -",
                accent = colors.ink,
                modifier = Modifier.weight(1f)
            ) { onSendKey("volumedown") }

            MediaIconButton(
                icon = Icons.AutoMirrored.Rounded.VolumeOff,
                label = "Mute",
                accent = FigmaCoral,
                modifier = Modifier.weight(1f)
            ) { onSendKey("mute") }

            MediaIconButton(
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                label = "Vol +",
                accent = FigmaGreen,
                modifier = Modifier.weight(1f)
            ) { onSendKey("volumeup") }
        }
    }
}

@Composable
private fun MediaIconButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalWayTouchColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, colors.border),
        shadowElevation = 1.dp,
        modifier = modifier.height(60.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = label,
                color = colors.inkSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}
