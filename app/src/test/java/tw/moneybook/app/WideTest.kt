package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.GridSpot
import tw.moneybook.app.ui.homeNarrowToWide
import tw.moneybook.app.ui.homeWideToNarrow
import tw.moneybook.app.ui.isWideWidth
import tw.moneybook.app.ui.masonry
import tw.moneybook.app.ui.statColumnWidth
import tw.moneybook.app.ui.statColumns

/** 寬版（橫拿、平板）的判斷與排版（使用者 12/12，草圖 ci-out/plan_landscape.png） */
class WideTest {
    @Test
    fun wideByWidthNotOrientation() {
        // 直拿手機
        assertFalse(isWideWidth(360))
        assertFalse(isWideWidth(411))
        // 很小的手機橫拿還不到 600：照舊用直的版面
        assertFalse(isWideWidth(599))
        // 手機橫拿、平板直拿
        assertTrue(isWideWidth(600))
        assertTrue(isWideWidth(800))
        assertTrue(isWideWidth(915))
    }

    @Test
    fun statColumnsByWidth() {
        // 列表寬度（扣掉左邊導覽列）：手機橫拿約 500～830 放 2 張
        assertEquals(2, statColumns(500f))
        assertEquals(2, statColumns(830f))
        // 再寬放 3 張，平板橫拿也最多 3 張
        assertEquals(3, statColumns(900f))
        assertEquals(3, statColumns(1200f))
        // 寬版一定至少 2 張
        assertEquals(2, statColumns(300f))
    }

    @Test
    fun statColumnWidthSplitsGap() {
        assertEquals(396f, statColumnWidth(800f, 2), 0.01f)
        assertEquals((900f - 16f) / 3, statColumnWidth(900f, 3), 0.01f)
    }

    @Test
    fun masonryPutsCardInShortestColumn() {
        val (spots, total) = masonry(listOf(100, 50, 30, 40), cols = 2, gap = 8)
        // 第一張左、第二張右；第三張放在比較矮的右邊（50 < 100）；第四張：左 100、右 50+8+30=88 → 右邊
        assertEquals(listOf(GridSpot(0, 0), GridSpot(1, 0), GridSpot(1, 58), GridSpot(1, 96)), spots)
        assertEquals(136, total)
    }

    @Test
    fun masonryTieGoesLeftAndKeepsOrder() {
        val (spots, total) = masonry(listOf(10, 10, 10, 10), cols = 3, gap = 8)
        assertEquals(listOf(GridSpot(0, 0), GridSpot(1, 0), GridSpot(2, 0), GridSpot(0, 18)), spots)
        assertEquals(28, total)
        assertEquals(Pair(emptyList<GridSpot>(), 0), masonry(emptyList(), 3, 8))
    }

    @Test
    fun homeScrollMapsBetweenLayouts() {
        // 直的前面有 4 個摘要項目（書本列、吉祥物、預算、本月支出）
        // 捲在摘要裡 → 寬版右邊明細從頭
        assertEquals(0 to 0, homeNarrowToWide(2, 30, base = 4))
        // 捲到明細的第 3 個項目 → 寬版同一個
        assertEquals(3 to 12, homeNarrowToWide(7, 12, base = 4))
        // 寬版明細在最上面 → 直的回到整頁最上面
        assertEquals(0 to 0, homeWideToNarrow(0, 0, base = 4))
        // 寬版捲到明細中間 → 直的同一個明細項目
        assertEquals(7 to 12, homeWideToNarrow(3, 12, base = 4))
        assertEquals(4 to 5, homeWideToNarrow(0, 5, base = 4))
    }
}
