package dev.bside.lizhi

import android.content.Context
import android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import androidx.core.content.edit
import androidx.core.net.toUri
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.ArrayDeque
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Track(
    val id: String,
    val title: String,
    val album: String,
    val year: Int?,
    val uri: String? = null,
)

/** All I/O is blocking. The public index contains titles only. URIs come from a user-selected source. */
internal class Library(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val resolver get() = app.contentResolver
    val source: String? get() = prefs.getString("source", null)
    val sourceLabel: String? get() = prefs.getString("label", null)

    private val bundled by lazy {
        app.assets.open("catalog.json").bufferedReader().use { it.readText() }
    }

    private val bundledAudio by lazy {
        val tree = JSONObject(app.assets.open("default_audio.json").bufferedReader().use { it.readText() })
        RepositoryIndex(RepositoryIndex.DEFAULT_SLUG).read(tree).audio
    }

    private val selected get() = RepositoryIndex(prefs.getString("repo", null) ?: RepositoryIndex.DEFAULT_SLUG)
    private var revision = 0L

    fun cached(): LibrarySnapshot {
        val data = prefs.all
        val repo = RepositoryIndex(data["repo"] as? String ?: RepositoryIndex.DEFAULT_SLUG)
        val catalog = data["catalog"] as? String ?: bundled
        val personal = data["personal"] as? String ?: "[]"
        val storedAudio = JSONArray(data["repoAudio"] as? String ?: "[]")
        val repositoryAudio = if (repo.slug == RepositoryIndex.DEFAULT_SLUG && storedAudio.length() == 0) {
            bundledAudio
        } else storedAudio
        return LibrarySnapshot.create(repo, JSONObject(catalog), JSONArray(personal), repositoryAudio)
    }

    fun refresh(): LibrarySnapshot {
        val age = System.currentTimeMillis() - prefs.getLong("updated", 0)
        // Older versions stored the catalog without its audio locations. Refresh once so an
        // upgraded install can stream the same repository without asking the user to re-import it.
        val missingAudioIndex = prefs.contains("catalog") && !prefs.contains("repoAudio")
        if (age !in 0L until 86_400_000L || missingAudioIndex) {
            val (repo, version) = synchronized(this) { selected to revision }
            val index = fetchRepository(repo)
            // An explicit repository change wins over a slower startup refresh.
            synchronized(this) {
                if (version == revision) storeRepository(repo, index)
            }
        }
        return cached()
    }

    fun importRepository(input: String): LibrarySnapshot {
        val repo = RepositoryIndex.parse(input)
        val index = fetchRepository(repo)
        storeRepository(repo, index)
        return cached()
    }

    fun resetRepository(): LibrarySnapshot {
        storeRepository(RepositoryIndex(RepositoryIndex.DEFAULT_SLUG), null)
        return cached()
    }

    private fun fetchRepository(repo: RepositoryIndex): RepositoryTree {
        val metadata = URL("https://api.github.com/repos/${repo.slug}/git/trees/HEAD?recursive=1")
        return repo.read(fetch(metadata, github = true).first)
    }

    @Synchronized
    private fun storeRepository(repo: RepositoryIndex, tree: RepositoryTree?) {
        revision++
        prefs.edit {
            putString("repo", repo.slug)
            putString("catalog", tree?.index?.toString())
            putString("repoAudio", tree?.audio?.toString() ?: "[]")
            putLong("updated", if (tree == null) 0L else System.currentTimeMillis())
        }
    }

    fun importApi(url: String): LibrarySnapshot {
        val endpoint = Catalog.endpoint(url)
        val (response, base) = fetch(endpoint)
        val tracks = Catalog.fromApi(response, base)
        return saveSource(endpoint.toString(), endpoint.host, tracks)
    }

    fun importFolder(uri: Uri): LibrarySnapshot {
        require(DocumentsContract.isTreeUri(uri)) { "请选择音乐文件夹" }
        val rootId = DocumentsContract.getTreeDocumentId(uri)
        val root = DocumentsContract.buildDocumentUriUsingTree(uri, rootId)
        val name = resolver.query(root, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
            ?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "本地音乐"
        val tracks = scanFolder(uri, rootId, name)
        require(tracks.length() > 0) { "所选目录中没有找到音乐文件" }
        resolver.takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)
        return saveSource(uri.toString(), name, tracks)
    }

    private fun scanFolder(tree: Uri, rootId: String, rootName: String): JSONArray {
        val pending = ArrayDeque<Pair<String, String>>()
        pending.add(rootId to rootName)
        val scanned = mutableSetOf<String>()
        val tracks = JSONArray()
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        while (pending.isNotEmpty()) {
            val (parent, album) = pending.removeFirst()
            if (!scanned.add(parent)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val cursor = resolver.query(children, columns, null, null, null)
                ?: throw IOException("无法读取文件夹，请重新选择")
            cursor.use {
                while (it.moveToNext()) {
                    val id = it.getString(0) ?: continue
                    val name = it.getString(1) ?: continue
                    if (it.getString(2) == Document.MIME_TYPE_DIR) {
                        pending.add(id to name)
                    } else if (name.substringAfterLast('.', "").lowercase() in formats) {
                        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                        tracks.put(JSONObject().put("album", album).put("title", Catalog.fileTitle(name))
                            .put("rootFile", parent == rootId).put("url", uri.toString()))
                    }
                }
            }
        }
        return tracks
    }

    fun clearSource(): LibrarySnapshot = saveSource(null, null, null)

    private fun saveSource(url: String?, label: String?, tracks: JSONArray?): LibrarySnapshot {
        val previous = source
        prefs.edit {
            putString("source", url)
            putString("label", label)
            putString("personal", tracks?.toString())
        }
        if (previous != url && previous?.startsWith("content://") == true) {
            try {
                resolver.releasePersistableUriPermission(previous.toUri(), FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: SecurityException) {
                // The user may already have revoked this grant in Settings.
            }
        }
        return cached()
    }

    private fun fetch(url: URL, github: Boolean = false): Pair<JSONObject, URL> {
        val connection = url.openConnection() as HttpURLConnection
        connection.connectTimeout = 7_000
        connection.readTimeout = 10_000
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", "BSide-Android")
        try {
            val code = connection.responseCode
            if (github) when (code) {
                403, 429 -> error("GitHub 暂时拒绝了请求，继续使用已保存的曲目目录。请稍后再试。")
                404 -> error("找不到公开仓库，请检查地址和访问权限")
                409 -> error("仓库还是空的")
            }
            check(code in 200..299) { "曲库请求失败（HTTP $code）" }
            val text = connection.inputStream.bufferedReader().use { reader ->
                val buffer = CharArray(8192)
                buildString {
                    while (true) {
                        val n = reader.read(buffer)
                        if (n == -1) break
                        check(length + n <= 4_194_304) { "曲库索引过大" }
                        append(buffer, 0, n)
                    }
                }
            }
            return JSONObject(text) to connection.url
        } catch (_: JSONException) {
            throw IOException("接口没有返回 JSON 曲库")
        } catch (e: IOException) {
            throw IOException(if (github) "无法连接 GitHub，继续使用已保存的曲目目录。" else "无法连接曲库，请检查地址和网络", e)
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        val formats = setOf("mp3", "flac", "wav", "m4a", "aac", "ogg", "opus", "oga")
    }
}

internal data class LibrarySnapshot(
    val repo: RepositoryIndex = RepositoryIndex(RepositoryIndex.DEFAULT_SLUG),
    val tracks: List<Track> = emptyList(),
    val indexed: Int = 0,
    val matched: Int = 0,
    val sourcePlayable: Int = 0,
) {
    companion object {
        fun create(
            repo: RepositoryIndex,
            index: JSONObject,
            personal: JSONArray,
            repositoryAudio: JSONArray = JSONArray(),
        ): LibrarySnapshot {
            val catalog = Catalog.readIndex(index)
            val merged = Catalog.mergeWithRepository(catalog, repositoryAudio, personal)
            val playable = merged.filter { it.uri != null }.mapTo(hashSetOf()) { it.id }
            val sourcePlayable = Catalog.merge(catalog, personal).count { it.uri != null }
            return LibrarySnapshot(repo, merged, catalog.size, catalog.count { it.id in playable }, sourcePlayable)
        }
    }
}

internal object Catalog {
    // Original release years, independent of concert dates and later editions.
    private val years = mapOf(
        "被禁忌的游戏" to 2004, "梵高先生" to 2005, "这个世界会好吗" to 2006,
        "我爱南京" to 2009, "你好，郑州" to 2010, "F" to 2011, "1701" to 2014,
        "8" to 2016, "在每一条伤心的应天大街上" to 2016, "工体东路没有人" to 2009,
        "二零零九年十月十六日事件" to 2010, "我们也爱南京" to 2011, "Imagine-2011" to 2012,
        "108个关键词" to 2013, "勾三搭四" to 2014, "io" to 2015, "看见" to 2015, "动静" to 2016,
        "北京不插电" to 2016, "电声与管弦乐" to 2017, "电声与管弦乐II" to 2018,
    )
    private val prefix = Regex("""^(?:\d{1,3}\s*[.、_\- ]\s*|李志\s*[-–—_]\s*)+""")
    private val separators = Regex("""[\s，,]+""")

    fun fileTitle(name: String) = cleanTitle(name.substringBeforeLast('.').trim())

    private fun cleanTitle(title: String) = title.replaceFirst(prefix, "").trim().ifEmpty { title }

    fun readIndex(index: JSONObject): List<Track> = buildList {
        index.keys().forEach { album ->
            val songs = index.getJSONArray(album)
            for (i in 0 until songs.length()) {
                val title = songs.getString(i)
                add(Track(id(album, title), title, album, years[album]))
            }
        }
    }

    fun endpoint(value: String, base: URL? = null): URL {
        val message = "请输入有效的 HTTPS 地址"
        val text = value.trim().replace(" ", "%20")
        require(text.isNotEmpty()) { message }
        val url = try {
            URL(base, text)
        } catch (_: IOException) {
            throw IllegalArgumentException(message)
        }
        val loopback = url.host == "127.0.0.1" || url.host == "localhost"
        require(url.host.isNotBlank() && url.userInfo == null &&
            (url.protocol == "https" || (url.protocol == "http" && loopback))) { message }
        return url
    }

    fun fromApi(response: JSONObject, base: URL): JSONArray {
        val tracks = response.optJSONArray("tracks")
        require(tracks != null && tracks.length() > 0) { "接口需要返回非空的 tracks 数组" }
        return JSONArray().apply {
            for (i in 0 until tracks.length()) {
                val entry = tracks.optJSONObject(i)
                val title = (entry?.opt("title") as? String)?.trim()
                val audio = (entry?.opt("url") as? String)?.trim()
                require(entry != null && !title.isNullOrBlank() && !audio.isNullOrBlank()) {
                    "第 ${i + 1} 首歌缺少 title 或 url"
                }
                val album = (entry.opt("album") as? String)?.trim().orEmpty()
                val uri = endpoint(audio, base)
                val year = entry.optInt("year").takeIf { it in 1000..9999 }
                put(JSONObject().put("title", title).put("album", album)
                    .put("url", uri.toString()).put("year", year))
            }
        }
    }

    private fun normalize(name: String) = Normalizer.normalize(name, Normalizer.Form.NFKC)
        .lowercase().replace(separators, "")
    private fun id(album: String, title: String) = "${album.length}:$album${title.length}:$title"

    fun merge(index: List<Track>, personal: JSONArray): List<Track> {
        if (personal.length() == 0) return index
        val result = index.associateByTo(linkedMapOf()) { it.id }
        addRows(result, index, personal)
        return result.values.toList()
    }

    fun mergeWithRepository(index: List<Track>, repositoryAudio: JSONArray, personal: JSONArray): List<Track> {
        if (repositoryAudio.length() == 0) return merge(index, personal)
        val result = index.associateByTo(linkedMapOf()) { it.id }
        val repositoryKeys = mutableSetOf<String>()
        addRows(result, index, repositoryAudio, repositoryKeys, markAsRepository = true)
        addRows(result, index, personal, repositoryKeys)
        return result.values.toList()
    }

    private fun addRows(
        result: MutableMap<String, Track>,
        index: List<Track>,
        rows: JSONArray,
        repositoryKeys: MutableSet<String>? = null,
        markAsRepository: Boolean = false,
    ) {
        if (rows.length() == 0) return
        val albumNames = index.mapTo(hashSetOf()) { normalize(it.album) }
        val bySong = index.groupBy { normalize(cleanTitle(it.title)) }
        for (i in 0 until rows.length()) {
            val row = rows.getJSONObject(i)
            val title = row.getString("title")
            val album = row.optString("album")
            val candidates = bySong[normalize(cleanTitle(title))].orEmpty()
            // Never assign an ambiguous live version to an arbitrary studio recording.
            val albumKey = normalize(album)
            val looseFile = row.optBoolean("rootFile") && albumKey !in albumNames
            val match = if (album.isBlank() || looseFile) candidates.singleOrNull()
                else candidates.singleOrNull { normalize(it.album) == albumKey }
            val label = album.ifBlank { "未分类" }
            val year = row.optInt("year").takeIf { it > 0 }
            val song = match ?: Track(id(label, title), title, label, year ?: years[label])
            val uri = row.getString("url")
            var key = song.id
            var version = 1
            if (repositoryKeys != null && key in repositoryKeys) {
                // A selected local/API source replaces the repository stream for this version.
                repositoryKeys.remove(key)
            } else {
                while (result[key]?.uri != null && result[key]?.uri != uri) key = "${song.id}#${++version}"
                if (markAsRepository) repositoryKeys?.add(key)
            }
            result[key] = song.copy(id = key, uri = uri, year = year ?: song.year)
        }
    }
}
