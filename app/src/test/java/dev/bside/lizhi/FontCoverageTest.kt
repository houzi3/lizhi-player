package dev.bside.lizhi

import java.awt.Font
import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test

class FontCoverageTest {
    private fun face(name: String) = Font.createFont(Font.TRUETYPE_FONT, File("src/main/res/font/$name.ttf"))

    private fun Font.checkText(text: String) {
        val missing = text.toSet().filterNot { canDisplay(it) }
        assertTrue("$name missing $missing", missing.isEmpty())
    }

    @Test fun fullSerifCoversTheCatalogAndUnlistedText() {
        val font = face("serif")
        val tracks = Catalog.readIndex(JSONObject(File("src/main/assets/catalog.json").readText()))
        font.checkText(tracks.joinToString(" ") { it.title + it.album })
        font.checkText("梧桐巷的鞦韆與餘暉 · 霧中鐘聲 2026… API GitHub 03:24 –:––")
        assertTrue("Expected full CJK coverage", (0x4E00..0x9FFF).all { font.canDisplay(it) })
    }

    @Test fun handwritingCoversThePostcardsAndSeals() {
        face("brush").checkText("南京李志热河山阴路的夏天天空之城全部唱片架歌本喜欢听过随机随便听听播放曲目曲库歌词")
    }
}
