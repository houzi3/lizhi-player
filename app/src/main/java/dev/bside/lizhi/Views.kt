package dev.bside.lizhi

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val featured = listOf(
    "1701" to "热河", "F" to "山阴路的夏天", "我爱南京" to "天空之城",
    "梵高先生" to "梵高先生", "你好，郑州" to "关于郑州的记忆", "被禁忌的游戏" to "黑色信封",
    "这个世界会好吗" to "和你在一起", "在每一条伤心的应天大街上" to "在每一条伤心的应天大街上"
)

private fun List<Track>.ordered(): List<Track> {
    val priority = featured.withIndex().associate { it.value to it.index }
    return sortedWith(compareBy<Track> { it.uri == null }
        .thenBy { priority[it.album to it.title] ?: Int.MAX_VALUE })
}

private enum class Shelf { Home, Albums, Search }

// AnimatedContent keeps the previous page composed until its exit finishes.
private fun Modifier.activePage(active: Boolean): Modifier = if (active) this else
    clearAndSetSemantics {}.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }

// Keep the album and its parent together while both drawings are on screen.
private data class LibraryPage(val shelf: Shelf, val album: String? = null) {
    val depth get() = (if (shelf == Shelf.Home) 0 else 1) + if (album != null) 1 else 0
}

private fun AnimatedContentTransitionScope<LibraryPage>.pageMotion(): ContentTransform =
    if (targetState.depth > initialState.depth) {
        slideInHorizontally(tween(285)) { it } togetherWith
            (slideOutHorizontally(tween(285)) { -it / 5 } + fadeOut(tween(260), .72f))
    } else {
        ((slideInHorizontally(tween(245)) { -it / 5 } + fadeIn(tween(220), .72f)) togetherWith
            slideOutHorizontally(tween(245)) { it }).apply { targetContentZIndex = -1f }
    }

private fun AnimatedContentTransitionScope<Boolean>.playerMotion(): ContentTransform =
    if (targetState) {
        slideInVertically(tween(330)) { it } togetherWith
            (scaleOut(tween(330), .965f) + fadeOut(tween(300), .78f))
    } else {
        ((scaleIn(tween(270), .965f) + fadeIn(tween(230), .78f)) togetherWith
            slideOutVertically(tween(270)) { it }).apply { targetContentZIndex = -1f }
    }

