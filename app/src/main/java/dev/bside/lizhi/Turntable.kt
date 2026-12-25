package dev.bside.lizhi

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.unit.dp
import kotlin.random.Random
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive

private val Carbon = Color(0xFF141516)
private val Nickel = Color(0xFFABA597)
private val Enamel = Color(0xFFF9ECD2)
private val Lacquer = Color(0xFFC33F25)

@Composable
fun Turntable(album: String, playing: Boolean, modifier: Modifier) {
    var rotation by rememberSaveable { mutableFloatStateOf(0f) }
    val speed by animateFloatAsState(if (playing) 1f else 0f,
        tween(if (playing) 320 else 460), label = "platter speed")
    LaunchedEffect(Unit) {
        val motion = coroutineContext[MotionDurationScale]
        // Coast to a stop without resetting the label angle or polling while paused.
        snapshotFlow { speed > 0f && motion?.scaleFactor != 0f }.collectLatest { spinning ->
            if (!spinning) return@collectLatest
            var last = withFrameNanos { it }
            while (isActive) {
                withFrameNanos { now ->
                    val delta = (now - last).coerceAtMost(100_000_000L) / 48_000_000f
                    rotation = (rotation + speed * delta) % 360f
                    last = now
                }
            }
        }
    }
    val swing by animateFloatAsState(if (playing) 19f else 0f, tween(700), label = "tonearm")
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        Box(Modifier.size(side)) {
            Box(Modifier.absoluteOffset(side * .024f, side * .083f).size(side * .876f),
                contentAlignment = Alignment.Center) {
                // Reflections stay fixed in the room while the pressed markings turn with the label.
                Canvas(Modifier.fillMaxSize()) {
                    scale(size.width / 1000f, pivot = Offset.Zero) { platter() }
                }
                Box(Modifier.fillMaxSize().graphicsLayer { rotationZ = rotation },
                    contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize()) {
                        scale(size.width / 1000f, pivot = Offset.Zero) { grooves() }
                    }
                    Crossfade(album, Modifier.fillMaxSize(.402f).clip(CircleShape),
                        animationSpec = tween(200), label = "record label") { name ->
                        Cover(name, Modifier.fillMaxSize(), 0.dp)
                    }
                }
                Canvas(Modifier.fillMaxSize()) {
                    scale(size.width / 1000f, pivot = Offset.Zero) {
                        drawCircle(Carbon.copy(.5f), 22f, Offset(501f, 505f))
                        drawCircle(Enamel, 20f, Hub)
                        drawCircle(Carbon, 13f, Hub)
                        drawCircle(Nickel, 9f, Hub)
                        drawCircle(Enamel, 5f, Offset(497f, 496f))
                    }
                }
            }
            Canvas(Modifier.fillMaxSize()) {
                scale(size.width / 1000f, pivot = Offset.Zero) {
                    translate(889f, 149f) { bearing() }
                }
            }
            Canvas(Modifier.fillMaxSize().graphicsLayer {
                transformOrigin = TransformOrigin(.889f, .149f)
                rotationZ = swing
            }) {
                scale(size.width / 1000f, pivot = Offset.Zero) {
                    translate(889f, 149f) { tonearm() }
                }
            }
        }
    }
}

private val Hub = Offset(500f, 500f)

private fun DrawScope.platter() {
    for (i in 1..8) drawCircle(Carbon.copy(.046f), 499f + i * 2f, Offset(504f, 515f))
    drawCircle(Carbon, 500f, Offset(500f, 505f))
    drawCircle(Nickel, 500f, Hub)
    drawCircle(Carbon, 498f, Hub)
    val sheen = Brush.sweepGradient(
        0f to Carbon, .053f to Carbon, .086f to Color(0xFF343433),
        .114f to Color(0xFF58574F), .118f to Color(0xFF474844),
        .143f to Color(0xFF333737), .211f to Carbon, .34f to Color(0xFF0F1011),
        .408f to Color(0xFF2B2C2B), .47f to Carbon, .56f to Carbon,
        .597f to Color(0xFF454643), .612f to Color(0xFF6F6D63),
        .622f to Color(0xFF56554F), .657f to Color(0xFF2D3031), .71f to Carbon,
        .84f to Color(0xFF0F1011), .91f to Color(0xFF303233), 1f to Carbon,
        center = Hub
    )
    drawCircle(sheen, 493f, Hub)
    drawCircle(Enamel.copy(.34f), 489f, Hub, style = Stroke(1.8f))
    drawCircle(Carbon, 221f, Hub)
    drawCircle(Enamel.copy(.34f), 215f, Hub, style = Stroke(1.4f))
    drawCircle(Enamel, 207f, Hub)
}

