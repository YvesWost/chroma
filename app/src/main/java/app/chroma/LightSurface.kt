package app.chroma

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Fraction of the height taken by the hue band at the top. */
private const val TOP_BAND = 0.20f

/** Fraction of the height where the output band at the bottom starts. */
private const val BOTTOM_BAND = 0.80f

/**
 * How much of each wheel is on screen. A 120 degree arc whose chord is exactly the screen
 * width puts the centre half a radius off the edge, so the wheel is wider than the screen
 * and still shows its whole working range.
 */
private const val ARC_DEGREES = 120f

/** Screen widths a horizontal pad swipe needs to cover the whole saturation range. */
private const val PAD_WIDTHS = 1.0f

/** How long the readout and the presets stay up after the last interaction. */
private const val HUD_LINGER_MS = 1600L

/**
 * The light surface: a hue wheel that swings in from the top edge, an output wheel from the
 * bottom edge, and a saturation/value pad in between. Both wheels stay hidden until a drag
 * starts in their band, so the screen is a clean colour the rest of the time.
 */
@Composable
fun LightSurface(state: LightState, onPresetSaved: () -> Unit) {
    val hudAlpha by animateFloatAsState(
        targetValue = if (state.hudVisible) 1f else 0f,
        animationSpec = tween(220),
        label = "hud",
    )
    val hueAlpha by animateFloatAsState(
        targetValue = if (state.zone == Zone.HUE || (state.hudVisible && state.lastZone == Zone.HUE)) 1f else 0f,
        animationSpec = tween(180),
        label = "hueWheel",
    )
    val outputAlpha by animateFloatAsState(
        targetValue = if (state.zone == Zone.OUTPUT || (state.hudVisible && state.lastZone == Zone.OUTPUT)) 1f else 0f,
        animationSpec = tween(180),
        label = "outputWheel",
    )

    // Hide the readout once a drag has ended and nothing has happened for a while.
    LaunchedEffect(state.zone, state.idleTick) {
        if (state.zone == Zone.NONE) {
            delay(HUD_LINGER_MS)
            state.hudVisible = false
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.systemGestures)
    ) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val density = LocalDensity.current

        // Chord = screen width, arc = 120 degrees -> radius = width / sqrt(3).
        val radius = w / sqrt(3f)
        val hueCentre = Offset(w / 2f, -radius / 2f)
        val outputCentre = Offset(w / 2f, h + radius / 2f)

        val output = state.outputColor
        val luminance = 0.299f * output.red + 0.587f * output.green + 0.114f * output.blue
        val ink = if (luminance > 0.5f) Color.Black else Color.White

        // ---- gestures -------------------------------------------------------------------
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(w, h) {
                    var zone = Zone.NONE
                    var previousAngle = 0f

                    detectDragGestures(
                        onDragStart = { point ->
                            zone = when {
                                point.y < h * TOP_BAND -> Zone.HUE
                                point.y > h * BOTTOM_BAND -> Zone.OUTPUT
                                else -> Zone.PAD
                            }
                            state.zone = zone
                            state.lastZone = zone
                            state.hudVisible = true
                            previousAngle = angleOf(
                                point,
                                if (zone == Zone.HUE) hueCentre else outputCentre,
                            )
                        },
                        onDragEnd = {
                            state.zone = Zone.NONE
                            state.idleTick++
                        },
                        onDragCancel = {
                            state.zone = Zone.NONE
                            state.idleTick++
                        },
                    ) { change, drag ->
                        change.consume()
                        when (zone) {
                            // Turning the wheel: hue follows the angle around its centre.
                            Zone.HUE -> {
                                val angle = angleOf(change.position, hueCentre)
                                val delta = shortestTurn(angle - previousAngle)
                                previousAngle = angle
                                state.hue = wrapHue(state.hue - delta * (360f / ARC_DEGREES))
                            }
                            // Same geometry, mirrored; a full arc sweep is the whole range.
                            Zone.OUTPUT -> {
                                val angle = angleOf(change.position, outputCentre)
                                val delta = shortestTurn(angle - previousAngle)
                                previousAngle = angle
                                state.level = (state.level + delta / ARC_DEGREES).coerceIn(0f, 1f)
                            }
                            // The pad moves both colour axes at once: x saturation, y value.
                            Zone.PAD -> {
                                state.saturation =
                                    (state.saturation + drag.x / (w * PAD_WIDTHS)).coerceIn(0f, 1f)
                                state.value =
                                    (state.value - drag.y / (h * (BOTTOM_BAND - TOP_BAND))).coerceIn(0f, 1f)
                            }
                            Zone.NONE -> Unit
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = {
                            state.hudVisible = true
                            state.idleTick++
                        },
                        onDoubleTap = {
                            state.applyNight()
                            state.lastZone = Zone.OUTPUT
                            state.hudVisible = true
                            state.idleTick++
                        },
                    )
                }
        )

        // ---- wheels and pad marker ------------------------------------------------------
        Canvas(Modifier.fillMaxSize()) {
            if (hueAlpha > 0.01f) {
                drawWheel(
                    centre = hueCentre,
                    radius = radius,
                    startAngle = 30f,
                    alpha = hueAlpha,
                    brush = hueBrush(hueCentre),
                    markerAngle = 150f - state.hue / (360f / ARC_DEGREES),
                )
            }
            if (outputAlpha > 0.01f) {
                drawWheel(
                    centre = outputCentre,
                    radius = radius,
                    startAngle = 210f,
                    alpha = outputAlpha,
                    brush = outputBrush(outputCentre, state.baseColor),
                    markerAngle = 210f + state.level * ARC_DEGREES,
                )
            }
            if (hudAlpha > 0.01f) {
                // Where the current colour sits on the pad. An indicator, not a touch target:
                // the pad is driven by relative drags so a tap never jumps the colour.
                val x = w * (0.12f + 0.76f * state.saturation)
                val y = h * (TOP_BAND + 0.04f + (BOTTOM_BAND - TOP_BAND - 0.08f) * (1f - state.value))
                drawCircle(
                    color = ink.copy(alpha = 0.45f * hudAlpha),
                    radius = 9.dp.toPx(),
                    center = Offset(x, y),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                drawCircle(
                    color = ink.copy(alpha = 0.45f * hudAlpha),
                    radius = 1.5.dp.toPx(),
                    center = Offset(x, y),
                )
            }
        }

        // ---- readout --------------------------------------------------------------------
        if (hudAlpha > 0.01f) {
            val line1 = String.format(
                Locale.US,
                "H %3.0f\u00B0   S %3.0f%%   V %3.0f%%",
                state.hue, state.saturation * 100f, state.value * 100f,
            )
            val line2 = String.format(Locale.US, "%s   OUT %3.0f%%", state.hex(), state.level * 100f)
            BasicText(
                text = "$line1\n$line2",
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(
                        start = 18.dp,
                        top = with(density) { (h * 0.30f).toDp() },
                    )
                    .alpha(hudAlpha),
                style = TextStyle(
                    color = ink.copy(alpha = 0.88f),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                ),
            )
        }

        // ---- presets --------------------------------------------------------------------
        if (hudAlpha > 0.02f) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .offset(y = with(density) { (h * 0.70f).toDp() })
                    .alpha(hudAlpha),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                state.presets.forEachIndexed { index, preset ->
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .pointerInput(index, preset) {
                                detectTapGestures(
                                    onTap = {
                                        preset?.let {
                                            state.apply(it)
                                            state.hudVisible = true
                                            state.idleTick++
                                        }
                                    },
                                    onLongPress = {
                                        state.presets[index] = state.current()
                                        onPresetSaved()
                                        state.hudVisible = true
                                        state.idleTick++
                                    },
                                )
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(Modifier.size(32.dp)) {
                            if (preset != null) {
                                // Shown at full strength so the slot stays recognisable even
                                // when the stored output level is very low.
                                drawCircle(hsvColor(preset.hue, preset.saturation, preset.value))
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.75f),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            } else {
                                drawCircle(
                                    color = ink.copy(alpha = 0.30f),
                                    style = Stroke(width = 1.5.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Angle of [point] around [centre], in degrees in [0, 360), screen y growing downwards. */
private fun angleOf(point: Offset, centre: Offset): Float {
    val degrees = atan2(point.y - centre.y, point.x - centre.x) * 180f / Math.PI.toFloat()
    return if (degrees < 0f) degrees + 360f else degrees
}

/** Wraps an angle difference into [-180, 180] so crossing 0 does not spin the wheel. */
private fun shortestTurn(delta: Float): Float = when {
    delta > 180f -> delta - 360f
    delta < -180f -> delta + 360f
    else -> delta
}

/** The hue spectrum laid along the visible arc. */
private fun hueBrush(centre: Offset): Brush {
    val stops = ArrayList<Pair<Float, Color>>(13)
    for (i in 0..12) {
        val angle = 30f + i * 10f
        stops.add(angle / 360f to hsvColor((150f - angle) * 3f, 1f, 1f))
    }
    return Brush.sweepGradient(*stops.toTypedArray(), center = centre)
}

/** The current colour from barely lit to full output, laid along the visible arc. */
private fun outputBrush(centre: Offset, base: Color): Brush {
    val stops = ArrayList<Pair<Float, Color>>(13)
    for (i in 0..12) {
        val angle = 210f + i * 10f
        stops.add(angle / 360f to dim(base, i / 12f))
    }
    return Brush.sweepGradient(*stops.toTypedArray(), center = centre)
}

/** One wheel: a dark backing so it reads over any colour, the scale, and the marker. */
private fun DrawScope.drawWheel(
    centre: Offset,
    radius: Float,
    startAngle: Float,
    alpha: Float,
    brush: Brush,
    markerAngle: Float,
) {
    val topLeft = Offset(centre.x - radius, centre.y - radius)
    val arcSize = Size(radius * 2f, radius * 2f)
    drawArc(
        color = Color.Black.copy(alpha = 0.45f * alpha),
        startAngle = startAngle,
        sweepAngle = ARC_DEGREES,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        style = Stroke(width = 32.dp.toPx(), cap = StrokeCap.Round),
    )
    drawArc(
        brush = brush,
        startAngle = startAngle,
        sweepAngle = ARC_DEGREES,
        useCenter = false,
        topLeft = topLeft,
        size = arcSize,
        alpha = alpha,
        style = Stroke(width = 22.dp.toPx(), cap = StrokeCap.Round),
    )
    val radians = markerAngle * Math.PI.toFloat() / 180f
    val marker = Offset(
        centre.x + radius * cos(radians),
        centre.y + radius * sin(radians),
    )
    drawCircle(Color.Black.copy(alpha = 0.65f * alpha), 11.dp.toPx(), marker)
    drawCircle(Color.White.copy(alpha = alpha), 7.dp.toPx(), marker)
}