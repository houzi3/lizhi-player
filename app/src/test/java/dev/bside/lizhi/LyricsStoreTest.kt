package dev.bside.lizhi

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LyricsStoreTest {
    @get:Rule val files = TemporaryFolder()

    private val track = Track("A/样本", "样本", "测试甲", null, "content://private/recording")
    private val other = track.copy(id = "B/样本", album = "测试乙")
    private val hit = """[{"artistName":"李志","trackName":"样本","albumName":"测试甲",
        "syncedLyrics":"[00:01.50]测试文本"}]"""
    private val imported = "[00:02.00]导入样本"
    private var clock = 1_800_000_000_000L
    private var requests = 0

    private fun store(response: () -> String, status: Int = 200) =
        LyricsStore(files.root, { clock }) { url ->
            requests++
            FakeConnection(url, status, response)
        }

    private class FakeConnection(url: URL, val status: Int, val response: () -> String) :
        HttpURLConnection(url) {
        override fun connect() = Unit
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun getResponseCode() = status
        override fun getInputStream() = response().byteInputStream()
    }

    @Test fun requestCarriesOnlyTitleAndArtistAndReusesSavedResultOffline() {
        val online = LyricsStore(files.root) { url ->
            assertEquals("https://lrclib.net/api/search?track_name=%E6%A0%B7%E6%9C%AC&artist_name=%E6%9D%8E%E5%BF%97", url.toString())
            FakeConnection(url, 200) { hit }
        }
        assertEquals(LyricLine(1_500, "测试文本"), online.load(track).single())
        val offline = store({ error("unexpected request") })
        assertEquals(1_500L, offline.load(track.copy(uri = "file:///elsewhere")).single().timeMs)
        assertFalse(files.root.listFiles()!!.single().readText().contains("content://"))
    }

    @Test fun successfulMissExpiresInSevenDaysAndRefreshBypassesIt() {
        val miss = store({ "[]" })
        assertTrue(miss.load(track).isEmpty())
        clock += 7L * 86_400_000 - 1
        assertTrue(miss.load(track).isEmpty())
        assertEquals(1, requests)
        clock++
        assertTrue(miss.load(track).isEmpty())
        assertEquals(2, requests)
        assertEquals(1, store({ hit }).load(track, refresh = true).size)
        assertEquals(3, requests)
    }

    @Test fun serverAndTransportErrorsAreNotNegativeHits() {
        assertThrows(IOException::class.java) { store({ "[]" }, 429).load(track) }
        assertThrows(IOException::class.java) { store({ throw IOException("offline") }).load(track) }
        assertThrows(IOException::class.java) { store({ "<html>" }).load(track) }
        assertEquals(1, store({ hit }).load(track).size)
        assertEquals(4, requests)
    }

    @Test fun manualImportsStaySeparateAndSurviveRefreshOrInvalidReplacement() {
        val db = store({ error("unexpected request") })
        db.importLrc(track, imported)
        db.importLrc(other, "[00:07]另一版本")
        assertThrows(IllegalArgumentException::class.java) { db.importLrc(track, "无时间戳") }
        assertEquals("导入样本", db.load(track, refresh = true).single().text)
        assertEquals(7_000L, db.load(other).single().timeMs)
        db.importLrc(track, "[00:03]修订版")
        assertEquals("修订版", db.load(track).single().text)
        assertEquals(2, files.root.listFiles()!!.size)
    }

    @Test fun importedFileWinsOverLateResponse() {
        val db = store({
            LyricsStore(files.root).importLrc(track, imported)
            hit
        })
        assertEquals("导入样本", db.load(track).single().text)
        assertEquals(2_000L, db.load(track).single().timeMs)
        assertEquals(1, requests)
    }

    @Test fun importStopsAtSizeLimitAndKeepsTheExistingFile() {
        val db = store({ error("unexpected request") })
        val original = db.importLrc(track, ("\uFEFF" + imported).reader())
        assertThrows(IOException::class.java) {
            db.importLrc(track, ("[00:00]" + "a".repeat(1_048_576)).reader())
        }
        assertEquals(original, db.load(track))
    }

    @Test fun medleyDoesNotTriggerNetworkButAcceptsALocalFile() {
        val medley = track.copy(title = "甲 & 乙")
        val db = store({ error("unexpected request") })
        assertTrue(db.load(medley).isEmpty())
        db.importLrc(medley, imported)
        assertEquals("导入样本", db.load(medley).single().text)
    }
}
