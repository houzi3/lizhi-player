package dev.bside.lizhi

import android.content.ComponentName
import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.FileNotFoundException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.FutureTask
import java.util.concurrent.TimeUnit.SECONDS
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.*
import org.junit.Test

@OptIn(UnstableApi::class)
class CarPlaybackTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext

    private fun <T> main(block: () -> T): T {
        val task = FutureTask(block)
        instrumentation.runOnMainSync(task)
        return task.get()
    }

    @Test fun mediaBrowserSeesAlbumsAndReadableArtworkWithoutPlaybackUrls() {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val browser = main { MediaBrowser.Builder(context, token).buildAsync() }.get(10, SECONDS)
        try {
            val root = main { browser.getLibraryRoot(null) }.get(5, SECONDS).value!!
            fun children(id: String) = main { browser.getChildren(id, 0, 100, null) }
                .get(5, SECONDS).value!!
            assertEquals(listOf("albums", "liked"), children(root.mediaId).map { it.mediaId })
            val album = children("albums").first { it.mediaMetadata.title.toString() == "1701" }
            val song = children(album.mediaId).first { it.mediaMetadata.title.toString() == "热河" }
            assertNull(song.localConfiguration)
            assertEquals(true, song.mediaMetadata.isPlayable)
            assertEquals(album.mediaMetadata.artworkUri, song.mediaMetadata.artworkUri)
            for (uri in listOf(song.mediaMetadata.artworkUri!!, Covers.uri("封面测试"))) {
                val bitmap = context.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
                assertTrue(bitmap.width > 0 && bitmap.height > 0)
            }
            assertThrows(FileNotFoundException::class.java) {
                context.contentResolver.openInputStream(Uri.parse("content://${Covers.AUTHORITY}/other/1701"))
            }
        } finally {
            main { browser.release() }
        }
    }

    @Test fun bluetoothModePreservesTitleAndRestoresArtistForProjectionAndDisconnect() {
        val prefs = context.getSharedPreferences("user", Context.MODE_PRIVATE)
        val previous = prefs.getBoolean(BLUETOOTH_LYRICS, false)
        val wav = File.createTempFile("silence", ".wav", context.cacheDir)
        val samples = 20 * 8000 * 2
        wav.writeBytes(ByteBuffer.allocate(44 + samples).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + samples).put("WAVEfmt ".toByteArray())
            .putInt(16).putShort(1).putShort(1).putInt(8000).putInt(16000).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(samples).array())
        val track = Track("test:bt", "静音测试", "1701", null, Uri.fromFile(wav).toString())
        LyricsStore(File(context.filesDir, "lyrics")).importLrc(track, "[00:00]第一行\n[00:10]第二行")
        val bluetooth = AtomicBoolean(true)
        val projected = AtomicBoolean(false)
        prefs.edit().putBoolean(BLUETOOTH_LYRICS, true).apply()
        val session = main {
            val source = ExoPlayer.Builder(context).build()
            val player = BluetoothLyricsPlayer(context, source, bluetooth::get, projected::get)
            val session = MediaSession.Builder(context, player).setId("lyrics-test").build()
            player.setMediaItem(track.mediaItem())
            player.prepare()
            player.play()
            session
        }
        try {
            val client = MediaController(context, session.platformToken)
            fun awaitArtist(artist: String) {
                val timeout = SystemClock.elapsedRealtime() + 5000L
                while (SystemClock.elapsedRealtime() < timeout) {
                    val metadata = client.metadata
                    if (metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST) == artist) {
                        assertEquals(track.title, metadata.getString(MediaMetadata.METADATA_KEY_TITLE))
                        assertEquals(track.album, metadata.getString(MediaMetadata.METADATA_KEY_ALBUM))
                        return
                    }
                    SystemClock.sleep(75)
                }
                fail("Expected $artist but got ${client.metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)}")
            }
            awaitArtist("李志 · 第一行")
            main { session.player.seekTo(10500L) }
            awaitArtist("李志 · 第二行")
            projected.set(true)
            awaitArtist("李志")
            projected.set(false)
            awaitArtist("李志 · 第二行")
            bluetooth.set(false)
            awaitArtist("李志")
        } finally {
            main { session.player.release(); session.release() }
            prefs.edit().putBoolean(BLUETOOTH_LYRICS, previous).apply()
            wav.delete()
        }
    }
}
