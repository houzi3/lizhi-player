package dev.bside.lizhi

import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class PlayerConnection(context: Context) {
    private val app = context.applicationContext
    private val connected = MutableStateFlow<MediaController?>(null)
    val controller: StateFlow<MediaController?> = connected.asStateFlow()
    private var future: ListenableFuture<MediaController>? = null
    private var pendingPlay: ((MediaController) -> Unit)? = null

    init {
        connect()
    }

    private fun connect() {
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val request = MediaController.Builder(app, token)
            .setListener(object : MediaController.Listener {
                override fun onDisconnected(controller: MediaController) {
                    if (connected.value === controller) {
                        connected.value = null
                        future = null
                    }
                }
            })
            .buildAsync()
        future = request
        request.addListener({
            if (future !== request) return@addListener
            val action = pendingPlay
            pendingPlay = null
            val player = runCatching { request.get() }.getOrNull()
            if (player == null || !player.isConnected) {
                future = null
                if (action != null) Toast.makeText(app, "播放器连接失败，请重试", Toast.LENGTH_SHORT).show()
                return@addListener
            }
            connected.value = player
            action?.invoke(player)
        }, ContextCompat.getMainExecutor(app))
    }

    fun play(tracks: List<Track>, start: Track, random: Boolean) {
        val index = tracks.indexOfFirst { it.id == start.id }
        if (index < 0 || tracks.any { it.uri.isNullOrBlank() }) return
        val action: (MediaController) -> Unit = { player ->
            if (random) {
                player.shuffleModeEnabled = true
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            player.setMediaItems(tracks.map { it.mediaItem() }, index, 0L)
            player.prepare()
            player.play()
        }
        val player = connected.value
        if (player == null) {
            // A tap during a cold start should play once the asynchronous bind completes.
            pendingPlay = action
            if (future == null) connect()
        } else {
            action(player)
        }
    }

    fun clear() {
        pendingPlay = null
        connected.value?.apply {
            pause()
            clearMediaItems()
        }
    }

    fun release() {
        pendingPlay = null
        connected.value = null
        val request = future ?: return
        future = null
        MediaController.releaseFuture(request)
    }
}

internal fun Track.mediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id)
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist("李志")
            .setAlbumArtist("李志")
            .setAlbumTitle(album)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsBrowsable(false)
            .setIsPlayable(!uri.isNullOrBlank())
            .setArtworkUri(Covers.uri(album))
            .build()
    )
    .build()
