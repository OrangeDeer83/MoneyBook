package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** 自組桌面小工具（草圖 ci-out/widget_compose2.png）：排版存檔、放不下就不畫、區塊的數字、點了打開哪裡 */
class WidgetLayoutTest {
    private val base = Defaults.create()
    private val today = LocalDate.of(2026, 11, 21)
    private val book = base.currentBook.id
    private val cat = base.categories.first { it.kind == TxType.EXPENSE && it.parentId != null }
    private val acc = base.accounts.first().id

    private fun tpl(id: Long, name: String) = Template(id, name, TxType.EXPENSE, 0L, cat.id, acc, "", emptyList())
    private fun spend(id: Long, amount: Long, day: LocalDate) =
        Txn(id, book, TxType.EXPENSE, amount, cat.id, acc, null, day.toEpochDay(), "", emptyList())

    @Test
    fun exampleIsTheTrialLayoutAndEverythingElseIsAddable() {
        val d = base.copy(templates = listOf(tpl(901, "早餐"), tpl(902, "午餐"), tpl(903, "捷運"), tpl(904, "晚餐")))
        val l = WBlocks.example(1000, "每天看", d)
        assertEquals(
            listOf(listOf("spend", "left"), listOf("bar"), listOf("tpls"), listOf("reimb", "add"), listOf("income"), listOf("perday")),
            l.layout.rows.map { it.ids },
        )
        assertEquals(listOf(901L, 902L, 903L), WBlocks.tplIds(d, l.opts))
        // 可以加的：沒用到的都在，捷徑只列一個
        val add = WBlocks.addable(l.layout)
        assertTrue("week" in add && "mascot" in add && "net" in add)
        assertEquals(listOf("shortcut1"), add.filter { WBlocks.isShortcut(it) })
        assertFalse("spend" in add)
        // 加了第一個捷徑，下一個捷徑才出來
        val l2 = WBlocks.PAGE.show(l.layout, "shortcut1")
        assertEquals(listOf("shortcut2"), WBlocks.addable(l2).filter { WBlocks.isShortcut(it) })
    }

    @Test
    fun saveAndLoadWithTheBackup() {
        val d = base.copy(templates = listOf(tpl(901, "早餐")))
        val l = WBlocks.example(1000, "每天看", d).copy(
            opts = mapOf("tpls" to "901", "add" to "INCOME", "shortcut1" to "reimb"), bookId = book, bg = 2, tone = 1, font = 0,
        )
        val back = Codec.decode(Codec.encode(d.copy(widgetLayouts = listOf(l))))
        assertEquals(listOf(l), back.widgetLayouts)
        assertTrue(back.nextId > 1000L)
        // 舊的資料沒有這個欄位
        assertEquals(emptyList<WLayout>(), Codec.decode(Codec.encode(base)).widgetLayouts)
    }

    @Test
    fun templatesInTheBlockFollowTheSavedOrderAndDropDeletedOnes() {
        val d = base.copy(templates = (1..10).map { tpl(900L + it, "T$it") })
        assertEquals(listOf(903L, 901L), WBlocks.tplIds(d, mapOf("tpls" to "903,999,901,903")))
        // 最多 8 個
        assertEquals(8, WBlocks.tplIds(d, mapOf("tpls" to (901..910).joinToString(","))).size)
        // 空的＝都不放（只剩＋）
        assertEquals(emptyList<Long>(), WBlocks.tplIds(d, mapOf("tpls" to "")))
    }

