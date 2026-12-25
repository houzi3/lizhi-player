package dev.bside.lizhi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {
    private val repo = RepositoryIndex.parse("demo/songs")
    private val catalog = JSONObject("""{"专辑甲":["录音","独唱"],"专辑乙":["录音"]}""")
    private val repositoryTree = repo.read(JSONObject("""{"tree":[
        {"type":"blob","path":"专辑甲/录音.mp3"},
        {"type":"blob","path":"专辑甲/独唱.flac"},
        {"type":"blob","path":"专辑乙/录音.wav"}
    ]}"""))

    @Test fun looseFilesRequireAnUnambiguousTitle() {
        val files = JSONArray("""[
            {"title":"录音","album":"我的文件夹","rootFile":true,"url":"content://local/1"},
            {"title":"独唱","album":"我的文件夹","rootFile":true,"url":"content://local/2"}
        ]""")
        val result = LibrarySnapshot.create(repo, catalog, files)
        assertEquals(3, result.indexed)
        assertEquals(1, result.matched)
        assertEquals(4, result.tracks.size)
        assertEquals("content://local/2", result.tracks.single { it.title == "独唱" }.uri)
        assertEquals("content://local/1", result.tracks.single { it.album == "我的文件夹" }.uri)
        result.tracks.filter { it.title == "录音" && it.album.startsWith("专辑") }.forEach { assertNull(it.uri) }
    }

    @Test fun changingRepositoryRematchesAuthorizedFilesOnly() {
        val files = JSONArray("""[{"title":"录音","album":"专辑乙","url":"content://local/1"}]""")
        val tracks = LibrarySnapshot.create(repo, catalog, files)
        assertEquals(1, tracks.matched)
        assertEquals("content://local/1", tracks.tracks.single { it.album == "专辑乙" }.uri)
        val changed = LibrarySnapshot.create(RepositoryIndex.parse("demo/other"),
            JSONObject("""{"专辑丙":["录音"]}"""), files)
        assertEquals(1, changed.indexed)
        assertEquals(0, changed.matched)
        assertNull(changed.tracks.single { it.album == "专辑丙" }.uri)
        assertEquals("content://local/1", changed.tracks.single { it.album == "专辑乙" }.uri)
    }

    @Test fun repositoryAudioMakesCatalogPlayableWithoutDownloadingItFirst() {
        val result = LibrarySnapshot.create(repo, repositoryTree.index, JSONArray(), repositoryTree.audio)
        assertEquals(3, result.indexed)
        assertEquals(3, result.matched)
        assertEquals(0, result.sourcePlayable)
        assertEquals(3, result.tracks.size)
        assertTrue(result.tracks.all {
            it.uri?.startsWith("https://raw.githubusercontent.com/demo/songs/HEAD/") == true
        })
        val reach = result.tracks.single { it.album == "专辑甲" && it.title == "录音" }
        assertEquals(
            "https://raw.githubusercontent.com/demo/songs/HEAD/%E4%B8%93%E8%BE%91%E7%94%B2/%E5%BD%95%E9%9F%B3.mp3",
            reach.uri,
        )
    }

    @Test fun selectedLocalSourceReplacesRepositoryAudioForTheSameVersion() {
        val files = JSONArray("""[{"title":"录音","album":"专辑甲","url":"content://local/1"}]""")
        val result = LibrarySnapshot.create(repo, repositoryTree.index, files, repositoryTree.audio)
        assertEquals(3, result.matched)
        assertEquals(1, result.sourcePlayable)
        assertEquals(3, result.tracks.size)
        assertEquals("content://local/1",
            result.tracks.single { it.album == "专辑甲" && it.title == "录音" }.uri)
        assertTrue(result.tracks.single { it.album == "专辑甲" && it.title == "独唱" }.uri
            ?.startsWith("https://raw.githubusercontent.com/demo/songs/HEAD/") == true)
        assertTrue(result.tracks.single { it.album == "专辑乙" && it.title == "录音" }.uri
            ?.startsWith("https://raw.githubusercontent.com/demo/songs/HEAD/") == true)
    }
}
