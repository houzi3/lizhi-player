package dev.bside.lizhi

import android.app.Application
import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray

class MainActivity : ComponentActivity() {
    private val model by viewModels<MusicModel>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The paper theme stays light even when the device switches to dark mode.
        enableEdgeToEdge(statusBarStyle = SystemBarStyle.light(
            android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT
        ))
        setContent { BSide(model) }
    }
}

internal fun SharedPreferences.readRecent(): List<String> {
    val ids = JSONArray(getString("recent", "[]")!!)
    return List(ids.length()) { ids.getString(it) }
}

class MusicModel(app: Application) : AndroidViewModel(app) {
    private val library = Library(app)
    private val prefs = app.getSharedPreferences("user", 0)
    val connection = PlayerConnection(app)
    internal var catalog by mutableStateOf(LibrarySnapshot())
        private set
    val songs get() = catalog.tracks
    var repoUpdated by mutableStateOf(false)
        private set
    var likes by mutableStateOf(prefs.getStringSet("liked", emptySet()).orEmpty().toSet())
        private set
    var recent by mutableStateOf(prefs.readRecent())
        private set
    var bluetoothLyrics by mutableStateOf(prefs.getBoolean(BLUETOOTH_LYRICS, false))
        private set
    var busy by mutableStateOf(false)
        private set
    var source by mutableStateOf(library.source)
        private set
    var label by mutableStateOf(library.sourceLabel)
        private set
    var sourceError by mutableStateOf<String?>(null)
    var showSource by mutableStateOf(false)
    var now by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var buffering by mutableStateOf(false)
        private set
    var repeat by mutableIntStateOf(Player.REPEAT_MODE_OFF)
        private set
    var shuffle by mutableStateOf(false)
        private set
    var queue by mutableStateOf(emptyList<String>())
        private set
    val controller get() = connection.controller.value

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            sync(player, events.contains(Player.EVENT_TIMELINE_CHANGED))
        }
    }

    private val historyListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == "recent") recent = prefs.readRecent()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(historyListener)
        viewModelScope.launch {
            var previous: MediaController? = null
            connection.controller.collect { player ->
                previous?.removeListener(listener)
                previous = player
                player?.addListener(listener)
                sync(player, true)
            }
        }
        viewModelScope.launch {
            val initial = catalog
            val saved = withContext(Dispatchers.IO) { library.cached() }
            if (catalog !== initial) return@launch
            catalog = saved
            val before = catalog
            val fresh = withContext(Dispatchers.IO) { runCatching { library.refresh() }.getOrNull() }
            if (fresh != null && catalog === before && !busy && saved != fresh) applySnapshot(fresh)
        }
    }

    private fun sync(player: Player?, timeline: Boolean) {
        now = player?.currentMediaItem?.mediaId
        buffering = player?.playbackState == Player.STATE_BUFFERING
        playing = player != null && player.playWhenReady &&
            (player.playbackState == Player.STATE_READY || buffering)
        repeat = player?.repeatMode ?: Player.REPEAT_MODE_OFF
        shuffle = player?.shuffleModeEnabled ?: false
        if (timeline) queue = if (player == null) emptyList() else
            List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId }
    }

    fun bluetoothLyrics(enabled: Boolean) {
        bluetoothLyrics = enabled
        prefs.edit { putBoolean(BLUETOOTH_LYRICS, enabled) }
    }

    fun like(id: String) {
        likes = if (id in likes) likes - id else likes + id
        prefs.edit { putStringSet("liked", likes) }
    }

    fun manage(message: String? = null) {
        repoUpdated = false
        sourceError = message
        showSource = true
    }

    fun play(tracks: List<Track>, start: Track, random: Boolean = false) {
        if (start.uri == null) {
            manage(if (source != null) "当前音源里没有《${start.title}》的这个版本" else null)
            return
        }
        connection.play(tracks.filter { it.uri != null }, start, random)
    }

    fun toggle() {
        val player = controller ?: return
        if (playing) player.pause() else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            if (player.playbackState == Player.STATE_IDLE) player.prepare()
            player.play()
        }
    }

    fun importRepository(address: String) = change(directory = true) {
        library.importRepository(address)
    }
    fun resetRepository() = change(directory = true) { library.resetRepository() }
    fun connect(api: String) = change { library.importApi(api) }
    fun folder(uri: Uri) = change { library.importFolder(uri) }
    fun disconnect() = change { library.clearSource() }

    fun reload() {
        val current = source ?: return
        if (current.startsWith("content://")) folder(current.toUri()) else connect(current)
    }

    private fun applySnapshot(result: LibrarySnapshot) {
        val old = songs.associate { it.id to it.uri }
        val new = result.tracks.associate { it.id to it.uri }
        if (source != library.source || queue.any { old[it] != new[it] }) connection.clear()
        catalog = result
        source = library.source
        label = library.sourceLabel
    }

    private fun change(directory: Boolean = false, load: () -> LibrarySnapshot) {
        if (busy) return
        busy = true
        repoUpdated = false
        sourceError = null
        viewModelScope.launch {
            try {
                val result = withContext(Dispatchers.IO) { load() }
                applySnapshot(result)
                if (directory) repoUpdated = true else showSource = false
            } catch (e: Exception) {
                sourceError = when (e) {
                    is SecurityException -> "无法访问这个目录，请重新选择"
                    is IllegalArgumentException, is IllegalStateException, is java.io.IOException ->
                        e.message?.takeIf { it.any { c -> c.code in 0x4e00..0x9fff } } ?: "无法读取曲库，请检查音源"
                    else -> "读取失败，请检查音源后重试"
                }
            } finally {
                busy = false
            }
        }
    }

    override fun onCleared() {
        controller?.removeListener(listener)
        prefs.unregisterOnSharedPreferenceChangeListener(historyListener)
        connection.release()
    }
}