    @Test
    fun cellsTallMeansThatManyRows() {
        // 使用者 12/5（草圖 ci-out/widget_rows2.png）：高幾格就畫前幾排，排版比較矮就每排一起拉高
        val l = WBlocks.example(1000, "每天看", base)
        // 範例：支出｜剩餘、進度條、常用記帳（3 個＋＝一排）、報銷｜記一筆、收入、每天還能花＝6 排
        assertEquals(6, WBlocks.totalUnits(l.layout, 3))
        fun h(cells: Int) = WBlocks.cellsHeight(cells)      // 跟排版頁預覽估的一樣
        assertEquals(3, WBlocks.cellsOf(h(3)))
        assertEquals(1, WBlocks.cellsOf(20f))
        // 使用者 12/5 的手機：1、2、3 格高大約 102、219、336dp，要是 1、2、3 排（舊的估成 1、3、4 排）
        assertEquals(listOf(1, 2, 3), listOf(102f, 219f, 336f).map { WBlocks.cellsOf(it) })
        assertEquals(listOf(1, 2, 3), listOf(95f, 205f, 320f).map { WBlocks.cellsOf(it) })
        // 桌面照實際大小挑版本：每個版本的最矮高度算回去剛好是那個格數，再矮一點就是少一格
        for (n in 1..WBlocks.MAX_UNITS) {
            assertEquals(n, WBlocks.cellsOf(WBlocks.cellsMinHeight(n) + 1f))
            assertEquals(n, WBlocks.cellsOf(WBlocks.cellsHeight(n)))
            if (n > 1) assertEquals(n - 1, WBlocks.cellsOf(WBlocks.cellsMinHeight(n) - 2f))
        }
        // 3 格高：前 3 排，每排一格
        val p3 = WBlocks.plan(l, 3, h(3))
        assertEquals(listOf(0 to 1, 1 to 1, 2 to 1), p3.rows)
        assertEquals((h(3) - 16f - 12f) / 3, p3.unit, 0.01f)
        // 拉長到 5 格：又多畫兩排
        assertEquals(5, WBlocks.plan(l, 3, h(5)).units)
        // 8 格高、排版只有 6 排：6 排都畫、每排拉高填滿
        val p8 = WBlocks.plan(l, 3, h(8))
        assertEquals(6, p8.units)
        assertEquals(h(8) - 16f, 6 * p8.unit + 5 * WBlocks.GAP, 0.01f)
    }

    @Test
    fun templatesOverOneRowCountAsMoreRows() {
        val l = WBlocks.example(1000, "每天看", base)
        // 常用記帳 4 個＋＝5 格：整排一排 4 格 → 兩排
        assertEquals(2, WBlocks.tplRows(false, 4))
        assertEquals(1, WBlocks.tplRows(false, 3))
        assertEquals(3, WBlocks.tplRows(false, WBlocks.TPL_MAX))
        // 半排一排 2 格：3 個＋ → 兩排
        assertEquals(2, WBlocks.rowUnits(CardRow(WBlocks.TPLS, WBlocks.SPEND, true), 3))
        assertEquals(7, WBlocks.totalUnits(l.layout, 4))
        // 3 格高剛好切在常用記帳中間：只畫常用記帳的第一排
        assertEquals(listOf(0 to 1, 1 to 1, 2 to 1), WBlocks.plan(l, 4, WBlocks.cellsHeight(3)).rows)
        assertEquals(listOf(0 to 1, 1 to 1, 2 to 2), WBlocks.plan(l, 4, WBlocks.cellsHeight(4)).rows)
    }

    @Test
    fun tooShortCellsDrawOneRowLessInsteadOfShrinkingText() {
        val top = WLayout(1, "t", CardLayout(listOf(CardRow(WBlocks.TOP3), CardRow(WBlocks.SPEND))))
        // 兩格高（164dp）：一格約 71dp，本月花最多要 74 → 只畫一排
        assertEquals(1, WBlocks.plan(top, 0, 164f).units)
        // 換成數字就放得下兩排
        val nums = WLayout(1, "n", CardLayout(listOf(CardRow(WBlocks.SPEND), CardRow(WBlocks.INCOME))))
        assertEquals(2, WBlocks.plan(nums, 0, 164f).units)
        // 字放大：數字也要比較高
        assertEquals(2, WBlocks.plan(nums.copy(font = 2), 0, 164f).units)
        assertEquals(1, WBlocks.plan(nums.copy(font = 2), 0, 120f).units)
        // 很高的小工具也最多畫 10 格（桌面小工具一欄最多放 10 個）
        val many = WLayout(1, "m", CardLayout((1..12).map { CardRow(WBlocks.SPEND) }))
        assertEquals(WBlocks.MAX_UNITS, WBlocks.plan(many, 0, 2000f).units)
        // 沒有區塊
        assertEquals(0, WBlocks.plan(WLayout(1, "e", CardLayout(emptyList())), 0, 300f).units)
    }

