package dev.bside.lizhi

import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.Typography
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Paper = Color(0xFFF8F2E5)
val Ink = Color(0xFF231F1C)
val Muted = Color(0xFF756E64)
val Line = Color(0xFFDBD0BD)
val Red = Color(0xFFB7341B)
// Select real outlines from a single font, including for titles outside the catalog.
@OptIn(ExperimentalTextApi::class)
private fun songTi(weight: FontWeight) = Font(
    R.font.serif, weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight))
)

private val SongTi = FontFamily(
    songTi(FontWeight.Normal), songTi(FontWeight.Medium), songTi(FontWeight.Bold)
)
internal val SongTitleWeight = FontWeight.Bold
val BrushFont = FontFamily(Font(R.font.brush))

// Keep Material's type scale, but use one full face for body text, fields and controls.
private fun TextStyle.inBookFace() = copy(
    fontFamily = SongTi, fontWeight = FontWeight.Medium, fontSynthesis = FontSynthesis.None
)

internal val BookTypography = Typography().run {
    copy(
        displayLarge = displayLarge.inBookFace(), displayMedium = displayMedium.inBookFace(),
        displaySmall = displaySmall.inBookFace(), headlineLarge = headlineLarge.inBookFace(),
        headlineMedium = headlineMedium.inBookFace(), headlineSmall = headlineSmall.inBookFace(),
        titleLarge = titleLarge.inBookFace(), titleMedium = titleMedium.inBookFace(),
        titleSmall = titleSmall.inBookFace(), bodyLarge = bodyLarge.inBookFace(),
        bodyMedium = bodyMedium.inBookFace(), bodySmall = bodySmall.inBookFace(),
        labelLarge = labelLarge.inBookFace(), labelMedium = labelMedium.inBookFace(),
        labelSmall = labelSmall.inBookFace()
    )
}

// The three passes share a 24-unit grid: silhouette, carved lines and solid details.
enum class Mark(
    val path: String,
    val fill: Boolean = false,
    val lines: String? = null,
    val detail: String? = null
) {
    Search(
        "M9.8 1.2 C15.2 .9 19.7 7.3 17.3 13 L16.4 14.6 22.9 20.2 20.4 23 14.3 16.3 C8.5 20.1 1 15.8 1.2 9.7 Q1.3 2.1 9.8 1.2 Z",
        fill = true,
        lines = "M4.2 10.2 Q3.7 5.5 8.3 4 M11 14.8 Q14.6 13.7 14.9 10.3 M9.6 7.6 C12.2 7.5 12.6 11.5 9.7 11.7 C7 11.9 6.8 7.8 9.6 7.6 Z"
    ),
    Source(
        "M2 7 L21.5 6.1 22.3 20.1 2.4 21 Z M5.6 6.7 L14.8 1.3 M13.3 10 L19.2 9.7",
        lines = "M5.1 11 L5.3 16.6 M7.5 10 L7.8 17.4 M10 11 L10.2 16.1",
        detail = "M14.4 13.5 C16.8 13.4 16.8 17.4 14.4 17.4 C12 17.4 11.9 13.6 14.4 13.5 Z M19 13.2 C21.2 13.2 21.4 17 19 17 C16.5 17 16.5 13.3 19 13.2 Z"
    ),
    // Uneven lobes and a small carved highlight, like a hand-cut stamp.
    Heart(
        "M12.5 21.1 C10.5 19.8 2.4 14.4 2.1 9.2 C1.7 3.6 7.9 1.4 11.7 6.8 " +
            "C14.5 1.3 21.6 2.4 21.9 8.2 C22.2 12.1 18.5 16.1 12.5 21.1 Z",
        detail = "M4.2 9.5 Q3.4 6.1 6.9 5.5 Q5.1 6.6 4.8 9.6 Z M5.3 10.7 L7.4 13.9 L5.4 11.9 Z"
    ),
    Next(
        "M2.1 3.8 L9.7 9.9 10 4.3 18.9 11.7 15.6 14.8 16.6 13 9.8 19.8 9.5 14.3 1.4 20 2.1 12.4 1.5 13.3 Z M20.2 4 L23 3.5 22.2 20.2 19.4 19.7 Z",
        fill = true
    ),
    Previous(
        "M22.4 3.9 L14.5 10 14 4.1 5.2 12.1 9.4 15.4 7.8 13.1 14.2 20 14.6 14.1 22.7 19.7 21.8 11.7 22.6 13 Z M3.9 3.6 L1 4.2 1.8 20.1 4.6 19.7 Z",
        fill = true
    ),
    Play(
        "M5.1 1.4 L15.7 7.9 12.9 7 22.2 12 4.2 22.2 4.8 14 5.9 16.3 4.7 10.8 Z",
        fill = true
    ),
    Pause(
        "M4.4 2.7 L10.3 2.1 9.6 21.2 3.6 21.9 4.1 13.4 5.3 15.4 4 9.1 Z M14.7 3.1 L20.3 2.3 19.9 9.4 18.8 7.7 20 13.4 19.6 21.4 13.8 21.8 Z",
        fill = true
    ),
    Queue(
        "M1.7 5.1 L21.7 3.6 22 9.2 C18.8 10.2 19.1 13.4 22.3 13.5 L22.7 18.4 2.6 20.3 2.4 15 C5.4 13.8 5.2 11 2 10.3 Z",
        lines = "M6.4 8.8 L12.8 8.3 M7 12.4 L11.2 12.1 M7.2 15.8 L10 15.5",
        detail = "M15.3 7.3 Q18 7.7 18.9 10.6 L16.9 10 17.2 14.4 C17 17 12 17.6 12.2 14.8 Q12.4 12.6 15.6 12.9 Z"
    ),
    // 《红色气球》 — two crossing threads stand for shuffle.
    Shuffle(
        "M5.5 1.2 C10 .5 11.5 8.5 7.6 11.8 L8.8 13.1 5.2 13.8 5.8 12.2 C.9 11 .2 2.2 5.5 1.2 Z M17.9 4.1 C24 4.1 23.3 13.4 17.1 15 L17.5 16.5 14 15.8 15 14.5 C11.8 11.9 12.7 4.2 17.9 4.1 Z",
        fill = true,
        lines = "M4.3 7.3 Q3.5 5.6 5.1 4.2 M16.1 9.7 Q16.1 7.5 18 7",
        detail = "M6.1 12.6 Q8 18 12.2 19.4 L16.1 22.5 Q14.8 19 11 17.7 Q9 16.6 7.7 12.3 Z M15.4 15.6 Q14.4 18.1 10.8 19.3 L7 22.4 Q9.2 22.6 12.9 20.2 Q16.1 18.9 16.8 16 Z"
    ),
    Repeat(
        "M2.5 11 C2.8 3.1 13.2 .5 19.7 6.8 L15.1 7.8 M19.7 6.8 L19.2 2.5 M21.6 12.8 C21 21.5 10 23.3 4.2 17.2 L8.6 16.2 M4.2 17.2 L4.5 21.5"
    ),
    Return("M22.7 10.1 L22.2 12.7 5.7 13.5 11.2 19.7 9 20.8 1.1 12.5 10.4 3.2 11.7 5.4 6.1 11.2 16.3 10.5 14.8 11.4 Z", true),
    Forward("M1.4 11.4 L17.8 10.3 12.1 5.1 13.7 3.1 23 11.5 14.3 20.6 12.7 18.9 18.1 12.8 6.2 13.5 8.7 12.5 1 14 Z", true),
    Down("M1.3 8 L2.9 6 12 13.9 21.6 5.3 23 7.6 12 18.1 7.4 13.3 9.2 14.3 Z", true),
    Close("M5.5 4.6 Q9.5 11 19 19 M5 21 Q12 10.4 20 4.2"),
    Plus("M3 13 L22 10.5 M13.2 3 Q12 8 11 21"),
    Folder("M1.8 5.3 L8.2 4.4 11.3 7 21.3 6.2 22.2 18.9 2.9 20 Z M2.3 10.1 L21.5 9.3"),
    Link("M10 13.5 Q13 16.5 16.5 13 L20.5 9 A4.24 4.24 0 0 0 14.5 3 L12 5.5 M14 10.5 Q11 7.5 7.5 11 L3.5 15 A4.24 4.24 0 0 0 9.5 21 L12 18.5"),
    Wave("M1.2 9 L3.9 8.7 4.1 15.4 1.6 16 Z M6.2 3.9 L9 3.4 8.6 20 5.7 20.4 Z M11.1 7.1 L13.2 6.7 13.7 17.7 10.7 18 Z M15.6 2.2 L18.7 2 18.2 21.4 15.2 22 Z M20.4 9.6 L22.8 9 23 15.1 20.7 15.6 Z", true)
}

