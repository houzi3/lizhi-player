package dev.bside.lizhi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LibraryTest {
    private val base = Catalog.endpoint("https://library.example.org/music/index.json")
    private val index = Catalog.readIndex(JSONObject("""{"1701":["热河","方式"],"看见":["热河"]}"""))

    @Test fun snapshotContainsOnlyMetadataWithUniqueIds() {
        val snapshot = JSONObject(File("src/main/assets/catalog.json").readText())
        val tracks = Catalog.readIndex(snapshot)
        assertEquals(304, tracks.size)
        assertEquals(24, tracks.distinctBy { it.album }.size)
        assertEquals(tracks.size, tracks.distinctBy { it.id }.size)
        assertTrue(tracks.all { it.uri == null && it.title.isNotBlank() && it.album.isNotBlank() })
    }

    @Test fun bundledDefaultAudioMakesAllTracksPlayableWithoutNetwork() {
        val catalog = JSONObject(File("src/main/assets/catalog.json").readText())
        val tree = JSONObject(File("src/main/assets/default_audio.json").readText())
        val parsed = RepositoryIndex(RepositoryIndex.DEFAULT_SLUG).read(tree)
        assertEquals(304, parsed.audio.length())
        val snapshot = LibrarySnapshot.create(
            RepositoryIndex(RepositoryIndex.DEFAULT_SLUG), catalog, JSONArray(), parsed.audio
        )
        assertEquals(304, snapshot.indexed)
        assertEquals(304, snapshot.matched)
        assertEquals(304, snapshot.tracks.size)
        assertTrue(snapshot.tracks.all {
            it.uri?.startsWith("https://raw.githubusercontent.com/nj-lizhi/song/HEAD/audio/") == true
        })
    }

    @Test fun fileTreeExcludesSubdirectoriesAndMediaLocations() {
        val tree = JSONObject("""{"tree":[
            {"type":"blob","path":"audio/1701/热河.FLAC","url":"https://example.org/ignore"},
            {"type":"blob","path":"audio/1701/热河.mp3"},
            {"type":"tree","path":"audio/1701/目录.wav"},
            {"type":"blob","path":"audio/1701/cover.png"},
            {"type":"blob","path":"audio/1701/demo/热河.wav"}
        ]}""")
        val track = Catalog.readIndex(RepositoryIndex(RepositoryIndex.DEFAULT_SLUG).read(tree).index).single()
        assertEquals("热河", track.title)
        assertEquals(2014, track.year)
        assertNull(track.uri)
        assertThrows(IllegalArgumentException::class.java) {
            RepositoryIndex(RepositoryIndex.DEFAULT_SLUG).read(tree.put("truncated", true))
        }
    }

    @Test fun apiResolvesRelativeFilesAndKeepsUnmatchedTracks() {
        val response = JSONObject("""{"tracks":[
            {"title":"热河","album":"看见","url":"live/01 rehe.flac"},
            {"title":"录音","album":"我的专辑","url":"/recording.wav","year":2023}
        ]}""")
        val all = Catalog.merge(index, Catalog.fromApi(response, base))
        assertEquals(4, all.size)
        assertNull(all.first { it.album == "1701" }.uri)
        val live = all.single { it.album == "看见" }
        assertEquals(index.single { it.album == "看见" }.id, live.id)
        assertEquals("https://library.example.org/music/live/01%20rehe.flac", live.uri)
        assertEquals("https://library.example.org/recording.wav", all.last().uri)
        assertEquals(2023, all.last().year)
    }

    @Test fun matchingNeverPicksAnArbitraryVersion() {
        val response = JSONObject("""{"tracks":[
            {"title":"热河","url":"one.mp3"},
            {"title":"方式","url":"two.mp3"},
            {"title":"方式","url":"another.mp3"}
        ]}""")
        val all = Catalog.merge(index, Catalog.fromApi(response, base))
        assertTrue(all.filter { it.title == "热河" && it.album != "未分类" }.all { it.uri == null })
        assertEquals(3, all.count { it.uri != null })
        assertEquals(all.size, all.distinctBy { it.id }.size)
    }

    @Test fun indexCannotGrantAccessToDeviceFiles() {
        for (url in listOf("file:///secret", "content://contacts", "http://library.example.org", "")) {
            val response = JSONObject("""{"tracks":[{"title":"曲目","url":"$url"}]}""")
            assertThrows(IllegalArgumentException::class.java) { Catalog.fromApi(response, base) }
        }
        assertEquals("127.0.0.1", Catalog.endpoint("http://127.0.0.1:8123/index").host)
    }

    @Test fun stripsTrackNumbersButPreservesSongYearsAndVersionLabels() {
        assertEquals("1990年的春天", Catalog.fileTitle("03 - 李志 - 1990年的春天.wav"))
        assertEquals("热河 (Live)", Catalog.fileTitle("01. 热河 (Live).flac"))
    }
}