@Composable
fun BSide(model: MusicModel) {
    val colors = lightColorScheme(primary = Red, onPrimary = Color.White, surface = Paper,
        onSurface = Ink, onSurfaceVariant = Muted, background = Paper, outline = Line,
        surfaceContainer = Paper, surfaceContainerLow = Paper)
    MaterialTheme(colorScheme = colors, typography = BookTypography) {
        var shelf by rememberSaveable { mutableStateOf(Shelf.Home) }
        var album by rememberSaveable { mutableStateOf<String?>(null) }
        var showPlayer by rememberSaveable { mutableStateOf(false) }
        val all = remember(model.songs) { model.songs.ordered() }
        val byId = remember(all) { all.associateBy { it.id } }
        val current = byId[model.now]
        val expanded = showPlayer && current != null
        val focus = LocalFocusManager.current
        fun back() {
            when {
                expanded -> showPlayer = false
                album != null -> album = null
                else -> { focus.clearFocus(); shelf = Shelf.Home }
            }
        }
        BackHandler(expanded || shelf != Shelf.Home || album != null) { back() }
        LaunchedEffect(model.now, model.controller) {
            if (model.controller != null && model.now == null) showPlayer = false
        }
        val saved = rememberSaveableStateHolder()
        // safeDrawing also includes the keyboard, which would resize the entire library.
        val system = WindowInsets.systemBars.union(WindowInsets.displayCutout)
        Box(Modifier.fillMaxSize().printed()
            .windowInsetsPadding(system.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
            AnimatedContent(expanded, Modifier.fillMaxSize(), transitionSpec = { playerMotion() },
                label = "Player sheet") { player ->
                Box(Modifier.fillMaxSize().activePage(player == expanded)) {
                    if (player) {
                        if (current != null) PlayerPage(model, current, byId) { showPlayer = false }
                    } else saved.SaveableStateProvider("library") {
                        LibraryPane(model, all, byId, current, LibraryPage(shelf, album), !expanded,
                            open = { shelf = it }, select = { album = it }, back = ::back,
                            expand = { focus.clearFocus(); showPlayer = true })
                    }
                }
            }
            if (model.showSource) SourceSheet(model)
        }
    }
}

@Composable
private fun LibraryPane(
    model: MusicModel, all: List<Track>, byId: Map<String, Track>, current: Track?,
    page: LibraryPage, visible: Boolean, open: (Shelf) -> Unit, select: (String) -> Unit,
    back: () -> Unit, expand: () -> Unit
) {
    val compact = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.width.toDp().coerceAtMost(680.dp).value / fontScale < 355
    }
    val homeState = rememberLazyListState()
    val albumState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val carousel = rememberLazyListState()
    val postcards = rememberPostcards()
    val albums = remember(all) { all.distinctBy { it.album } }
    val first = remember(all) { all.firstOrNull { it.uri != null } }
    var tab by rememberSaveable { mutableStateOf("歌本") }
    val top = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues().calculateTopPadding()
    val atTop by remember { derivedStateOf { !homeState.canScrollBackward } }

    val searching = page.shelf == Shelf.Search
    val library = if (searching) LibraryPage(Shelf.Home) else page
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 680.dp).fillMaxSize().activePage(!searching)) {
            AnimatedContent(library, Modifier.weight(1f).fillMaxWidth(), transitionSpec = { pageMotion() },
                label = "Library page") { screen ->
                val active = visible && screen == page
                Box(Modifier.fillMaxSize().activePage(screen == library).printed()) {
                    when {
                        screen.album != null -> {
                            val tracks = remember(model.songs, screen.album) {
                                model.songs.filter { it.album == screen.album }
                            }
                            AlbumPage(screen.album, model, tracks, back)
                        }
                        screen.shelf == Shelf.Albums -> Column(Modifier.statusBarsPadding()) {
                            PageTitle("全部唱片", back)
                            LazyVerticalGrid(GridCells.Adaptive(140.dp), state = albumState,
                                contentPadding = PaddingValues(20.dp, 12.dp, 20.dp, 24.dp),
                                verticalArrangement = Arrangement.spacedBy(23.dp),
                                horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                items(albums.sortedBy { it.year ?: 3000 }, key = { it.album }) {
                                    AlbumTile(it, Modifier.fillMaxWidth(), true) { select(it.album) }
                                }
                            }
                        }
                        else -> {
                            val list = remember(all, tab, model.likes, model.recent) {
                                when (tab) {
                                    "喜欢" -> all.filter { it.id in model.likes }
                                    "听过" -> model.recent.mapNotNull { byId[it] }
                                    else -> all
                                }
                            }
                            LazyColumn(Modifier.fillMaxSize(), state = homeState,
                                contentPadding = PaddingValues(bottom = 20.dp)) {
                                item(key = "postcards") {
                                    Postcards(postcards, top,
                                        visible = active && atTop && !model.showSource && !homeState.isScrollInProgress,
                                        search = { open(Shelf.Search) }, source = { model.manage() })
                                }
                                item(key = "records") {
                                    Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 5.dp)
                                        .fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Heading("唱片架")
                                        Stitches(Modifier.weight(1f).height(6.dp).padding(horizontal = 12.dp))
                                        Row(Modifier.height(48.dp).pressClick { open(Shelf.Albums) }
                                            .padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("全部 ${albums.size} 张", fontSize = 16.sp, color = Ink, maxLines = 1)
                                            Spacer(Modifier.width(3.dp))
                                            Symbol(Mark.Forward, 22.dp, Ink)
                                        }
                                    }
                                    LazyRow(state = carousel, contentPadding = PaddingValues(20.dp, 9.dp, 22.dp, 9.dp),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        itemsIndexed(albums, key = { _, it -> it.album }) { i, item ->
                                            val angle = when (i % 4) { 0 -> -3.2f; 1 -> 2.3f; 2 -> -1.8f; else -> 3.4f }
                                            AlbumTile(item, Modifier.fillParentMaxWidth(.295f).rotate(angle), false) {
                                                select(item.album)
                                            }
                                        }
                                    }
                                }
                                stickyHeader(key = "tabs") {
                                    Row(Modifier.fillMaxWidth().printed().padding(start = 9.dp, end = 13.dp, top = top)
                                        .height(49.dp), verticalAlignment = Alignment.CenterVertically) {
                                        listOf("歌本", "喜欢", "听过").forEach { name ->
                                            SongTab(name, tab == name, compact) {
                                                tab = name
                                                if (homeState.firstVisibleItemIndex >= 2) homeState.requestScrollToItem(2)
                                            }
                                        }
                                        Spacer(Modifier.weight(1f))
                                        if (list.isNotEmpty()) Shuffle(model, list, compact = compact)
                                    }
                                }
                                if (list.isEmpty()) item(key = "empty") {
                                    Box(Modifier.animateItem()) {
                                        Empty(when (tab) {
                                            "喜欢" -> "点一下歌名旁的爱心，把喜欢的歌收在这里"
                                            "听过" -> "听过的歌，会按时间留在这里"
                                            else -> "正在翻阅曲库…"
                                        })
                                    }
                                }
                                songs(list, model)
                            }
                            PostcardStatusBar(postcards, homeState, top, active)
                        }
                    }
                }
            }
            MiniPlayer(model, current ?: first, all, expand)
        }

        // Cover the library with paper before revealing the search text. Only this layer moves
        // with the keyboard, so closing search never shifts the home page or its player.
        AnimatedVisibility(searching, Modifier.widthIn(max = 680.dp).fillMaxSize().activePage(searching),
            enter = fadeIn(tween(105)), exit = fadeOut(tween(115, delayMillis = 40))) {
            val lift = with(LocalDensity.current) { 12.dp.roundToPx() }
            val reveal = Modifier.animateEnterExit(
                enter = fadeIn(tween(125, delayMillis = 55)) + slideInVertically(tween(180)) { -lift },
                exit = fadeOut(tween(85)) + slideOutVertically(tween(125)) { -lift }
            )
            val ready = visible && searching && transition.currentState == EnterExitState.Visible
            Column(Modifier.fillMaxSize().printed().imePadding()) {
                Box(Modifier.weight(1f).fillMaxWidth().then(reveal)) {
                    Search(model, all, ready, back)
                }
                if (current != null) MiniPlayer(model, current, all, expand)
            }
        }
    }
}

