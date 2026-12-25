package dev.bside.lizhi

import java.text.Normalizer
import org.json.JSONArray

internal data class LyricLine(val timeMs: Long, val text: String)

internal object Lrc {
    private val timestamp = Regex("""\[(\d{1,4}):([0-5]?\d)(?:[.:](\d+))?]""")
    private val offset = Regex("""(?im)^\s*\[offset\s*:\s*([+-]?\d{1,9})\s*]\s*$""")

    fun parse(raw: String): List<LyricLine> {
        val source = raw.removePrefix("\uFEFF")
        // A positive offset brings the entire lyric forward, even when the tag is at the end.
        val advance = offset.find(source)?.groupValues?.get(1)?.toLong() ?: 0L
        val groups = sortedMapOf<Long, MutableSet<String>>()
        for (row in source.lineSequence()) {
            val line = row.trim()
            val times = mutableListOf<Long>()
            var index = 0
            while (true) {
                val tag = timestamp.matchAt(line, index) ?: break
                val (minute, second, fraction) = tag.destructured
                val ms = minute.toLong() * 60_000 + second.toLong() * 1_000 +
                    fraction.take(3).padEnd(3, '0').toInt()
                times.add((ms - advance).coerceAtLeast(0L))
                index = tag.range.last + 1
                while (index < line.length && line[index].isWhitespace()) index++
            }
            if (times.isEmpty() || index == line.length) continue
            val text = line.substring(index)
            for (time in times) groups.getOrPut(time) { linkedSetOf() }.add(text)
        }
        return groups.map { (time, texts) -> LyricLine(time, texts.joinToString("\n")) }
    }

    fun current(lines: List<LyricLine>, positionMs: Long): Int {
        val index = lines.binarySearchBy(positionMs) { it.timeMs }
        return if (index >= 0) index else -index - 2
    }

    private val bracket = Regex("""[(\[【]([^)\]】]*)[)\]】]""")
    private val medley = Regex("""[&+]""")
    private val singer = Regex("""(?<![\p{L}\p{N}])李志(?![\p{L}\p{N}])""")
    private val credit = Regex("""^李志\s*[-–—]+\s*|\s*[-–—]+\s*李志$""")
    private val date = Regex("""\s*-?\s*\d{4}(?:[./-]\d{1,2}[./-]\d{1,2})?$""")
    private val punctuation = Regex("""[^\p{L}\p{N}]+""")

    private fun normalize(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC)
    private fun key(text: String) = normalize(text).lowercase().replace(punctuation, "")

    fun searchTitle(title: String): String? {
        val original = normalize(title).trim()
        if (medley.containsMatchIn(original)) return null
        val base = original.replace(bracket, "").trim().replace(credit, "")
            .substringBefore('—').substringBefore('–').trim()
        return base.replace(date, "").trim().ifEmpty { base }.takeIf { key(it).isNotEmpty() }
    }

    fun select(results: JSONArray, title: String, album: String): String? {
        val wanted = key(searchTitle(title) ?: return null)
        val record = key(album).let { if (it == "imagine2011") "imagine" else it }
        var best: String? = null
        var bestScore = -1
        for (i in 0 until results.length()) {
            val row = results.optJSONObject(i) ?: continue
            val synced = row.opt("syncedLyrics") as? String ?: continue
            if (row.optBoolean("instrumental") || !singer.containsMatchIn(row.optString("artistName"))) continue
            val name = normalize(row.optString("trackName"))
            if (medley.containsMatchIn(name)) continue
            if (key(name.replace(bracket, "")) != wanted &&
                bracket.findAll(name).none { key(it.groupValues[1]) == wanted }) continue

            // Prefer a complete album match over a partial one, especially for live editions.
            val candidate = key(row.optString("albumName"))
            val score = when {
                record.isNotEmpty() && candidate == record -> 2
                record.length > 1 && candidate.contains(record) -> 1
                else -> 0
            }
            if (score <= bestScore || parse(synced).isEmpty()) continue
            best = synced
            bestScore = score
            if (score == 2) break
        }
        return best
    }
}
