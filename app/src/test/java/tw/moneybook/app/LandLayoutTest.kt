package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.statColumnWidths

/** 橫拿統計頁的兩欄排版（使用者 12/13，草圖 ci-out/land_wheel.png、land_half.png） */
class LandLayoutTest {
    private val P = CardPages.PERIOD
    private val L = CardPages.PERIOD_LAND

    @Test
    fun defaultSmallCardsNearRailBigChartsOnOtherSide() {
        val (main, other) = L.normalize(null).splitColumns()
        assertEquals(listOf("tips", "sum", "inout", "weekday", "hours"), main.rows.flatMap { it.ids })
        assertEquals(listOf("cat", "heat", "yearBars"), other.rows.flatMap { it.ids })
        // 欄裡面還是可以半排（甲）
        assertTrue(main.rows.last().half)
        val (tm, to) = CardPages.TREND_LAND.normalize(null).splitColumns()
        assertEquals(listOf("asset", "savings", "months"), tm.rows.flatMap { it.ids })
        assertEquals(listOf("bars", "catTrend"), to.rows.flatMap { it.ids })
    }

    @Test
    fun portraitAndLandscapeSavedSeparately() {
        val base = Defaults.create()
        val land = L.moveToRow(L.normalize(null), "cat", 0)
        val d = base.copy(prefs = base.prefs.copy(cardLayouts = mapOf(L.key to land.encode())))
        val back = Codec.decode(Codec.encode(d))
        // 橫拿那一份照存的讀回來
        assertEquals(land, L.normalize(back.prefs.cardLayouts[L.key]?.let { CardLayout.decode(it) }))
        // 直拿那一份沒動，還是預設
        assertNull(back.prefs.cardLayouts[P.key])
        assertEquals(P.default, P.normalize(back.prefs.cardLayouts[P.key]?.let { CardLayout.decode(it) }))
    }

    @Test
    fun dragAcrossTheSplitChangesColumn() {
        val l = L.normalize(null)
        val m = l.rows.indexOfFirst { CardPages.SPLIT in it.ids }
        // 把「收支」拖到另一欄最上面（分隔的下一排前面）
        val moved = L.moveToRow(l, "sum", m + 1)
        val (main, other) = moved.splitColumns()
        assertTrue("sum" !in main.rows.flatMap { it.ids })
        assertEquals("sum", other.rows.first().left)
        // 拖到另一欄最下面
        val (_, o2) = L.moveToRow(l, "tips", l.rows.size).splitColumns()
        assertEquals("tips", o2.rows.last().left)
    }

    @Test
    fun splitCannotBeHiddenOrHalved() {
        val l = L.normalize(null)
        assertSame(l, L.hide(l, CardPages.SPLIT))
        assertEquals(l, L.setHalf(l, CardPages.SPLIT, true))
        // 存檔被改壞（分隔不見）：全部放在靠選單那一欄
        val broken = CardLayout(l.rows.filter { CardPages.SPLIT !in it.ids })
        val (main, other) = broken.splitColumns()
        assertEquals(broken.rows, main.rows)
        assertTrue(other.rows.isEmpty())
    }

    @Test
    fun hiddenCardsStayHiddenInBothColumns() {
        val l = L.hide(L.normalize(null), "heat")
        val (main, other) = l.splitColumns()
        assertTrue("heat" !in (main.rows + other.rows).flatMap { it.ids })
        assertEquals(listOf("heat"), other.hidden)
    }

    @Test
    fun otherColumnIsPanelWide() {
        // 手機橫拿：底下那一頁 826、面板 413 → 兩欄一樣寬
        assertEquals(413 to 413, statColumnWidths(826, 413))
        // 平板：面板最寬 440，靠選單那一欄拿剩下的
        assertEquals(752 to 440, statColumnWidths(1192, 440))
    }

    @Test
    fun pagesMapBothWays() {
        assertSame(L, CardPages.landOf(P))
        assertSame(P, CardPages.portraitOf(L))
        assertSame(L, CardPages.of("period.land"))
        assertNull(CardPages.landOf(CardPages.ASSET))
    }
}
