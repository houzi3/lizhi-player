package dev.bside.lizhi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RepositoryIndexTest {
    private val repo = RepositoryIndex.parse("demo-user/My_Collection")

    @Test fun canonicalizesRepositoryHomePages() {
        listOf(
            " demo-user/My_Collection ",
            "github.com/Demo-User/My_Collection/",
            "HTTPS://GITHUB.COM/demo-user/My_Collection.git/?ref=abc#readme",
        ).forEach {
            assertEquals("https://github.com/demo-user/my_collection", RepositoryIndex.parse(it).url)
        }
        assertEquals(RepositoryIndex.DEFAULT_SLUG,
            RepositoryIndex.parse("https://github.com/djyde/mygo-lizhi#readme").slug)
    }

    @Test fun rejectsOtherHostsUserInfoAndSubpaths() {
        listOf(
            "", "github.com/demo", "demo/", "demo/.", "demo/..", "demo/.git",
            "demo/%2e%2e", "https://github.com.evil.example/user/name",
            "https://github.com@evil.example/user/name", "http://github.com/demo/project",
            "https://github.com/demo/project/tree/main", "demo/name/blob/foo"
        ).forEach {
            assertThrows(IllegalArgumentException::class.java) { RepositoryIndex.parse(it) }
        }
    }

    @Test fun nestedAndRootFilesOnlyImportSongNames() {
        val tree = JSONObject("""{"tree":[
            {"type":"blob","path":"01. 录音.m4a","url":"ignored"},
            {"type":"blob","path":"artist/现场/02 - 录音.Opus","mode":"100644"},
            {"type":"blob","path":"artist/现场/录音.FLAC"},
            {"type":"blob","path":"artist/录音室/录音.aac"},
            {"type":"blob","path":"artist/现场/.dot.wav"},
            {"type":"blob","path":".cache/隐藏.mp3"},
            {"type":"blob","path":"foo/../错误.wav"},
            {"type":"blob","path":"link.wav","mode":"120000"},
            {"type":"tree","path":"目录.mp3"},
            {"type":"blob","path":"plugin.js"}
        ]}""")
        val parsed = repo.read(tree)
        val items = Catalog.readIndex(parsed.index)
        assertEquals(3, items.size)
        assertEquals(setOf("未分类", "现场", "录音室"), items.map { it.album }.toSet())
        assertTrue(items.all { it.title == "录音" && it.uri == null })
        assertEquals(4, parsed.audio.length())
    }

    @Test fun rejectsIncompleteOrEmptyTrees() {
        val truncated = JSONObject("""{"tree":[{"type":"blob","path":"song.wav"}],"truncated":true}""")
        listOf(JSONObject(), JSONObject("""{"tree":[]}"""), truncated).forEach {
            assertThrows(IllegalArgumentException::class.java) { repo.read(it) }
        }
    }

    @Test fun buildsPercentEncodedRawAudioUrlWithoutReadingRepositoryCode() {
        val tree = JSONObject("""{"tree":[
            {"type":"blob","path":"现场/01. 热河 #1+Live?.FLAC"},
            {"type":"blob","path":"index.js"}
        ]}""")
        val parsed = RepositoryIndex.parse("demo/audio").read(tree)
        val row = parsed.audio.getJSONObject(0)
        assertEquals("热河 #1+Live?", row.getString("title"))
        assertEquals("现场", row.getString("album"))
        assertEquals(
            "https://raw.githubusercontent.com/demo/audio/HEAD/%E7%8E%B0%E5%9C%BA/" +
                "01.%20%E7%83%AD%E6%B2%B3%20%231%2BLive%3F.FLAC",
            row.getString("url"),
        )
    }

    @Test fun originalSnapshotKeepsEveryFavoriteAndHistoryKey() {
        val snapshot = JSONObject(File("src/main/assets/catalog.json").readText())
        val original = Catalog.readIndex(snapshot)
        val blobs = JSONArray()
        original.forEach {
            blobs.put(JSONObject().put("type", "blob").put("path", "audio/${it.album}/${it.title}.mp3"))
        }
        blobs.put(JSONObject().put("type", "blob").put("path", "audio/1701/demo/重复.wav"))
        val parsed = RepositoryIndex.parse("djyde/mygo-lizhi").read(JSONObject().put("tree", blobs))
        assertEquals(original.toSet(), Catalog.readIndex(parsed.index).toSet())
        assertEquals(original.size, parsed.audio.length())
        assertTrue(parsed.audio.let { rows ->
            (0 until rows.length()).all {
                rows.getJSONObject(it).getString("url")
                    .startsWith("https://raw.githubusercontent.com/nj-lizhi/song/HEAD/audio/")
            }
        })
    }
}
