package dev.bside.lizhi

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

private fun <T> AnimatedContentTransitionScope<T>.trackChange() =
    ((slideInVertically(tween(190)) { it / 5 } + fadeIn(tween(145, delayMillis = 35))) togetherWith
        (slideOutVertically(tween(110)) { -it / 5 } + fadeOut(tween(95))))
        .using(SizeTransform { _, _ -> tween(190) })

@Composable
fun MiniPlayer(model: MusicModel, item: Track?, all: List<Track>, expand: () -> Unit) {
    val active = model.now != null
    val action = {
        when {
            item == null -> model.manage()
            active -> model.toggle()
            else -> model.play(all, item)
        }
    }
    Column(Modifier.fillMaxWidth()) {
        Deckle(Modifier.fillMaxWidth().height(9.dp), Ink)
        Row(Modifier.fillMaxWidth().printed(Ink).height(63.dp).pressClick(.983f) {
            if (active) expand() else action()
        }.padding(start = 20.dp, end = 10.dp, bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Crossfade(item?.album, animationSpec = tween(200), label = "mini cover") { album ->
                if (album == null) Image(painterResource(R.drawable.lizhi_back), null,
                    Modifier.size(41.dp).rotate(-6f).background(colorResource(R.color.portrait_red)).padding(2.dp))
                else Cover(album, Modifier.size(43.dp).rotate(-4f), 0.dp)
            }
            Spacer(Modifier.width(14.dp))
            AnimatedContent(item, Modifier.weight(1f), contentKey = { it?.id }, label = "mini title",
                transitionSpec = { trackChange() }, contentAlignment = Alignment.CenterStart) { song ->
                Column {
                    Text(song?.title ?: "连接音源", fontSize = 17.sp, color = Paper,
                        fontWeight = if (song == null) null else SongTitleWeight,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song?.let { "李志  ·  ${it.album}" } ?: "GitHub 目录 · 本地歌曲 · API", color = Line,
                        fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (item == null) {
                Action(Mark.Forward, "添加音源", 32.dp, Paper) { model.manage() }
            } else {
                PlayButton(model, false, action)
                Action(Mark.Next, "下一首", 24.dp, Paper) {
                    if (active) skip(model.controller, true)
                    else model.play(all, all.filter { it.uri != null }.getOrNull(1) ?: item)
                }
            }
        }
    }
}

private fun skip(player: MediaController?, forward: Boolean) {
    if (player == null || player.mediaItemCount == 0) return
    val target = if (forward) player.nextMediaItemIndex else player.previousMediaItemIndex
    val wrap = if (forward) 0 else player.mediaItemCount - 1
    player.seekToDefaultPosition(if (target < 0) wrap else target)
    if (player.playbackState == Player.STATE_IDLE) player.prepare()
}

@Composable
private fun PlayButton(model: MusicModel, large: Boolean, play: () -> Unit) {
    val go = !model.playing
    Box(Modifier.size(if (large) 74.dp else 48.dp).clip(CircleShape)
        .semantics { contentDescription = if (go) "播放" else "暂停" }.pressClick(.90f, play),
        contentAlignment = Alignment.Center) {
        PaintedDot(Modifier.size(if (large) 74.dp else 37.dp), if (large) Red else Paper)
        AnimatedContent(go, contentAlignment = Alignment.Center, label = "play state", transitionSpec = {
            (fadeIn(tween(120, 35)) + scaleIn(tween(150), initialScale = .64f)) togetherWith
                (fadeOut(tween(85)) + scaleOut(tween(100), targetScale = .64f))
        }) { showPlay ->
            Symbol(if (showPlay) Mark.Play else Mark.Pause, if (large) 33.dp else 18.dp,
                if (large) Paper else Ink)
        }
        if (model.buffering) CircularProgressIndicator(Modifier.fillMaxSize(.94f), color = Line, strokeWidth = 2.dp)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerPage(model: MusicModel, track: Track, byId: Map<String, Track>, close: () -> Unit) {
    var queueOpen by rememberSaveable { mutableStateOf(false) }
    val controller = model.controller
    val repeat = model.repeat
    val pages = rememberPagerState { 2 }
    val pageScope = rememberCoroutineScope()
    val lyricsOpen = pages.currentPage == 1
    val clock = remember(controller, track.id) { Playhead(controller) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(clock, lifecycle, lyricsOpen) {
        if (controller == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                clock.update()
                delay(if (lyricsOpen && controller.isPlaying) 100L else 300L)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().printed().statusBarsPadding()) {
        val size = minOf(maxWidth * .956f, maxHeight * .49f, 440.dp).coerceAtLeast(156.dp)
        val titleSize = with(LocalDensity.current) {
            ((maxWidth.value - 214f) / 4.2f / fontScale).coerceIn(16f, 25f).sp
        }
        Column(Modifier.align(Alignment.Center).widthIn(max = 560.dp).fillMaxSize()
            .verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center) {
                Box(Modifier.align(Alignment.CenterStart)) {
                    Action(Mark.Down, "收起播放器", onClick = close)
                }
                Text(stringResource(R.string.app_name), fontFamily = BrushFont,
                    letterSpacing = 1.sp, fontSize = titleSize, maxLines = 1)
                Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(48.dp).pressClick(.88f) {
                        pageScope.launch { pages.animateScrollToPage(1 - pages.targetPage,
                            animationSpec = tween(365)) }
                    }, contentAlignment = Alignment.Center) {
                        Crossfade(lyricsOpen, animationSpec = tween(135), label = "Record or lyrics") { lyrics ->
                            Text(if (lyrics) "唱片" else "歌词",
                                Modifier.rotate(-4f).border(1.dp, Red, RoundedCornerShape(3.dp))
                                    .padding(horizontal = 3.dp, vertical = 2.dp),
                                fontFamily = BrushFont, color = Red, fontSize = 15.sp, maxLines = 1)
                        }
                    }
                    Action(Mark.Queue, "播放列表") { queueOpen = true }
                }
            }
            Spacer(Modifier.weight(1f))
            HorizontalPager(pages, Modifier.fillMaxWidth().height(size)) { page ->
                // Offset the pager's translation. A swipe and a stamp tap drive the same dissolve.
                Box(Modifier.fillMaxSize().graphicsLayer {
                    val shift = (pages.currentPage - page) + pages.currentPageOffsetFraction
                    val distance = abs(shift).coerceIn(0f, 1f)
                    translationX = shift * this.size.width
                    val opacity = (1f - distance / .66f).coerceIn(0f, 1f)
                    alpha = opacity * opacity * (3f - 2f * opacity)
                    scaleX = 1f - distance * if (page == 0) .15f else .075f
                    scaleY = scaleX
                    if (page == 1) translationY = distance * 26.dp.toPx()
                }, contentAlignment = Alignment.Center) {
                    if (page == 0) {
                        Turntable(track.album, model.playing && !model.buffering, Modifier.size(size)
                            .semantics { contentDescription = if (model.playing) "暂停唱片" else "播放唱片" }
                            .pressClick(.975f, model::toggle))
                    } else {
                        LyricsPane(track, clock, lyricsOpen || pages.targetPage == 1)
                    }
                }
            }
            Spacer(Modifier.weight(1.5f))
            Column(Modifier.padding(horizontal = 29.dp, vertical = 18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AnimatedContent(track, Modifier.weight(1f), contentKey = { it.id }, label = "player title",
                        transitionSpec = { trackChange() }, contentAlignment = Alignment.CenterStart) { song ->
                        Column {
                            Text(song.title, fontSize = 28.sp, fontWeight = SongTitleWeight,
                                maxLines = 2, lineHeight = 32.sp, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(6.dp))
                            Text("李志  ·  ${song.album}", color = Muted, fontSize = 15.sp,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    LikeButton(model, track, large = true)
                }
                if (controller != null) Progress(clock)
                Spacer(Modifier.height(22.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Action(Mark.Shuffle, if (model.shuffle) "关闭随机" else "开启随机", 21.dp,
                        if (model.shuffle) Red else Muted) {
                        controller?.shuffleModeEnabled = !model.shuffle
                    }
                    Action(Mark.Previous, "上一首", 30.dp) { skip(controller, false) }
                    PlayButton(model, true, model::toggle)
                    Action(Mark.Next, "下一首", 30.dp) { skip(controller, true) }
                    Box(contentAlignment = Alignment.Center) {
                        val label = when (repeat) {
                            Player.REPEAT_MODE_ALL -> "列表循环，切换到单曲循环"
                            Player.REPEAT_MODE_ONE -> "单曲循环，切换到顺序播放"
                            else -> "顺序播放，切换到列表循环"
                        }
                        Action(Mark.Repeat, label, 21.dp, if (repeat == 0) Muted else Red) {
                            controller?.repeatMode = when (repeat) {
                                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                                else -> Player.REPEAT_MODE_OFF
                            }
                        }
                        if (repeat == Player.REPEAT_MODE_ONE) Text("1", fontSize = 10.sp, color = Red)
                    }
                }
                Spacer(Modifier.height(18.dp))
            }
            Spacer(Modifier.weight(.85f))
        }
    }
    if (!queueOpen) return
    val sheet = rememberModalBottomSheetState()
    val scope = rememberCoroutineScope()
    ModalBottomSheet(onDismissRequest = { queueOpen = false }, sheetState = sheet, containerColor = Paper) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp)) {
            Heading("播放曲目")
            Spacer(Modifier.height(12.dp))
            LazyColumn(state = rememberLazyListState(model.queue.indexOf(track.id).coerceAtLeast(0))) {
                itemsIndexed(model.queue) { i, id ->
                    val song = byId[id] ?: return@itemsIndexed
                    Row(Modifier.fillMaxWidth().pressClick(.98f) {
                        controller?.seekToDefaultPosition(i)
                        if (controller?.playbackState == Player.STATE_IDLE) controller.prepare()
                        controller?.play()
                        scope.launch {
                            sheet.hide()
                            queueOpen = false
                        }
                    }.height(58.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(song.album, Modifier.size(38.dp))
                        Text(song.title, Modifier.weight(1f).padding(horizontal = 12.dp), fontSize = 17.sp,
                            fontWeight = SongTitleWeight,
                            color = if (id == track.id) Red else Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (id == track.id) Symbol(Mark.Wave, 17.dp, Red)
                    }
                }
            }
        }
    }
}

private fun stamp(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60000, ms / 1000 % 60)

// The timeline and the highlighted verse share one position, including drag previews.
@Stable
internal class Playhead(private val controller: Player?) {
    var duration by mutableLongStateOf(0L)
        private set
    private var position by mutableLongStateOf(0L)
    var drag by mutableStateOf<Float?>(null)
    val displayMs get() = drag?.let { (it * duration).toLong() } ?: position

    fun update() {
        if (controller == null) return
        duration = controller.duration.coerceAtLeast(0)
        position = controller.currentPosition.coerceAtLeast(0)
    }

    fun seekTo(timeMs: Long) {
        if (controller == null || !controller.isCurrentMediaItemSeekable) return
        position = timeMs.coerceIn(0, if (duration > 0) duration else Long.MAX_VALUE)
        controller.seekTo(position)
    }
}

@Composable
private fun Progress(clock: Playhead) {
    val duration = clock.duration
    var drag by clock::drag
    var pressed by remember(clock) { mutableStateOf(false) }
    val touch by animateFloatAsState(if (pressed || drag != null) 1f else 0f, tween(125), label = "seek touch")
    val percent = if (duration == 0L) 0f else (clock.displayMs.toFloat() / duration).coerceIn(0f, 1f)
    fun seek(fraction: Float) {
        if (clock.duration > 0) clock.seekTo((fraction.coerceIn(0f, 1f) * clock.duration).toLong())
        drag = null
    }
    Spacer(Modifier.height(16.dp))
    Canvas(Modifier.fillMaxWidth().height(40.dp).semantics {
        contentDescription = "播放进度"
        progressBarRangeInfo = ProgressBarRangeInfo(percent, 0f..1f)
        setProgress { seek(it); true }
    }.pointerInput(clock) {
        detectTapGestures(onPress = {
            pressed = true
            try { tryAwaitRelease() } finally { pressed = false }
        }) { seek(it.x / size.width) }
    }.pointerInput(clock) {
        detectHorizontalDragGestures(
            onDragStart = { drag = (it.x / size.width).coerceIn(0f, 1f) },
            onDragEnd = { drag?.let { seek(it) } }, onDragCancel = { drag = null }
        ) { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f) }
    }) {
        val start = Offset(0f, center.y)
        val head = Offset(size.width * percent, center.y)
        drawLine(Line, start, Offset(size.width, center.y), 3.dp.toPx(), StrokeCap.Round)
        drawLine(Red, start, head, 3.dp.toPx(), StrokeCap.Round)
        if (touch > 0f) drawCircle(Red.copy(alpha = .13f * touch), (5 + 9 * touch).dp.toPx(), head)
        drawCircle(Red, (5 + 2 * touch).dp.toPx(), head)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stamp((percent * duration).toLong()), color = Ink, fontSize = 14.sp)
        Text(if (duration > 0L) stamp(duration) else "–:––", color = Ink, fontSize = 14.sp)
    }
}
