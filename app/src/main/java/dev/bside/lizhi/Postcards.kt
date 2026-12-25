package dev.bside.lizhi

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.floor

private data class Print(val image: Int, val scene: String, val title: String? = null, val night: Boolean = false)

private val prints = listOf(
    Print(R.drawable.river, "南京长江大桥", "南京"),
    Print(R.drawable.platform, "郑州站台，驶来的绿皮列车"),
    Print(R.drawable.rehe, "热河，街角的理发店", "热河"),
    Print(R.drawable.last_bus, "雨夜，末班车与红伞", night = true),
    Print(R.drawable.shanyin, "山阴路的夏天，梧桐下的自行车", "山阴路的夏天"),
    Print(R.drawable.ferry, "下关晨渡"),
    Print(R.drawable.sky, "天空之城，飞过南京的客机", "天空之城"),
    Print(R.drawable.snow, "雪落鸡鸣寺，墙头的红梅")
)

@Composable
private fun NightStatusBar() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.isAppearanceLightStatusBars = false
        onDispose { bars.isAppearanceLightStatusBars = true }
    }
}

// Keep the gradient under the clock as the artwork scrolls. Bring back paper
// only when the torn bottom edge of the print approaches the system icons.
@Composable
internal fun PostcardStatusBar(state: PagerState, list: LazyListState, top: Dp, active: Boolean) {
    if (top <= 0.dp) return
    val density = LocalDensity.current
    val paper by remember(list, top, density) {
        val edge = with(density) { (top + 15.dp).toPx() }
        val fade = with(density) { 36.dp.toPx() }
        derivedStateOf {
            val first = list.layoutInfo.visibleItemsInfo.firstOrNull()
            if (first == null || first.index != 0) 1f
            else ((edge + fade - first.offset - first.size) / fade).coerceIn(0f, 1f)
        }
    }
    val night = prints[(state.currentPage - 1).mod(prints.size)].night
    if (active && night && paper < .5f) NightStatusBar()
    Spacer(Modifier.fillMaxWidth().height(top + 18.dp).drawWithCache {
        val tint = if (night) Color(0xFF122B45) else Color(0xFFFFE9CB)
        val wash = Brush.verticalGradient(
            0f to tint.copy(.85f), top.toPx() / size.height * .8f to tint.copy(.73f),
            1f to tint.copy(0f)
        )
        val sheet = Brush.verticalGradient(
            listOf(Paper, Paper.copy(0f)), startY = top.toPx(), endY = (top + 9.dp).toPx()
        )
        onDrawBehind {
            if (paper < 1f) drawRect(wash, alpha = 1f - paper)
            if (paper > 0f) drawRect(sheet, alpha = paper)
        }
    })
}

// The top 68 rows of the Shanyin print end abruptly at the tree canopy.
// Frame from the road up so the bicycle stays in view.
private val shanyinCrop = object : ContentScale {
    override fun computeScaleFactor(srcSize: Size, dstSize: Size) =
        ContentScale.Crop.computeScaleFactor(Size(srcSize.width, srcSize.height * .89f), dstSize)
}

// One extra sheet at each end lets both directions wrap in a single swipe.
@Composable
fun rememberPostcards() = rememberPagerState(initialPage = 1) { prints.size + 2 }

