package dev.bside.lizhi

import android.content.Context
import android.content.SharedPreferences
import android.media.MediaRouter
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import java.io.File
import java.io.IOException
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal const val BLUETOOTH_LYRICS = "bluetooth_lyrics"

private fun bluetoothRoute(context: Context): () -> Boolean {
    val router = context.getSystemService(MediaRouter::class.java)
    return {
        router?.getSelectedRoute(MediaRouter.ROUTE_TYPE_LIVE_AUDIO)?.deviceType ==
            MediaRouter.RouteInfo.DEVICE_TYPE_BLUETOOTH
    }
}

// AVRCP has no lyric attribute. Opt-in receivers can show a short line after the
// artist. Only the session view changes, never the queue or the source MediaItem.
@OptIn(UnstableApi::class)
internal class BluetoothLyricsPlayer(
    context: Context,
    source: Player,
    private val bluetooth: () -> Boolean = bluetoothRoute(context),
    private val projected: () -> Boolean
) : ForwardingSimpleBasePlayer(source) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE)
    private val store = LyricsStore(File(context.filesDir, "lyrics"))
    private var job: Job? = null
    private var verse: String? = null
    private var trackId: String? = null

    private val preference = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == BLUETOOTH_LYRICS) sync()
    }
    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED,
                    Player.EVENT_POSITION_DISCONTINUITY)) sync()
        }
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(preference)
        source.addListener(listener)
        scope.launch {
            LyricsStore.imports.collect { if (it == trackId) sync() }
        }
    }

    private fun sync() {
        job?.cancel()
        setVerse(null)
        val item = player.currentMediaItem ?: return
        if (!prefs.getBoolean(BLUETOOTH_LYRICS, false) || !player.isPlaying) return
        val meta = item.mediaMetadata
        val track = Track(item.mediaId, meta.title?.toString() ?: return, meta.albumTitle?.toString().orEmpty(), null)
        trackId = track.id
        job = scope.launch {
            var lines: List<LyricLine>? = null
            while (isActive) {
                if (!bluetooth() || projected()) {
                    setVerse(null)
                    delay(1500)
                    continue
                }
                if (lines == null) {
                    lines = try {
                        withContext(Dispatchers.IO) { store.load(track) }
                    } catch (_: IOException) {
                        return@launch
                    }
                    if (lines.isEmpty()) return@launch
                    continue // The route may have changed during a lookup.
                }
                val position = player.currentPosition
                val index = Lrc.current(lines, position)
                setVerse(lines.getOrNull(index)?.text?.lineSequence()?.firstOrNull()?.take(80))
                val next = lines.getOrNull(index + 1)?.timeMs
                delay(if (next == null) 1500L else (next - position).coerceIn(180L, 1500L))
            }
        }
    }

    private fun setVerse(value: String?) {
        if (verse == value) return
        verse = value
        invalidateState()
    }

    override fun getState(): State {
        val state = super.getState()
        val line = verse ?: return state
        if (player.currentMediaItem?.mediaId != trackId || state.timeline.isEmpty) return state
        val original = player.mediaMetadata
        val display = original.buildUpon().setArtist("${original.artist ?: "李志"} · $line")
            .setSubtitle(line).build()
        return state.buildUpon().setPlaylist(state.timeline, state.currentTracks, display).build()
    }

    override fun handleRelease(): ListenableFuture<*> {
        prefs.unregisterOnSharedPreferenceChangeListener(preference)
        player.removeListener(listener)
        scope.cancel()
        return super.handleRelease()
    }
}