private fun DrawScope.grooves() {
    val random = Random(1971)
    for (i in 0..86) {
        val radius = 226f + i * 3f
        drawCircle(Color.Black.copy(.48f), radius, Hub, style = Stroke(1.7f))
        drawCircle(Enamel.copy(.045f + random.nextFloat() * .15f), radius + 1.4f, Hub,
            style = Stroke(.91f))
        val delta = Offset(radius, radius)
        drawArc(Enamel.copy(.2f), random.nextFloat() * 360f, random.nextFloat() * 26f,
            false, Hub - delta, Size(radius * 2, radius * 2), style = Stroke(1.2f))
    }
    for (band in listOf(232f, 275f, 321f, 384f, 439f, 482f)) {
        drawCircle(Carbon.copy(.85f), band, Hub, style = Stroke(6f))
        drawCircle(Enamel.copy(.25f), band + 3f, Hub, style = Stroke(1.4f))
    }
}

private fun DrawScope.bearing() {
    drawCircle(Carbon.copy(.17f), 84f, Offset(7f, 10f))
    drawCircle(Carbon, 82f, Offset.Zero)
    drawCircle(Nickel, 76f, Offset.Zero)
    drawCircle(Enamel, 72f, Offset.Zero)
    drawCircle(Carbon, 67f, Offset.Zero)
    repeat(36) { i ->
        rotate(i * 10f, Offset.Zero) {
            drawLine(Enamel, Offset(0f, -63f), Offset(0f, if (i % 3 == 0) -52f else -58f), 2.4f)
        }
    }
    drawCircle(Nickel, 48f, Offset.Zero)
    drawCircle(Carbon, 42f, Offset.Zero)
    drawCircle(Lacquer, 7f, Offset(57f, 0f))
}

private fun DrawScope.tonearm() {
    val tube = Path().apply {
        moveTo(-16f, -103f)
        lineTo(65f, 330f)
        cubicTo(76f, 391f, 68f, 412f, 46f, 480f)
    }
    fun pipe(color: Color, width: Float) = drawPath(tube, color, style = Stroke(width))
    translate(8f, 10f) { pipe(Color.Black.copy(.4f), 33f) }
    pipe(Carbon, 31f)
    pipe(Nickel, 21f)
    translate(-4f) { pipe(Enamel, 8f) }
    translate(6f) { pipe(Carbon.copy(.36f), 3f) }

    rotate(-10.6f, Offset.Zero) {
        drawRoundRect(Carbon, Offset(-37f, -125f), Size(74f, 65f), CornerRadius(8f))
        drawRect(Nickel, Offset(-30f, -118f), Size(60f, 51f))
        drawRect(Enamel, Offset(-21f, -118f), Size(20f, 51f))
        repeat(5) { i ->
            val y = -114f + i * 8f
            drawLine(Carbon, Offset(-32f, y), Offset(32f, y), 3f)
        }
        drawRoundRect(Carbon, Offset(-26f, -50f), Size(52f, 125f), CornerRadius(9f))
        drawRect(Nickel, Offset(-17f, -43f), Size(34f, 109f))
        drawRect(Enamel, Offset(-13f, -43f), Size(8f, 109f))
        drawRect(Carbon, Offset(-18f, 48f), Size(36f, 7f))
    }
    drawCircle(Carbon, 35f, Offset.Zero)
    drawCircle(Enamel, 28f, Offset.Zero)
    drawCircle(Nickel, 21f, Offset.Zero)
    drawCircle(Carbon, 14f, Offset.Zero)
    drawLine(Enamel, Offset(-8f, 7f), Offset(8f, -7f), 4f)

    translate(46f, 480f) {
        rotate(18f, Offset.Zero) {
            drawRoundRect(Color.Black.copy(.46f), Offset(-24f, 15f), Size(75f, 128f), CornerRadius(10f))
            drawRoundRect(Carbon, Offset(-20f, -28f), Size(40f, 49f), CornerRadius(5f))
            drawRect(Enamel, Offset(-15f, -19f), Size(30f, 7f))
            drawLine(Carbon, Offset(16f, 30f), Offset(62f, 16f), 13f, StrokeCap.Round)
            drawLine(Nickel, Offset(16f, 27f), Offset(62f, 13f), 4f, StrokeCap.Round)
            drawRoundRect(Carbon, Offset(-36f, 0f), Size(72f, 124f), CornerRadius(9f))
            drawRoundRect(Lacquer, Offset(-30f, 6f), Size(60f, 108f), CornerRadius(6f))
            drawRect(Color(0xFFF36540), Offset(-29f, 12f), Size(7f, 95f))
            drawRect(Color(0xFF8D2A1D), Offset(19f, 8f), Size(10f, 104f))
            for (x in listOf(-13f, 13f)) {
                drawCircle(Carbon, 8f, Offset(x, 26f))
                drawCircle(Enamel, 4f, Offset(x, 25f))
            }
            repeat(3) { i ->
                drawRect(Carbon, Offset(-15f, 54f + i * 10f), Size(30f, 4f))
            }
            drawRect(Enamel, Offset(-12f, 103f), Size(24f, 20f))
            drawRect(Carbon, Offset(-4f, 116f), Size(8f, 13f))
        }
    }
}
