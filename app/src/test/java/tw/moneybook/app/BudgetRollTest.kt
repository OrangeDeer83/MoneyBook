package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/**
 * 預算沒花完的留到下個月（使用者 12/12，草圖 ci-out/plan_budget_roll.png）：
 * 一直累積（使用者選的）；超支要不要從下個月扣另外一個開關；從打開的那個月開始算
 */
class BudgetRollTest {
    private val base0 = Defaults.create()
    private val bookId = base0.currentBook.id
    private val food = base0.categories.first { it.kind == TxType.EXPENSE && it.parentId == null }.id
    private val cash = base0.accounts.first().id
    private val sep = YearMonth.of(2026, 9)
    private val dec = YearMonth.of(2026, 12)

    private fun spend(id: Long, m: YearMonth, amount: Long) =
        Txn(id, bookId, TxType.EXPENSE, amount, food, cash, null, m.atDay(5).toEpochDay(), "", emptyList())

    /** 每月 $20,000，9 月開始；9 月花 18,500、10 月花 23,000、11 月花 15,300、12 月花 13,400 */
    private fun data(neg: Boolean, on: Boolean = true, from: String = "2026-09"): AppData {
        val book = base0.currentBook.copy(budget = 20_000, rollover = on, rolloverNeg = neg, rolloverFrom = from)
        return base0.copy(
            books = base0.books.map { if (it.id == bookId) book else it },
            txns = listOf(spend(1, sep, 18_500), spend(2, sep.plusMonths(1), 23_000), spend(3, sep.plusMonths(2), 15_300), spend(4, dec, 13_400)),
        )
    }

    @Test
    fun keepsAddingUpWithOverspendDeducted() {
        // 草圖的例子（超支也扣）：9 月留 1,500 → 10 月 21,500 花 23,000 超支 1,500 → 11 月 18,500 花 15,300 留 3,200 → 12 月 23,200
        val d = data(neg = true)
        val rows = d.budgetRollList(dec)
        assertEquals(listOf(sep, sep.plusMonths(1), sep.plusMonths(2), dec), rows.map { it.month })
        assertEquals(listOf(20_000L, 21_500L, 18_500L, 23_200L), rows.map { it.total })
        assertEquals(listOf(1_500L, -1_500L, 3_200L, 9_800L), rows.map { it.left })
        assertEquals(3_200L, d.budgetCarry(dec, dec))
        assertEquals(23_200L, d.budgetTotal(dec, dec))
    }

    @Test
    fun overspendForgivenWhenOff() {
        // 超支不扣：10 月超支就算了，11 月重新 20,000、留 4,700 → 12 月 24,700
        val d = data(neg = false)
        assertEquals(listOf(20_000L, 21_500L, 20_000L, 24_700L), d.budgetRollList(dec).map { it.total })
        assertEquals(24_700L, d.budgetTotal(dec, dec))
    }

    @Test
    fun startsFromTheMonthItWasTurnedOn() {
        // 11 月才打開：11 月本身不多，12 月多 11 月剩的 4,700；之前的月份不滾進來
        val d = data(neg = true, from = "2026-11")
        assertEquals(0L, d.budgetCarry(YearMonth.of(2026, 11), dec))
        assertEquals(24_700L, d.budgetTotal(dec, dec))
        // 沒打開：照原本的預算
        assertEquals(20_000L, data(neg = true, on = false).budgetTotal(dec, dec))
        assertTrue(data(neg = true, on = false).budgetRollList(dec).isEmpty())
    }

    @Test
    fun futureMonthsAndUnsetMonths() {
        val d = data(neg = true)
        // 還沒到的月份：這個月還沒過完，不算留下的
        assertEquals(20_000L, d.budgetTotal(YearMonth.of(2027, 1), dec))
        // 有一個月沒設預算（0）：從那裡重新開始
        val book = d.currentBook.copy(monthBudgets = mapOf("2026-11" to 0L))
        val d2 = d.copy(books = d.books.map { if (it.id == bookId) book else it })
        assertEquals(0L, d2.budgetTotal(YearMonth.of(2026, 11), dec))
        assertEquals(20_000L, d2.budgetTotal(dec, dec))
        // 超支扣到不剩：0，不會變負的
        val d3 = d.copy(txns = d.txns + spend(9, sep, 60_000))
        assertEquals(0L, d3.budgetTotal(sep.plusMonths(1), dec))
    }

    @Test
    fun savedAndOldDataDefaults() {
        val d = data(neg = true)
        val b = Codec.decode(Codec.encode(d)).currentBook
        assertTrue(b.rollover)
        assertTrue(b.rolloverNeg)
        assertEquals("2026-09", b.rolloverFrom)
        // 舊資料沒有這些欄位：關著
        val old = org.json.JSONObject(Codec.encode(base0))
        val arr = old.getJSONArray("books")
        for (i in 0 until arr.length()) listOf("rollover", "rolloverNeg", "rolloverFrom").forEach { arr.getJSONObject(i).remove(it) }
        val ob = Codec.decode(old.toString()).currentBook
        assertFalse(ob.rollover)
        assertFalse(ob.rolloverNeg)
        assertEquals("", ob.rolloverFrom)
        assertEquals(LocalDate.of(2026, 12, 5).toEpochDay(), spend(0, dec, 1).day)
    }
}