    @Test
    fun numbersFollowTheBookAndBudget() {
        val d0 = base.copy(
            txns = listOf(spend(1, 300, today), spend(2, 700, today.minusDays(3)), spend(3, 999, today.minusMonths(1))),
            books = base.books.map { it.copy(budget = 10_000L) },
        )
        assertEquals(WNum("本月支出", "$1,000"), d0.widgetNum(WBlocks.SPEND, today, 0))
        assertEquals(WNum("今天花了", "$300"), d0.widgetNum(WBlocks.TODAY, today, 0))
        assertEquals(WNum("剩餘預算", "$9,000", 1), d0.widgetNum(WBlocks.LEFT, today, 0))
        // 11/21 到月底還有 10 天
        assertEquals(WNum("每天還能花", "$900", 1, "還有 10 天"), d0.widgetNum(WBlocks.PERDAY, today, 0))
        assertEquals(WNum("刷卡待確認", "3 筆", 2), d0.widgetNum(WBlocks.PEND, today, 3))
        val bar = d0.widgetBar(today)!!
        assertEquals(0.1f, bar.used, 0.0001f)
        assertEquals("11 月預算 10%・還剩 \$9,000", bar.label)
        // 超出預算
        val over = d0.copy(books = d0.books.map { it.copy(budget = 500L) })
        assertEquals(WNum("超出預算", "$500", 2), over.widgetNum(WBlocks.LEFT, today, 0))
        assertTrue(over.widgetBar(today)!!.over)
        // 沒設預算
        val none = d0.copy(books = d0.books.map { it.copy(budget = 0L) })
        assertEquals(WNum("剩餘預算", "還沒設定"), none.widgetNum(WBlocks.LEFT, today, 0))
        assertEquals(null, none.widgetBar(today))
        // 近 7 天：舊的在前，今天最後
        val week = d0.widgetWeek(today)
        assertEquals(7, week.size)
        assertEquals(21 to 300L, week.last())
        assertEquals(18 to 700L, week[3])
        // 花最多：只有一個分類
        assertEquals(listOf(Triple(base.topOf(cat).name, 1000L, 100)), d0.widgetTop3(today))
    }

    @Test
    fun otherBookOnlyWhenItExists() {
        val l = WBlocks.example(1000, "旅行", base).copy(bookId = 424242L)
        assertEquals(base.currentBook.id, base.forWidget(l).currentBook.id)
    }

    @Test
    fun whereTappingOpens() {
        val l = WBlocks.example(1000, "每天看", base).copy(opts = mapOf("add" to "TRANSFER", "shortcut2" to "stats"))
        assertEquals("home", widgetOpen(WBlocks.SPEND, l, today))
        assertEquals("rank", widgetOpen(WBlocks.BAR, l, today))
        assertEquals("po-month:" + YearMonth.of(2026, 11), widgetOpen(WBlocks.PRE, l, today))
        assertEquals("add:TRANSFER", widgetOpen(WBlocks.ADD, l, today))
        assertEquals("stats", widgetOpen("shortcut2", l, today))
        // 沒設定過的捷徑：預購清單
        assertEquals("preorders", widgetOpen("shortcut1", l, today))
        assertEquals("捷徑：統計", WBlocks.name("shortcut2", l.opts))
    }
}