@Composable
private fun SongTab(name: String, active: Boolean, compact: Boolean, onClick: () -> Unit) {
    val tint by animateColorAsState(if (active) Paper else Muted, tween(120), label = "Tab ink")
    Box(Modifier.heightIn(min = 48.dp).selectable(active, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center) {
        AnimatedVisibility(active, Modifier.matchParentSize().padding(horizontal = 2.dp, vertical = 6.dp),
            enter = fadeIn(tween(100)) + scaleIn(spring(.62f, 640f), 1.18f),
            exit = fadeOut(tween(95)) + scaleOut(tween(110), .9f)) {
            Stamp(Modifier.fillMaxSize())
        }
        Text(name, Modifier.padding(horizontal = if (compact) 8.dp else 13.dp),
            fontSize = if (compact) 19.sp else 21.sp, maxLines = 1, fontFamily = BrushFont, color = tint)
    }
}

@Composable
fun Heading(text: String) {
    Text(text, fontSize = 27.sp, fontFamily = BrushFont, letterSpacing = .5.sp, color = Ink, maxLines = 1)
}

@Composable
private fun AlbumTile(item: Track, modifier: Modifier, year: Boolean, click: () -> Unit) {
    Column(modifier.pressClick(.95f, click).shadow(3.dp)
        .background(Color(0xFFFFFCF5)).padding(4.dp)) {
        Cover(item.album, Modifier.fillMaxWidth().aspectRatio(1f), 0.dp)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 3.dp, start = 3.dp, end = 3.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(item.album, Modifier.weight(1f), fontSize = 14.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = Ink)
            if (year && item.year != null) Text(item.year.toString(), fontSize = 14.sp, color = Muted)
        }
    }
}

@Composable
private fun PageTitle(title: String, back: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp).height(58.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Action(Mark.Return, "返回", onClick = back)
        Heading(title)
    }
}

@Composable
private fun AlbumPage(album: String, model: MusicModel, tracks: List<Track>, back: () -> Unit) {
    Column(Modifier.statusBarsPadding()) {
        PageTitle("唱片", back)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 20.dp)) {
            item {
                Row(Modifier.padding(20.dp, 12.dp, 20.dp, 20.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Cover(album, Modifier.size(130.dp).rotate(-3f).shadow(5.dp)
                        .background(Color.White).padding(5.dp), 0.dp)
                    Column(Modifier.padding(start = 18.dp)) {
                        Text(album, fontSize = 22.sp, color = Ink)
                        Spacer(Modifier.height(8.dp))
                        Text(listOfNotNull("李志", tracks.firstOrNull()?.year?.toString())
                            .joinToString("  ·  "), fontSize = 14.sp, color = Muted)
                    }
                }
                Row(Modifier.padding(start = 20.dp, end = 14.dp).fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("${tracks.size} 首", fontSize = 14.sp, color = Muted)
                    Spacer(Modifier.weight(1f))
                    Shuffle(model, tracks)
                }
            }
            songs(tracks, model, numbered = true)
        }
    }
}

