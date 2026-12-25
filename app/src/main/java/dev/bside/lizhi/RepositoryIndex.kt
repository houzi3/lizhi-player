package dev.bside.lizhi

import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

internal data class RepositoryTree(val index: JSONObject, val audio: JSONArray)

/** Catalog identity plus audio locations inside a public GitHub repository. */
internal data class RepositoryIndex(val slug: String) {
    val url: String get() = "https://github.com/$slug"

    fun read(tree: JSONObject): RepositoryTree {
        val entries = tree.optJSONArray("tree")
        require(entries != null && !tree.optBoolean("truncated")) { "GitHub 返回的曲目目录不完整" }
        val albums = linkedMapOf<String, MutableSet<String>>()
        val audio = JSONArray()
        for (i in 0 until entries.length()) {
            val entry = entries.optJSONObject(i) ?: continue
            if (entry.optString("type") != "blob" || entry.optString("mode") == "120000") continue
            val parts = (entry.opt("path") as? String)?.split('/') ?: continue
            if (parts.any { it.isBlank() || it.startsWith('.') }) continue
            val file = parts.last()
            val ext = file.substringAfterLast('.', "").lowercase()
            if (ext !in formats) continue
            // The built-in snapshot uses the original unmodified stems as favorite/history IDs.
            val title = if (slug == DEFAULT_SLUG) {
                if (parts.size != 3 || parts.first() != "audio" || ext !in originalFormats) continue
                file.substringBeforeLast('.')
            } else Catalog.fileTitle(file)
            if (title.isBlank()) continue
            val album = parts.getOrNull(parts.size - 2) ?: "未分类"
            albums.getOrPut(album) { linkedSetOf() }.add(title)
            audio.put(JSONObject().put("title", title).put("album", album).put("url", audioUrl(parts)))
        }
        require(albums.isNotEmpty()) { "这个仓库里没有可识别的曲目" }
        val index = JSONObject().apply {
            albums.forEach { (album, titles) -> put(album, JSONArray(titles)) }
        }
        return RepositoryTree(index, audio)
    }

    private fun audioUrl(parts: List<String>): String {
        // GitHub's raw endpoint supports byte ranges, so Media3 can stream and seek without
        // downloading the repository or checking out files into the app.
        val path = parts.joinToString("/") { URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
        return "https://raw.githubusercontent.com/$slug/HEAD/$path"
    }

    companion object {
        const val DEFAULT_SLUG = "nj-lizhi/song"
        private val originalFormats = setOf("mp3", "flac", "wav")
        private val formats = originalFormats + setOf("m4a", "aac", "ogg", "oga", "opus")
        private val repository = Regex(
            """(?:(?:https://)?github\.com/)?([a-z0-9](?:[a-z0-9-]{0,37}[a-z0-9])?)/([a-z0-9._-]+)/?"""
        )

        fun parse(input: String): RepositoryIndex {
            val address = input.trim().substringBefore('?').substringBefore('#').lowercase()
            val error = "请输入 GitHub 仓库主页地址或 用户名/仓库名"
            val match = repository.matchEntire(address) ?: throw IllegalArgumentException(error)
            val owner = match.groupValues[1]
            val name = match.groupValues[2].removeSuffix(".git")
            require(name.length in 1..100 && name != "." && name != "..") { error }
            // The known plugin is a catalog alias. Never execute JavaScript from a repository.
            val slug = "$owner/$name"
            return RepositoryIndex(if (slug == "djyde/mygo-lizhi") DEFAULT_SLUG else slug)
        }
    }
}
