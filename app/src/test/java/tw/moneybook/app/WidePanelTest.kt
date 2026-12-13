package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.FrameSpots
import tw.moneybook.app.ui.baseFullDp
import tw.moneybook.app.ui.frameSpots
import tw.moneybook.app.ui.panelWidthDp

/** 寬版的記一筆面板（使用者 12/13，草圖 ci-out/land_edit_panel.png、land_edit_anim.png） */
class WidePanelTest {
    @Test
    fun panelIsAboutHalf() {
        // 手機橫拿（914dp 寬、導覽列 88）：一半約 413
        assertEquals(413f, panelWidthDp(914f - 88f), 0.01f)
        // 小的手機橫拿：最窄 340，直的排法才放得下
        assertEquals(340f, panelWidthDp(600f - 88f), 0.01f)
        // 平板橫拿：最寬 440，旁邊留給明細
        assertEquals(440f, panelWidthDp(1280f - 88f), 0.01f)
    }

    @Test
    fun panelRisesOnTheFarSide() {
        val w = 1000; val rw = 100; val pw = 400
        // 導覽列在左：面板一直在右邊（從下面浮上來，見 MoneyApp），底下那一頁慢慢讓出寬度
        assertEquals(FrameSpots(baseX = 100, baseW = 900, panelX = 600), frameSpots(w, rw, pw, 0f, right = false))
        assertEquals(FrameSpots(baseX = 100, baseW = 700, panelX = 600), frameSpots(w, rw, pw, 0.5f, right = false))
        assertEquals(FrameSpots(baseX = 100, baseW = 500, panelX = 600), frameSpots(w, rw, pw, 1f, right = false))
        // 導覽列在右：面板在左邊，底下那一頁往右讓
        assertEquals(FrameSpots(baseX = 0, baseW = 900, panelX = 0), frameSpots(w, rw, pw, 0f, right = true))
        assertEquals(FrameSpots(baseX = 400, baseW = 500, panelX = 0), frameSpots(w, rw, pw, 1f, right = true))
        // 動畫超過範圍也不會跑出去
        assertEquals(frameSpots(w, rw, pw, 1f, right = false), frameSpots(w, rw, pw, 1.2f, right = false))
    }

    @Test
    fun sideColumnStaysPutWhilePanelOpens() {
        // 手機橫拿：底下那一頁 826 寬、面板一半 413；開到一半時底下剩 619.5，反推回 826
        assertEquals(826f, baseFullDp(826f, 0f), 0.01f)
        assertEquals(826f, baseFullDp(826f - 413f * 0.5f, 0.5f), 0.5f)
        assertEquals(826f, baseFullDp(413f, 1f), 0.5f)
        // 面板夾在最窄 340、最寬 440
        assertEquals(600f, baseFullDp(600f - 340f, 1f), 0.5f)
        assertEquals(1200f, baseFullDp(1200f - 440f * 0.5f, 0.5f), 0.5f)
    }

    @Test
    fun railSideSavedAndOldDataIsLeft() {
        val base = Defaults.create()
        assertFalse(base.prefs.railRight)
        val d = base.copy(prefs = base.prefs.copy(railRight = true))
        assertTrue(Codec.decode(Codec.encode(d)).prefs.railRight)
        val old = org.json.JSONObject(Codec.encode(d)).also { it.getJSONObject("prefs").remove("railRight") }
        assertFalse(Codec.decode(old.toString()).prefs.railRight)
    }
}