@Composable
private fun Search(model: MusicModel, all: List<Track>, active: Boolean, back: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var autoFocus by rememberSaveable { mutableStateOf(true) }
    val tracks = remember(all, query) {
        val term = query.trim()
        if (term.isEmpty()) all else all.filter {
            it.title.contains(term, true) || it.album.contains(term, true)
        }
    }
    val field = remember { FocusRequester() }
    val focus = LocalFocusManager.current
    LaunchedEffect(active) {
        if (active && autoFocus) {
            field.requestFocus()
            autoFocus = false
        }
    }
    Column(Modifier.statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp, 8.dp, 12.dp, 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Action(Mark.Return, "返回", onClick = back)
            Box(Modifier.weight(1f).height(48.dp).background(Line.copy(.6f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.CenterStart) {
                BasicTextField(query, { query = it },
                    Modifier.fillMaxSize().focusRequester(field),
                    singleLine = true, cursorBrush = SolidColor(Red),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
                    textStyle = LocalTextStyle.current.copy(color = Ink, fontSize = 16.sp)) { input ->
                    Box(Modifier.fillMaxSize().padding(start = 14.dp, end = 45.dp),
                        contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            Text("想听哪首歌，哪张唱片？", color = Muted)
                        }
                        input()
                    }
                }
                androidx.compose.animation.AnimatedVisibility(query.isNotEmpty(), Modifier.align(Alignment.CenterEnd),
                    enter = fadeIn(tween(120)) + scaleIn(tween(150)),
                    exit = fadeOut(tween(90)) + scaleOut(tween(120))) {
                    Action(Mark.Close, "清空", 18.dp) { query = "" }
                }
            }
        }
        key(query) {
            LazyColumn {
                if (tracks.isEmpty()) item { Empty("歌本里没找到，换个名字试试") }
                songs(tracks, model)
            }
        }
    }
}

@Composable
private fun Shuffle(model: MusicModel, tracks: List<Track>, compact: Boolean = false) {
    Row(Modifier.sizeIn(minWidth = 46.dp, minHeight = 48.dp).semantics {
        contentDescription = "随机播放"
    }.pressClick(.91f) {
        val playable = tracks.filter { it.uri != null }
        if (playable.isEmpty()) model.manage(
            if (model.source != null) "这份列表里还没有可播放的歌" else null
        ) else model.play(playable, playable.random(), random = true)
    }.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Symbol(Mark.Shuffle, 24.dp, Red)
        Spacer(Modifier.width(5.dp))
        Text(if (compact) "随机" else "随便听听", color = Red, fontFamily = BrushFont,
            fontSize = if (compact) 16.sp else 18.sp, maxLines = 1)
    }
}

@Composable
private fun Empty(text: String) {
    Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 15.sp, color = Muted)
    }
}

private fun LazyListScope.songs(tracks: List<Track>, model: MusicModel, numbered: Boolean = false) {
    itemsIndexed(tracks, key = { _, it -> it.id }) { i, song ->
        val active = model.now == song.id
        val missing = model.source != null && song.uri == null
        Row(Modifier.fillMaxWidth().animateItem(
            fadeInSpec = tween(165), placementSpec = tween(225), fadeOutSpec = tween(100)
        ).pressClick(.98f) {
            if (active) model.toggle() else model.play(tracks, song)
        }.heightIn(min = 57.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            val numberWidth = with(LocalDensity.current) { maxOf(37.dp, 34.sp.toDp()) }
            Box(Modifier.width(numberWidth), contentAlignment = Alignment.CenterStart) {
                if (active) Symbol(if (model.playing) Mark.Wave else Mark.Pause, 21.dp, Red)
                else Text((i + 1).toString().padStart(2, '0'), fontSize = 16.sp, maxLines = 1,
                    color = if (missing) Muted else Red)
            }
            BoxWithConstraints(Modifier.weight(1f)) {
                val available = maxWidth
                val titleWidth = when {
                    numbered -> available
                    song.album.length <= 2 -> available * .75f
                    else -> available * .60f
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(song.title, Modifier.widthIn(max = titleWidth),
                        fontWeight = SongTitleWeight, fontSize = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = if (active) Red else if (missing) Muted else Ink)
                    if (!numbered) {
                        Stitches(Modifier.weight(1f).height(10.dp).padding(horizontal = 8.dp))
                        Text(song.album, Modifier.widthIn(max = available * .34f), fontSize = 12.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted)
                    }
                }
            }
            if (missing) Box(Modifier.padding(start = 5.dp)) { Symbol(Mark.Link, 14.dp, Muted) }
            LikeButton(model, song)
        }
    }
}

@Composable
fun LikeButton(model: MusicModel, item: Track, large: Boolean = false) {
    val liked = item.id in model.likes
    val tint by animateColorAsState(if (liked) Red else Ink.copy(alpha = .73f),
        tween(155), label = "Favorite ink")
    Action(Mark.Heart, if (liked) "取消喜欢" else "喜欢这首歌",
        if (large) 33.dp else 26.dp, tint, liked) { model.like(item.id) }
}
