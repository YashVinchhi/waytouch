package com.yash.remotecontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yash.remotecontrol.ui.theme.FigmaBlue
import com.yash.remotecontrol.ui.theme.FigmaGreen
import com.yash.remotecontrol.ui.theme.LocalWayTouchColors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private data class TrailNode(val pos: Offset, val alpha: Float)

@Composable
fun TrackpadScreen(
    sensitivity: Float,
    onMove: (Int, Int) -> Unit,
    onScroll: (deltaY: Int, deltaX: Int) -> Unit,
    onLeftClick: (state: Int) -> Unit,
    onRightClick: () -> Unit,
    onSendText: (String) -> Unit,
    onTapFeedback: () -> Unit,
    onRightClickFeedback: () -> Unit,
    onTickFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var quickText by remember { mutableStateOf("") }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Trackpad + Scroll Bars Area
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // Main Trackpad Surface
                TrackpadCanvas(
                    sensitivity = sensitivity,
                    onMove = onMove,
                    onScroll = { dy -> onScroll(dy, 0) },
                    onTapClick = {
                        onTapFeedback()
                        onLeftClick(2)
                    },
                    onTwoFingerTap = {
                        onRightClickFeedback()
                        onRightClick()
                    },
                    onTickFeedback = onTickFeedback,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )

                // Vertical Scroll Strip
                ComposeScrollBar(
                    isVertical = true,
                    onScroll = { delta ->
                        onTickFeedback()
                        onScroll(delta, 0)
                    },
                    onTouchStart = onTickFeedback,
                    modifier = Modifier
                        .width(34.dp)
                        .fillMaxHeight()
                )
            }

            // Horizontal Scroll Strip
            ComposeScrollBar(
                isVertical = false,
                onScroll = { delta ->
                    onTickFeedback()
                    onScroll(0, delta)
                },
                onTouchStart = onTickFeedback,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 42.dp)
                    .height(32.dp)
            )
        }

        // Tactile Left & Right Mouse Buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surface,
                border = BorderStroke(1.5.dp, colors.border),
                shadowElevation = 2.dp,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            onTapFeedback()
                            onLeftClick(1)
                            do {
                                val event = awaitPointerEvent()
                            } while (event.changes.any { it.pressed })
                            onLeftClick(0)
                        }
                    }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "Left Click",
                        color = colors.ink,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Button(
                onClick = {
                    onRightClickFeedback()
                    onRightClick()
                },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.surfaceAlt,
                    contentColor = colors.inkSecondary
                ),
                border = BorderStroke(1.5.dp, colors.border),
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
            ) {
                Text(
                    text = "Right Click",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }

        // Quick Type Bar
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
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (quickText.isEmpty()) {
                        Text(
                            text = "Type text to send to PC...",
                            color = colors.inkMuted,
                            fontSize = 14.sp
                        )
                    }
                    BasicTextField(
                        value = quickText,
                        onValueChange = { quickText = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                        cursorBrush = SolidColor(FigmaBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (quickText.isNotEmpty()) {
                                    onTapFeedback()
                                    onSendText(quickText)
                                    quickText = ""
                                }
                            }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Button(
                    onClick = {
                        if (quickText.isNotEmpty()) {
                            onTapFeedback()
                            onSendText(quickText)
                            quickText = ""
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = FigmaBlue,
                        contentColor = Color.White
                    ),
                    modifier = Modifier.height(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Send text",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun TrackpadCanvas(
    sensitivity: Float,
    onMove: (Int, Int) -> Unit,
    onScroll: (Int) -> Unit,
    onTapClick: () -> Unit,
    onTwoFingerTap: () -> Unit,
    onTickFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var isTouching by remember { mutableStateOf(false) }
    var activePos by remember { mutableStateOf(Offset.Unspecified) }
    var secondPos by remember { mutableStateOf(Offset.Unspecified) }
    var pointerCount by remember { mutableStateOf(0) }
    val trail = remember { mutableStateListOf<TrailNode>() }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        color = colors.surface,
        border = BorderStroke(1.5.dp, if (isTouching) FigmaBlue else colors.border),
        shadowElevation = 3.dp
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(sensitivity) {
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            isTouching = true
                            pointerCount = 1
                            var maxPointers = 1
                            var totalMoved = 0f
                            var scrollAccum = 0f
                            val downTime = System.currentTimeMillis()
                            var lastPos = firstDown.position
                            var lastTwoFingerY = firstDown.position.y
                            activePos = firstDown.position
                            secondPos = Offset.Unspecified
                            trail.clear()
                            trail.add(TrailNode(firstDown.position, 1f))
                            onTickFeedback()

                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                pointerCount = pressed.size
                                maxPointers = max(maxPointers, pressed.size)

                                if (pressed.isEmpty()) {
                                    val elapsed = System.currentTimeMillis() - downTime
                                    if (elapsed < 220L && totalMoved < 26f) {
                                        if (maxPointers >= 2) {
                                            onTwoFingerTap()
                                        } else {
                                            onTapClick()
                                        }
                                    }
                                    isTouching = false
                                    activePos = Offset.Unspecified
                                    secondPos = Offset.Unspecified
                                    trail.clear()
                                    break
                                }

                                if (pressed.size >= 2) {
                                    val p0 = pressed[0].position
                                    val p1 = pressed[1].position
                                    activePos = p0
                                    secondPos = p1
                                    val midY = (p0.y + p1.y) / 2f
                                    if (lastTwoFingerY == 0f) lastTwoFingerY = midY
                                    val dy = midY - lastTwoFingerY
                                    lastTwoFingerY = midY
                                    totalMoved += abs(dy)
                                    scrollAccum += dy
                                    val step = (scrollAccum / 28f).toInt()
                                    if (step != 0) {
                                        scrollAccum -= step * 28f
                                        onScroll(-step)
                                    }
                                    pressed.forEach { it.consume() }
                                } else {
                                    val p = pressed[0]
                                    secondPos = Offset.Unspecified
                                    val rawDx = p.position.x - lastPos.x
                                    val rawDy = p.position.y - lastPos.y
                                    lastPos = p.position
                                    lastTwoFingerY = p.position.y
                                    activePos = p.position
                                    totalMoved += abs(rawDx) + abs(rawDy)
                                    val dx = (rawDx * sensitivity).roundToInt().coerceIn(-127, 127)
                                    val dy = (rawDy * sensitivity).roundToInt().coerceIn(-127, 127)
                                    if (dx != 0 || dy != 0) {
                                        onMove(dx, dy)
                                    }
                                    trail.add(TrailNode(p.position, 1f))
                                    if (trail.size > 20) trail.removeAt(0)
                                    p.consume()
                                }
                            }
                        }
                    }
            ) {
                val dotColor = colors.inkMuted.copy(alpha = 0.22f)
                val spacing = 44f
                var gx = spacing / 2f
                while (gx < size.width) {
                    var gy = spacing / 2f
                    while (gy < size.height) {
                        drawCircle(dotColor, radius = 2.2f, center = Offset(gx, gy))
                        gy += spacing
                    }
                    gx += spacing
                }

                // Corner reticles in Figma Blue
                val pad = 26f
                val arm = 18f
                val reticleColor = FigmaBlue.copy(alpha = 0.45f)
                // TL
                drawLine(reticleColor, Offset(pad, pad), Offset(pad + arm, pad), 3f, StrokeCap.Round)
                drawLine(reticleColor, Offset(pad, pad), Offset(pad, pad + arm), 3f, StrokeCap.Round)
                // TR
                drawLine(reticleColor, Offset(size.width - pad, pad), Offset(size.width - pad - arm, pad), 3f, StrokeCap.Round)
                drawLine(reticleColor, Offset(size.width - pad, pad), Offset(size.width - pad, pad + arm), 3f, StrokeCap.Round)
                // BL
                drawLine(reticleColor, Offset(pad, size.height - pad), Offset(pad + arm, size.height - pad), 3f, StrokeCap.Round)
                drawLine(reticleColor, Offset(pad, size.height - pad), Offset(pad, size.height - pad - arm), 3f, StrokeCap.Round)
                // BR
                drawLine(reticleColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - arm, size.height - pad), 3f, StrokeCap.Round)
                drawLine(reticleColor, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - arm), 3f, StrokeCap.Round)

                // Motion trail
                for (i in 1 until trail.size) {
                    val prev = trail[i - 1].pos
                    val curr = trail[i].pos
                    val frac = i.toFloat() / trail.size
                    drawLine(
                        color = FigmaBlue.copy(alpha = frac * 0.55f),
                        start = prev,
                        end = curr,
                        strokeWidth = 5f * frac + 2f,
                        cap = StrokeCap.Round
                    )
                }

                // Active touch glow
                if (isTouching && activePos != Offset.Unspecified) {
                    val glowColor = if (pointerCount >= 2) FigmaGreen else FigmaBlue
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glowColor.copy(alpha = 0.28f), Color.Transparent),
                            center = activePos,
                            radius = 90f
                        ),
                        radius = 90f,
                        center = activePos
                    )
                    drawCircle(glowColor, radius = 12f, center = activePos)
                    if (pointerCount >= 2 && secondPos != Offset.Unspecified) {
                        drawCircle(FigmaGreen, radius = 12f, center = secondPos)
                    }
                }
            }

            // Center watermark hint when idle
            if (!isTouching) {
                Column(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TouchApp,
                        contentDescription = null,
                        tint = FigmaBlue.copy(alpha = 0.35f),
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "WAYTOUCH PAD",
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 2.sp,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = colors.inkMuted.copy(alpha = 0.7f)
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Tap = Click  •  2-Finger = Scroll & Right-Click",
                        fontSize = 11.sp,
                        color = colors.inkMuted.copy(alpha = 0.6f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposeScrollBar(
    isVertical: Boolean,
    onScroll: (Int) -> Unit,
    onTouchStart: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalWayTouchColors.current
    var isTouching by remember { mutableStateOf(false) }
    var touchPos by remember { mutableFloatStateOf(-1f) }
    var accum by remember { mutableFloatStateOf(0f) }

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .pointerInput(isVertical) {
                detectTapGestures(onPress = { offset ->
                    isTouching = true
                    touchPos = if (isVertical) offset.y else offset.x
                    onTouchStart()
                    tryAwaitRelease()
                    isTouching = false
                    touchPos = -1f
                })
            }
            .pointerInput(isVertical) {
                detectDragGestures(
                    onDragStart = { offset ->
                        isTouching = true
                        touchPos = if (isVertical) offset.y else offset.x
                        accum = 0f
                        onTouchStart()
                    },
                    onDragEnd = {
                        isTouching = false
                        touchPos = -1f
                        accum = 0f
                    },
                    onDragCancel = {
                        isTouching = false
                        touchPos = -1f
                        accum = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val delta = if (isVertical) dragAmount.y else dragAmount.x
                        touchPos = if (isVertical) change.position.y else change.position.x
                        accum += delta / 22f
                        val steps = accum.roundToInt()
                        if (steps != 0) {
                            onScroll(if (isVertical) -steps else steps)
                            accum -= steps
                        }
                    }
                )
            },
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceAlt,
        border = BorderStroke(1.dp, if (isTouching) FigmaGreen else colors.border)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tickColor = colors.inkMuted.copy(alpha = 0.35f)
            if (isVertical) {
                var y = 20f
                while (y < size.height - 20f) {
                    drawLine(
                        color = tickColor,
                        start = Offset(size.width * 0.32f, y),
                        end = Offset(size.width * 0.68f, y),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    y += 18f
                }
                if (isTouching && touchPos >= 0f) {
                    val thumbY = touchPos.coerceIn(18f, size.height - 18f)
                    drawRoundRect(
                        color = FigmaGreen,
                        topLeft = Offset(6f, thumbY - 22f),
                        size = Size(size.width - 12f, 44f),
                        cornerRadius = CornerRadius(12f, 12f)
                    )
                }
            } else {
                var x = 20f
                while (x < size.width - 20f) {
                    drawLine(
                        color = tickColor,
                        start = Offset(x, size.height * 0.32f),
                        end = Offset(x, size.height * 0.68f),
                        strokeWidth = 2.5f,
                        cap = StrokeCap.Round
                    )
                    x += 18f
                }
                if (isTouching && touchPos >= 0f) {
                    val thumbX = touchPos.coerceIn(18f, size.width - 18f)
                    drawRoundRect(
                        color = FigmaGreen,
                        topLeft = Offset(thumbX - 22f, 6f),
                        size = Size(44f, size.height - 12f),
                        cornerRadius = CornerRadius(12f, 12f)
                    )
                }
            }
        }
    }
}
