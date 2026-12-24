package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.BTN_TEXT
import tw.moneybook.app.ui.CUSTOM_PAL
import tw.moneybook.app.ui.Pal
import tw.moneybook.app.ui.Palettes
import tw.moneybook.app.ui.autoAccent
import tw.moneybook.app.ui.autoPal
import tw.moneybook.app.ui.customBg
import tw.moneybook.app.ui.hexOf
import tw.moneybook.app.ui.lightText
import tw.moneybook.app.ui.palOf
import tw.moneybook.app.ui.parseHex
import tw.moneybook.app.ui.pickHintText

/** 自訂配色（使用者 12/17，草圖 ci-out/custom_color.png、auto_pal.png）：只挑主色自動配，進階可以自己挑 */
class CustomPalTest {
    private fun hex(c: Long) = "#%06X".format(c and 0xFFFFFF)

    private fun atLeast(what: String, fg: Long, bg: Long, target: Double = Contrast.TEXT) {
        val r = Contrast.ratio(fg, bg)
        assertTrue("$what ${hex(fg)} 在 ${hex(bg)} 上只有 %.2f".format(r), r >= target)
    }

    /** 跟 ContrastTest 檢查現有 7 套配色一樣的標準 */
    private fun readable(p: Pal, what: String) {
        val t = p.lightText()
        for (bg in listOf(p.bg, p.card, p.soft)) {
            atLeast("$what 次要文字", t.sub, bg)
            atLeast("$what 主色文字", t.pri, bg)
            atLeast("$what 收入", t.inc, bg)
            atLeast("$what 支出", t.exp, bg)
            atLeast("$what 主要文字", p.ink, bg)
        }
        atLeast("$what 白字在主色文字色上", 0xFFFFFFFF, t.pri)
        atLeast("$what 按鈕上的白字", 0xFFFFFFFF, t.btn, BTN_TEXT)
        atLeast("$what 預算外標籤的字", t.onOut, p.out)
        for (bg in listOf(p.dBg, p.dCard)) {
            atLeast("$what 深色 主要文字", p.dInk, bg)
            atLeast("$what 深色 次要文字", p.dSub, bg)
            atLeast("$what 深色 主色", p.dPrimary, bg)
            atLeast("$what 深色 收入", p.dInc, bg)
            atLeast("$what 深色 支出", p.dExp, bg)
        }
        atLeast("$what 深色 按鈕上的字", p.dBg, p.dPrimary)
        // 背景是淺的、深色模式的背景是暗的
        assertTrue("$what 背景要淺", Contrast.luminance(p.bg) > 0.45)
        assertTrue("$what 深色背景要暗", Contrast.luminance(p.dBg) < 0.03)
    }

    @Test
    fun anyPrimaryGivesReadablePalette() {
        // 每 15 度一個色相 × 淺、中、深、灰：怎麼挑都看得清楚
        for (deg in 0 until 360 step 15) for ((l, s) in listOf(0.8 to 0.9, 0.55 to 0.6, 0.3 to 0.7, 0.5 to 0.0, 0.95 to 0.3)) {
            val c = Contrast.fromHsl(deg / 360.0, l, s)
            readable(autoPal(CustomPal(primary = c)), "主色 ${hex(c)}")
            readable(autoPal(CustomPal(primary = c, accentMode = 1)), "主色 ${hex(c)} 活潑")
        }
    }

    @Test
    fun advancedPicksAreUsedAndStillReadable() {
        // 進階：背景粉紅、收入支出對調（紅收入、綠支出）、點綴自己挑、主色很淡的黃
        val c = CustomPal(primary = 0xFFFFE680, bg = 0xFFFFE4EC, inc = 0xFFE0675B, exp = 0xFF4FA774, accent = 0xFF123456)
        val p = autoPal(c)
        assertEquals(0xFFFFE4EC, p.bg)
        assertEquals(0xFFE0675B, p.inc)
        assertEquals(0xFF4FA774, p.exp)
        assertEquals(0xFF123456, p.accent2)
        readable(p, "進階")
        // 背景挑了很深的：調到淺色（亮度 0.85）才用
        val dark = autoPal(CustomPal(bg = 0xFF202040))
        assertTrue(Contrast.luminance(dark.bg) > Contrast.luminance(0xFF202040))
        assertEquals(dark.bg, customBg(0xFF202040))
        readable(dark, "深背景")
        // 已經夠淺的背景不變
        assertEquals(0xFFF7EFE6, customBg(0xFFF7EFE6))
    }

