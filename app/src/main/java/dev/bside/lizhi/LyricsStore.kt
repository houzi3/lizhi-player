package dev.bside.lizhi

import java.io.File
import java.io.IOException
import java.io.Reader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import kotlinx.coroutines.flow.MutableSharedFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Blocking text-only lookups. Keep the directory in private app storage for offline use. */
internal class LyricsStore(
    private val directory: File,
    private val now: () -> Long = System::currentTimeMillis,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection }
) {
    fun load(track: Track, refresh: Boolean = false): List<LyricLine> {
        val file = entry(track)
        cached(file, localOnly = refresh)?.let { return it }
        val title = Lrc.searchTitle(track.title) ?: return emptyList()
        val raw = Lrc.select(search(title), track.title, track.album)
        val lines = raw?.let(Lrc::parse).orEmpty()
        synchronized(writes) {
            // A file chosen while the request was in flight takes precedence.
            cached(file, localOnly = true)?.let { return it }
            val data = if (lines.isEmpty()) JSONObject().put("missedAt", now())
                else JSONObject().put("lrc", raw)
            write(file, data)
        }
        return lines
    }

    fun importLrc(track: Track, reader: Reader): List<LyricLine> =
        importLrc(track, reader.readLimited(MAX_LRC))

    fun importLrc(track: Track, raw: String): List<LyricLine> {
        require(raw.length <= MAX_LRC) { "歌词文件过大" }
        val lines = Lrc.parse(raw)
        require(lines.isNotEmpty()) { "文件中没有带时间轴的歌词" }
        synchronized(writes) {
            write(entry(track), JSONObject().put("local", true).put("lrc", raw))
        }
        imports.tryEmit(track.id)
        return lines
    }

    // Track IDs already distinguish different albums. Never use a title as a path.
    private fun entry(track: Track) = File(directory, "${UUID.nameUUIDFromBytes(track.id.toByteArray())}.json")

    private fun cached(file: File, localOnly: Boolean): List<LyricLine>? {
        if (!file.isFile) return null
        val data = try {
            JSONObject(file.readText())
        } catch (_: JSONException) {
            return null
        }
        if (localOnly && !data.optBoolean("local")) return null
        if (data.has("missedAt")) {
            val age = now() - data.optLong("missedAt")
            return if (age in 0L until MISS_TTL_MS) emptyList() else null
        }
        return Lrc.parse(data.optString("lrc")).takeIf { it.isNotEmpty() }
    }

    private fun write(file: File, value: JSONObject) {
        directory.mkdirs()
        val temp = File.createTempFile("lrc", ".tmp", directory)
        try {
            temp.writeText(value.toString())
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }

    private fun Reader.readLimited(limit: Int): String {
        val chunk = CharArray(8192)
        return buildString {
            while (true) {
                val count = read(chunk)
                if (count < 0) break
                if (length + count > limit) throw IOException("歌词内容过大")
                append(chunk, 0, count)
            }
        }
    }

    private fun search(title: String): JSONArray {
        val query = URLEncoder.encode(title, "UTF-8")
        val artist = URLEncoder.encode("李志", "UTF-8")
        val connection = open(URL("https://lrclib.net/api/search?track_name=$query&artist_name=$artist"))
        connection.connectTimeout = 5_000
        connection.readTimeout = 8_000
        connection.instanceFollowRedirects = false
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("User-Agent", CLIENT)
        connection.setRequestProperty("Lrclib-Client", CLIENT)
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("歌词服务暂时不可用（HTTP $code）")
            val text = connection.inputStream.bufferedReader().use { it.readLimited(4_194_304) }
            return JSONArray(text)
        } catch (error: JSONException) {
            throw IOException("歌词服务返回了无效数据", error)
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        val imports = MutableSharedFlow<String>(extraBufferCapacity = 1)
        private const val MAX_LRC = 1_048_576
        private const val MISS_TTL_MS = 7L * 24 * 60 * 60 * 1000
        private const val CLIENT = "NanjingLizhi-Android (dev.bside.lizhi)"
        private val writes = Any()
    }
}
