package dev.bside.lizhi

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LrcTest {
    @Test fun repeatsSortsAndMergesSimultaneousLines() {
        val lines = Lrc.parse("\uFEFF[00:03.001] [00:01.2]  第一项 \r\n" +
            "[00:01.20]第一项\n[00:01.200]补充\n[1:04:5921]最后一项\n[00:02]中间")
        assertEquals(listOf(LyricLine(1200, "第一项\n补充"), LyricLine(2000, "中间"),
            LyricLine(3001, "第一项"), LyricLine(64592, "最后一项")), lines)
    }

    @Test fun skipsUnusableLinesWithoutLosingValidOnes() {
        assertTrue(Lrc.parse("[ar:作者]\n没有时间\n[01:61]无效\n[00:12]   \n[xx:yy]错误").isEmpty())
        assertEquals(listOf(LyricLine(1050, "正文")), Lrc.parse("[00:01.05]正文\n[offset:x]"))
    }

    @Test fun globalOffsetCanAdvanceOrDelayAllLines() {
        assertEquals(listOf(0L, 850L), Lrc.parse("[00:00]甲\n[00:01]乙\n[Offset:+150]").map { it.timeMs })
        assertEquals(1150L, Lrc.parse("[offset:-150]\n[00:01]甲").single().timeMs)
    }

    @Test fun highlightsAtBoundariesAndAfterSeekingBackwards() {
        val lines = Lrc.parse("[00:05]甲\n[00:06]乙")
        assertEquals(-1, Lrc.current(emptyList(), 0))
        assertEquals(-1, Lrc.current(lines, 4999))
        assertEquals(0, Lrc.current(lines, 5000))
        assertEquals(1, Lrc.current(lines, 6000))
        assertEquals(1, Lrc.current(lines, 8900))
        assertEquals(0, Lrc.current(lines, 5999))
    }

    @Test fun cleansCreditsVersionsAndDatesWithoutDiscardingNumericTitles() {
        assertEquals("样本", Lrc.searchTitle(" 李志 - 样本（现场版） 2017.11.3 "))
        assertEquals("样本", Lrc.searchTitle("样本【小样】— 题赠"))
        assertEquals("样本", Lrc.searchTitle("样本 - 李志"))
        assertEquals("2000", Lrc.searchTitle("2000"))
        assertNull(Lrc.searchTitle("片段甲＆片段乙"))
        assertNull(Lrc.searchTitle("甲＋乙"))
    }

    private fun candidate(record: String, name: String = "样本", artist: String = "李志",
                          lrc: String = "[00:01]$record") = JSONObject()
        .put("albumName", record).put("artistName", artist).put("trackName", name).put("syncedLyrics", lrc)

    @Test fun prefersSameAlbumAndUnderstandsBracketedNames() {
        val rows = JSONArray().put(candidate("甲")).put(candidate("乙卷")).put(candidate("乙", "Sample (样本)"))
        assertEquals("[00:01]乙", Lrc.select(rows, "样本 (现场)", "乙"))
        assertEquals("[00:01]甲", Lrc.select(rows, "样本", "未知专辑"))
        val edition = JSONArray().put(candidate("甲")).put(candidate("IMAGINE · 舞台", "样本（舞台）"))
        assertEquals("[00:01]IMAGINE · 舞台", Lrc.select(edition, "样本", "Imagine-2011"))
    }

    @Test fun aSingleLetterAlbumRequiresACompleteMatch() {
        val rows = JSONArray().put(candidate("首选")).put(candidate("Full"))
        assertEquals("[00:01]首选", Lrc.select(rows, "样本", "F"))
        rows.put(candidate("f"))
        assertEquals("[00:01]f", Lrc.select(rows, "样本", "F"))
    }

    @Test fun skipsWrongArtistsMedleysInstrumentalsAndMalformedResponses() {
        val rows = JSONArray().put(JSONObject.NULL).put(candidate("甲", artist = "李志明"))
            .put(candidate("甲", "样本甲")).put(candidate("甲", "样本&合唱"))
            .put(candidate("甲").put("instrumental", true))
            .put(candidate("甲", lrc = "无时间轴")).put(candidate("甲").put("syncedLyrics", JSONObject.NULL))
        assertNull(Lrc.select(rows, "样本", "甲"))
        rows.put(candidate("乙", artist = "李志、同伴"))
        assertEquals("[00:01]乙", Lrc.select(rows, "样本", "甲"))
        assertNull(Lrc.select(rows, "样本+乙", "甲"))
    }
}