    @Test
    fun accentModeAndAutoColors() {
        val blue = 0xFF468CC8
        assertNotEquals("和諧、活潑的點綴色不一樣", autoAccent(blue, 0), autoAccent(blue, 1))
        assertEquals(autoAccent(blue, 1), autoPal(CustomPal(primary = blue, accentMode = 1)).accent2)
        // 一般主色：收入綠、支出紅
        assertEquals(0xFF4FA774, autoPal(CustomPal(primary = blue)).inc)
        assertEquals(0xFFE0675B, autoPal(CustomPal(primary = blue)).exp)
        // 主色是綠的：收入換藍綠；主色是紅的：支出換別的顏色，才分得出來
        assertNotEquals(0xFF4FA774, autoPal(CustomPal(primary = 0xFF4FB38F)).inc)
        assertNotEquals(0xFFE0675B, autoPal(CustomPal(primary = 0xFFE05050)).exp)
        // 棕、橘的主色（奶茶可可、蜜桃橘的主色）支出照樣紅色，跟手調的配色一樣（使用者 12/24）
        assertEquals(0xFFE0675B, autoPal(CustomPal(primary = 0xFFB07F57)).exp)
        assertEquals(0xFFE0675B, autoPal(CustomPal(primary = 0xFFF58A5C)).exp)
        // 灰灰的紅（不太飽和）也照樣紅色
        assertEquals(0xFFE0675B, autoPal(CustomPal(primary = 0xFF9A7A78)).exp)
        // 名字空白用「我的配色」
        assertEquals("我的配色", autoPal(CustomPal(name = " ")).name)
        assertEquals(CUSTOM_PAL, autoPal(CustomPal()).key)
    }

    @Test
    fun savedAndOldDataStillWorks() {
        val base = Defaults.create()
        assertNull(base.prefs.customPal)
        val cp = CustomPal("海邊", 0xFF468CC8, 1, 0L, 0xFFFFE4EC, 0xFFE0675B, 0xFF4FA774)
        val d = base.copy(prefs = base.prefs.copy(palette = CUSTOM_PAL, customPal = cp))
        val back = Codec.decode(Codec.encode(d)).prefs
        assertEquals(cp, back.customPal)
        assertEquals(CUSTOM_PAL, back.palette)
        assertEquals("海邊", palOf(back).name)
        // 舊資料沒有 customPal
        val old = org.json.JSONObject(Codec.encode(d)).also { it.getJSONObject("prefs").remove("customPal") }
        val oldPrefs = Codec.decode(old.toString()).prefs
        assertNull(oldPrefs.customPal)
        // 選了自訂但資料不見：用第一套（奶茶可可），不會當掉
        assertEquals(Palettes[0].key, palOf(oldPrefs).key)
        // 一般配色照舊
        assertEquals("mint", palOf(base.prefs.copy(palette = "mint")).key)
    }

    @Test
    fun hexAndHints() {
        assertEquals("#468CC8", hexOf(0xFF468CC8))
        assertEquals(0xFF468CC8, parseHex("#468cc8"))
        assertEquals(0xFF468CC8, parseHex("468CC8"))
        assertNull(parseHex("#46CC8"))
        assertNull(parseHex("#GG8CC8"))
        // 主色太淡：白字不清楚，會自動加深
        assertFalse(pickHintText("PRIMARY", 0xFFFFE680, 0xFFFFFFFF).first)
        assertTrue(pickHintText("PRIMARY", 0xFF2E6DA4, 0xFFFFFFFF).first)
        assertFalse(pickHintText("INC", 0xFF9FE0B0, 0xFFF7EFE6).first)
        assertTrue(pickHintText("EXP", 0xFFB03020, 0xFFF7EFE6).first)
    }
}
