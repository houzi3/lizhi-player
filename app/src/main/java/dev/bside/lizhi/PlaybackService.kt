package dev.bside.lizhi

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.core.graphics.drawable.toBitmap
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.Executors
import org.json.JSONArray

class PlaybackService : MediaLibraryService() {
    private lateinit var session: MediaLibrarySession
    private val libraryExecutor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())
    private val artworkExecutor = MoreExecutors.listeningDecorator(Executors.newSingleThreadExecutor())

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.DEFAULT, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val prefs = getSharedPreferences("user", MODE_PRIVATE)
        player.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                if (!player.isPlaying || !events.containsAny(Player.EVENT_IS_PLAYING_CHANGED,
                        Player.EVENT_MEDIA_ITEM_TRANSITION)) return
                val id = player.currentMediaItem?.mediaId ?: return
                val previous = prefs.readRecent()
                if (previous.firstOrNull() == id) return
                val updated = (listOf(id) + (previous - id)).take(50)
                prefs.edit { putString("recent", JSONArray(updated).toString()) }
            }

            override fun onPlayerError(error: PlaybackException) {
                player.pause()
                val message = when (error.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "连接失败，请检查网络后重试"
                    PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
                    PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "无法读取文件，请重新选择音乐目录"
                    else -> "无法播放这首歌，请检查音源或换一首"
                }
                Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            }
        })

        val launch = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openApp = PendingIntent.getActivity(this, 0, launch, PendingIntent.FLAG_IMMUTABLE)
        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_backstage)
            }
        )
        val sessionPlayer = BluetoothLyricsPlayer(this, player) {
            ::session.isInitialized && session.connectedControllers.any {
                session.isAutoCompanionController(it) || session.isAutomotiveController(it)
            }
        }
        session = MediaLibrarySession.Builder(this, sessionPlayer, CarLibrary(applicationContext, libraryExecutor))
            .setSessionActivity(openApp)
            .setBitmapLoader(artworkLoader())
            .build()
    }

    // Only decode the app artwork when a track has no cover of its own.
    @OptIn(UnstableApi::class)
    private fun artworkLoader(): BitmapLoader {
        val fallback by lazy {
            requireNotNull(getDrawable(R.drawable.artist_cover)).toBitmap(384, 384)
        }
        return CacheBitmapLoader(object : BitmapLoader by DataSourceBitmapLoader(this) {
            override fun loadBitmap(uri: Uri) = artworkExecutor.submit<Bitmap> {
                Covers.load(applicationContext, uri.lastPathSegment.orEmpty()) ?: fallback
            }
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = session

    override fun onDestroy() {
        session.player.release()
        session.release()
        libraryExecutor.shutdown()
        artworkExecutor.shutdown()
        super.onDestroy()
    }
}