@Composable
fun Postcards(state: PagerState, top: Dp, visible: Boolean, search: () -> Unit, source: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val accessibility = LocalContext.current.getSystemService(AccessibilityManager::class.java)
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(state) {
        // Returning from another page or the background can interrupt an animation.
        snapshotFlow {
            if (state.isScrollInProgress) null else state.currentPage to state.currentPageOffsetFraction
        }.collect { idle ->
            if (idle != null) {
                val (page, offset) = idle
                val target = (page - 1).mod(prints.size) + 1
                if (page != target || abs(offset) > .001f) state.scrollToPage(target)
            }
        }
    }
    LaunchedEffect(state, lifecycle, visible, pressed) {
        if (!visible || pressed) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (isActive) {
                delay(7000)
                if (state.isScrollInProgress || accessibility?.isTouchExplorationEnabled == true ||
                    coroutineContext[MotionDurationScale]?.scaleFactor == 0f) continue
                if (state.currentPage in 1..prints.size) {
                    // A swipe can cancel just the animation, leaving the timer alive.
                    launch { state.animateScrollToPage(state.currentPage + 1, animationSpec = tween(800)) }.join()
                }
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth.coerceAtMost(560.dp)
        HorizontalPager(state, Modifier.fillMaxWidth().padding(bottom = 10.dp).pointerInput(Unit) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                pressed = true
                try { waitForUpOrCancellation() } finally { pressed = false }
            }
        }) { page ->
            val index = (page - 1).mod(prints.size)
            val print = prints[index]
            Box(Modifier.fillMaxWidth().clearAndSetSemantics {
                contentDescription = "${print.scene}，第 ${index + 1} 张，共 ${prints.size} 张"
            }) {
                Image(painterResource(print.image), null,
                    Modifier.fillMaxWidth().height(width * .435f + top),
                    contentScale = if (print.image == R.drawable.shanyin) shanyinCrop else ContentScale.Crop,
                    alignment = when (print.image) {
                        R.drawable.rehe -> Alignment.CenterEnd
                        R.drawable.shanyin -> Alignment.BottomCenter
                        else -> Alignment.Center
                    })
                val title = print.title ?: return@Box
                Row(Modifier.padding(start = 19.dp, top = top + width * .047f)
                    .height(width * .17f), verticalAlignment = Alignment.CenterVertically) {
                    val lettering = width * when (title.length) {
                        2 -> .149f
                        4 -> .111f
                        else -> .073f
                    }
                    Text(title, fontFamily = BrushFont, color = Ink, maxLines = 1,
                        fontSize = with(LocalDensity.current) { lettering.toSp() },
                        letterSpacing = with(LocalDensity.current) { (lettering * -.045f).toSp() })
                    Spacer(Modifier.width(6.dp))
                    Seal("李志")
                }
            }
        }
        Deckle(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 10.dp).height(10.dp), Paper)
        Stops(state, Modifier.align(Alignment.BottomCenter))
        val pageWidth = maxWidth
        Row(Modifier.align(Alignment.TopEnd).padding(top = top + 2.dp, end = 7.dp)) {
            PrintAction(state, 1f - 79.dp / pageWidth, Mark.Search, "搜索", 24.dp, search)
            PrintAction(state, 1f - 31.dp / pageWidth, Mark.Source, "音源设置", 27.dp, source)
        }
    }
}

@Composable
private fun PrintAction(
    state: PagerState, x: Float, mark: Mark, label: String, size: Dp, onClick: () -> Unit
) {
    // While dragging the two buttons can lie over different sheets.
    val night by remember(state, x) {
        derivedStateOf {
            val page = state.currentPage + floor(state.currentPageOffsetFraction + x).toInt()
            prints[(page - 1).mod(prints.size)].night
        }
    }
    Box(Modifier.size(48.dp).drawWithCache {
        val tint = if (night) Color(0xFF162D42) else Color(0xFFFFE9CB)
        val wash = Brush.radialGradient(listOf(tint.copy(.78f), tint.copy(0f)), radius = 29.dp.toPx())
        onDrawBehind { drawCircle(wash, 29.dp.toPx()) }
    }, contentAlignment = Alignment.Center) {
        Action(mark, label, size, if (night) Paper else Ink, onClick = onClick)
    }
}

@Composable
fun Seal(name: String, size: Dp = 11.dp) {
    val type = with(LocalDensity.current) { size.toSp() }
    Text(name.toList().joinToString("\n"), Modifier.rotate(-3f)
        .border(1.dp, Red, RoundedCornerShape(2.dp)).padding(horizontal = 1.5.dp, vertical = 2.dp),
        fontSize = type, lineHeight = type, fontFamily = BrushFont, color = Red)
}

@Composable
private fun Stops(state: PagerState, modifier: Modifier) {
    Canvas(modifier.size(100.dp, 10.dp)) {
        val interval = (size.width - size.height) / (prints.size - 1)
        val start = Offset(center.y, center.y)
        drawLine(Muted.copy(.45f), start, Offset(size.width - center.y, center.y),
            .75.dp.toPx(), StrokeCap.Round)
        val position = (state.currentPage - 1).mod(prints.size) + state.currentPageOffsetFraction
        repeat(prints.size) { i ->
            val point = start + Offset(i * interval, 0f)
            val distance = abs(position - i)
            val weight = (1f - minOf(distance, prints.size - distance)).coerceIn(0f, 1f)
            drawCircle(lerp(Muted, Red, weight), (2f + 1.55f * weight).dp.toPx(), point)
            drawCircle(Paper, (1.1f * (1f - weight)).dp.toPx(), point)
        }
    }
}
