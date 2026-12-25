package dev.bside.lizhi

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.dp
import kotlin.math.*
import kotlin.random.Random

// A single seamless grain tile keeps the paper still as the page scrolls.
private val paperGrain by lazy {
    val random = Random(1701)
    val pixels = IntArray(256 * 256) {
        val ink = random.nextInt(24)
        (ink shl 24) or 0x805736
    }
    val image = Bitmap.createBitmap(pixels, 256, 256, Bitmap.Config.ARGB_8888).asImageBitmap()
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

fun Modifier.printed(paper: Color = Paper) = drawBehind {
    drawRect(paper)
    drawRect(paperGrain)
}

// A rough, feathered edge between the river print and the underlying stock.
@Composable
fun Deckle(modifier: Modifier, paper: Color) {
    Canvas(modifier) {
        val r = Random(47)
        val edge = Path()
        edge.moveTo(0f, size.height)
        var level = .45f
        for (i in 0..320) {
            level = (level * .8f + r.nextFloat() * .2f)
            val y = level + (r.nextFloat() - .5f) * .21f + sin(i * .061f) * .115f
            edge.lineTo(i * size.width / 320f, size.height * y)
        }
        edge.lineTo(size.width, size.height)
        edge.close()
        drawPath(edge, paper)
        drawPath(edge, paperGrain)
    }
}

@Composable
fun Stamp(modifier: Modifier) {
    Canvas(modifier) {
        scale(size.width / 70f, size.height / 36f, Offset.Zero) {
            rotate(-3f, pivot = Offset(35f, 18f)) {
                val rim = Path().apply {
                    moveTo(4f, 1.5f)
                    quadraticTo(32f, 2.3f, 65f, 1f)
                    quadraticTo(69f, .7f, 68.5f, 5f)
                    lineTo(69f, 31f)
                    quadraticTo(69f, 34f, 65f, 34f)
                    lineTo(4f, 34.7f)
                    quadraticTo(1.5f, 34f, 1.6f, 31f)
                    lineTo(1f, 5f)
                    quadraticTo(1f, 1f, 4f, 1.5f)
                }
                drawPath(rim, Red)
                drawPath(rim, paperGrain)
                val rand = Random(1701)
                repeat(98) {
                    val point = if (it % 2 == 0)
                        Offset(1.5f + rand.nextFloat() * 67f, if (it % 4 == 0) 2f else 34f)
                    else Offset(if (it % 4 == 1) 1.6f else 68.5f, 3f + rand.nextFloat() * 30f)
                    drawCircle(Paper.copy(.7f), rand.nextFloat() * 1.1f, point)
                }
            }
        }
    }
}

@Composable
fun PaintedDot(modifier: Modifier, tint: Color) {
    Canvas(modifier) {
        val radius = size.minDimension / 2
        val rand = Random(56)
        val shape = Path()
        for (i in 0..220) {
            val a = i * 2f * PI.toFloat() / 220
            val r = radius * (.94f + sin(a * 4) * .013f + sin(a * 3) * .02f + rand.nextFloat() * .04f)
            val x = center.x + cos(a) * r
            val y = center.y + sin(a) * r
            if (i == 0) shape.moveTo(x, y) else shape.lineTo(x, y)
        }
        shape.close()
        drawPath(shape, tint)
        drawPath(shape, paperGrain)
        drawArc(tint, -50f, 206f, false, style = Stroke(.9.dp.toPx()))
        repeat(40) {
            val a = rand.nextFloat() * 6.28f
            val r = radius * (.90f + rand.nextFloat() * .13f)
            drawCircle(Paper.copy(.48f), radius * .015f, center + Offset(cos(a) * r, sin(a) * r))
        }
    }
}

@Composable
fun Stitches(modifier: Modifier) {
    Canvas(modifier) {
        var x = 0f
        val r = Random(12)
        while (x < size.width - 3) {
            drawCircle(Muted.copy(.7f), .63.dp.toPx(), Offset(x, center.y + r.nextFloat() - .5f))
            x += 4.dp.toPx()
        }
    }
}
