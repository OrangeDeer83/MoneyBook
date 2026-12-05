package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.BTN_TEXT
import tw.moneybook.app.ui.Palettes
import tw.moneybook.app.ui.lightText

/**
 * 文字對比度（合規檢查第 14 項，使用者 12/5 選乙：只調字）：
 * 7 套配色的淺色模式，當文字用的顏色在背景、卡片、淡色底上都要 4.5；
 * 預算外標籤上的字也要 4.5；按鈕維持白字，底色只加深到白字有 3（使用者 12/5 選 B）。深色模式本來就夠，不動。
 */
class ContrastTest {
    private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

    private fun atLeast(what: String, fg: Long, bg: Long, target: Double = Contrast.TEXT) {
        val r = Contrast.ratio(fg, bg)
        assertTrue("$what ${hex(fg)} 在 ${hex(bg)} 上只有 %.2f".format(r), r >= target)
    }

    @Test
    fun ratioMatchesWcagExamples() {
        assertEquals(21.0, Contrast.ratio(0xFF000000, 0xFFFFFFFF), 0.01)
        assertEquals(1.0, Contrast.ratio(0xFF777777, 0xFF777777), 0.001)
        // #777777 在白底是 4.48（常見的「差一點」例子）
        assertEquals(4.48, Contrast.ratio(0xFF777777, 0xFFFFFFFF), 0.01)
    }

    @Test
    fun darkenKeepsColorsThatAlreadyPass() {
        assertEquals(0xFF333333, Contrast.darkenTo(0xFF333333, listOf(0xFFFFFFFF)))
    }

    @Test
    fun darkenOnlyLowersLightnessUntilItPasses() {
        val c = 0xFFE0675B
        val out = Contrast.darkenTo(c, listOf(0xFFFFFFFF))
        assertTrue(Contrast.luminance(out) < Contrast.luminance(c))
        assertTrue(Contrast.ratio(out, 0xFFFFFFFF) >= Contrast.TEXT)
        // 只多降一小步：再淺一點點就不夠了（不會調得太深）
        assertTrue(Contrast.ratio(out, 0xFFFFFFFF) < Contrast.TEXT + 0.3)
        // 還是紅色系：紅最多
        assertTrue(((out shr 16) and 0xFF) > ((out shr 8) and 0xFF) && ((out shr 16) and 0xFF) > (out and 0xFF))
    }

    @Test
    fun lightTextPassesOnEveryLightBackground() {
        for (p in Palettes) {
            val t = p.lightText()
            for (bg in listOf(p.bg, p.card, p.soft)) {
                atLeast("${p.name} 次要文字", t.sub, bg)
                atLeast("${p.name} 主色文字", t.pri, bg)
                atLeast("${p.name} 收入", t.inc, bg)
                atLeast("${p.name} 支出", t.exp, bg)
                atLeast("${p.name} 主要文字", p.ink, bg)
            }
            // 漏改、還用 primary 當底色的地方放白字也看得清楚
            atLeast("${p.name} 白字在主色文字色上", 0xFFFFFFFF, t.pri)
        }
    }

    @Test
    fun buttonsKeepWhiteTextAndStayCloseToThePalette() {
        // 使用者 12/5 選 B（草圖 ci-out/button_text.png）：白字、底色只加深到 3
        for (p in Palettes) {
            val t = p.lightText()
            atLeast("${p.name} 按鈕上的白字", 0xFFFFFFFF, t.btn, BTN_TEXT)
            if (Contrast.ratio(0xFFFFFFFF, p.primary) >= BTN_TEXT) assertEquals("${p.name} 本來就夠，按鈕顏色不變", p.primary, t.btn)
            else assertTrue("${p.name} 只加深一點", Contrast.ratio(0xFFFFFFFF, t.btn) < BTN_TEXT + 0.2)
            atLeast("${p.name} 預算外標籤的字", t.onOut, p.out)
        }
    }

    @Test
    fun darkModeAlreadyPasses() {
        for (p in Palettes) {
            for (bg in listOf(p.dBg, p.dCard)) {
                atLeast("${p.name} 深色 主要文字", p.dInk, bg)
                atLeast("${p.name} 深色 次要文字", p.dSub, bg)
                atLeast("${p.name} 深色 主色", p.dPrimary, bg)
                atLeast("${p.name} 深色 收入", p.dInc, bg)
                atLeast("${p.name} 深色 支出", p.dExp, bg)
            }
            atLeast("${p.name} 深色 按鈕上的字", p.dBg, p.dPrimary)
        }
    }
}
