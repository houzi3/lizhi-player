package dev.bside.lizhi

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun LyricsPane(track: Track, clock: Playhead, visible: Boolean) {
    val context = LocalContext.current.applicationContext
    val store = remember(context) { LyricsStore(File(context.filesDir, "lyrics")) }
    var lines by remember(track.id) { mutableStateOf<List<LyricLine>?>(null) }
    var failed by remember(track.id) { mutableStateOf(false) }
    var attempt by remember(track.id) { mutableIntStateOf(0) }
    // A local cache hit should slide straight into view without flashing a loading label.
    var loading by remember(track.id, attempt) { mutableStateOf(false) }
    LaunchedEffect(track.id, visible, lines, failed, attempt) {
        if (visible && lines == null && !failed) {
            delay(220)
            loading = true
        }
    }
    LaunchedEffect(track.id, visible, attempt) {
        if (!visible || lines != null || failed) return@LaunchedEffect
        try {
            val result = withContext(Dispatchers.IO) { store.load(track, refresh = attempt > 0) }
            if (lines == null) lines = result
        } catch (_: IOException) {
            if (lines == null) failed = true
        }
    }

    val scope = rememberCoroutineScope()
    var pendingId by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (pendingId != track.id) {
            Toast.makeText(context, "已切歌，请重新选择歌词", Toast.LENGTH_SHORT).show()
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            try {
                lines = withContext(Dispatchers.IO) {
                    val input = context.contentResolver.openInputStream(uri) ?: throw IOException()
                    input.bufferedReader().use { store.importLrc(track, it) }
                }
                failed = false
            } catch (e: IllegalArgumentException) {
                Toast.makeText(context, e.message, Toast.LENGTH_SHORT).show()
            } catch (_: IOException) {
                Toast.makeText(context, "无法读取歌词文件", Toast.LENGTH_SHORT).show()
            } catch (_: SecurityException) {
                Toast.makeText(context, "没有读取歌词的权限", Toast.LENGTH_SHORT).show()
            }
        }
    }
    val importFile = {
        pendingId = track.id
        // Many Android file providers report .lrc as application/octet-stream.
        picker.launch(arrayOf("*/*"))
    }
    val current = lines
    if (!current.isNullOrEmpty()) {
        key(track.id, current) { TimedLines(current, clock, importFile) }
    } else if (failed || current != null || loading) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(when {
                failed -> "暂时连不上歌词服务"
                current == null -> "正在查找歌词…"
                else -> "没找到这个版本的同步歌词"
            }, fontSize = 18.sp, color = Ink)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (failed || current != null) TextButton(onClick = {
                    lines = null
                    failed = false
                    attempt++
                }) { Text("重试", color = Muted) }
                TextButton(onClick = importFile) { Text("导入 LRC", color = Red) }
            }
        }
    }
}

@Composable
private fun TimedLines(lines: List<LyricLine>, clock: Playhead, importFile: () -> Unit) {
    val active by remember(clock, lines) { derivedStateOf { Lrc.current(lines, clock.displayMs) } }
    val state = rememberLazyListState(active.coerceAtLeast(0))
    val dragging by state.interactionSource.collectIsDraggedAsState()
    var browsing by remember { mutableStateOf(false) }
    LaunchedEffect(dragging, state.isScrollInProgress) {
        if (dragging) browsing = true
        else if (browsing && !state.isScrollInProgress) {
            delay(3500)
            browsing = false
        }
    }
    val height = 48.dp
    val heightPx = with(LocalDensity.current) { height.roundToPx() }
    val seeking = clock.drag != null
    LaunchedEffect(active, browsing, dragging, seeking) {
        if ((browsing || dragging) && !seeking) return@LaunchedEffect
        if (seeking) browsing = false
        val target = active.coerceAtLeast(0)
        fun targetRow() = state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
        if (targetRow() == null) state.scrollToItem(target)
        val row = targetRow() ?: return@LaunchedEffect
        val distance = row.offset + (row.size - heightPx) / 2
        if (distance == 0) return@LaunchedEffect
        if (seeking) state.scrollToItem(target, (row.size - heightPx) / 2)
        else state.animateScrollBy(distance.toFloat(), tween(240))
    }

    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val edge = ((maxHeight - height) / 2).coerceAtLeast(0.dp)
            LazyColumn(Modifier.fillMaxSize().fadeEdges(), state, contentPadding = PaddingValues(vertical = edge)) {
                itemsIndexed(lines, key = { _, line -> line.timeMs }) { index, line ->
                    val current = index == active
                    val color by animateColorAsState(if (current) Red else Muted, tween(210), label = "verse")
                    Box(Modifier.fillMaxWidth().heightIn(min = height).semantics { selected = current }
                        .pressClick(.97f) {
                            clock.seekTo(line.timeMs)
                            browsing = false
                        }.padding(horizontal = 26.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
                        Text(line.text,
                            color = color, textAlign = TextAlign.Center, letterSpacing = .6.sp,
                            fontWeight = FontWeight.Normal,
                            fontSize = 18.sp, lineHeight = 27.sp)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.End) {
            AnimatedVisibility(browsing, enter = fadeIn(), exit = fadeOut()) {
                TextButton(onClick = { browsing = false }) { Text("跟随播放", color = Red) }
            }
            TextButton(onClick = importFile) { Text("导入 LRC", color = Muted) }
        }
    }
}

// Fade only the text so the paper texture underneath stays continuous.
private fun Modifier.fadeEdges() = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    val mask = Brush.verticalGradient(
        0f to Color.Transparent, .14f to Color.Black, .86f to Color.Black, 1f to Color.Transparent
    )
    onDrawWithContent {
        drawContent()
        drawRect(mask, blendMode = BlendMode.DstIn)
    }
}