@Composable
fun Symbol(mark: Mark, size: Dp = 23.dp, tint: Color = Ink, fill: Boolean = mark.fill) {
    val path = remember(mark) { PathParser().parsePathString(mark.path).toPath() }
    val lines = remember(mark) { mark.lines?.let { PathParser().parsePathString(it).toPath() } }
    val detail = remember(mark) { mark.detail?.let { PathParser().parsePathString(it).toPath() } }
    val contrast = if (tint == Paper) Ink else Paper
    Canvas(Modifier.size(size)) {
        scale(this.size.width / 24, pivot = Offset.Zero) {
            drawPath(path, tint, style = if (fill) Fill else Stroke(1.7f, cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (lines != null) {
                drawPath(lines, if (fill) contrast else tint, style = Stroke(1.3f, cap = StrokeCap.Round))
            }
            if (detail != null && (mark != Mark.Heart || fill)) {
                drawPath(detail, if (mark == Mark.Heart) contrast else tint)
            }
            if (mark == Mark.Source) {
                drawLine(Red, Offset(16f, 8.5f), Offset(16.3f, 11.2f), 1.6f)
            }
        }
    }
}

@Composable
fun Action(mark: Mark, label: String, size: Dp = 23.dp, color: Color = Ink,
           fill: Boolean = mark.fill, onClick: () -> Unit) {
    val presses = remember { MutableInteractionSource() }
    val ink = PressInk(if (mark == Mark.Heart) .78f else .86f, mark)
    IconButton(onClick = onClick, interactionSource = presses, modifier = Modifier
        .semantics { contentDescription = label }.indication(presses, ink)) {
        Symbol(mark, size, color, fill)
    }
}

@Composable
fun Cover(album: String, modifier: Modifier, corner: Dp = 4.dp) {
    val app = LocalContext.current.applicationContext
    val bitmap by key(album) {
        val cached = remember { Covers.cached(album)?.asImageBitmap() }
        produceState(cached) {
            if (cached == null) value = withContext(Dispatchers.IO) { Covers.load(app, album)?.asImageBitmap() }
        }
    }
    val shape = RoundedCornerShape(corner)
    Box(modifier.clip(shape).background(Line).border(0.5.dp, Ink.copy(alpha = .09f), shape)) {
        val art = bitmap
        if (art != null) {
            Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Image(painterResource(R.drawable.river), null, Modifier.fillMaxSize(),
                alignment = Alignment.CenterEnd, contentScale = ContentScale.Crop)
        }
    }
}
