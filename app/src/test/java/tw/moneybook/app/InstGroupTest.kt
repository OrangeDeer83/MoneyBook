package tw.moneybook.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 分期整組處理（使用者 12/12，草圖 ci-out/inst_manage.png）：推回總額、剩下的期數、提前結清那筆、存檔 */
class InstGroupTest {
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()

    /** $total 分 n 期已繳 paid 期，第 paid+1 期在 start，之後每月一筆（跟記一筆一樣拆：零頭在第 1 期） */
    private fun group(total: Long, n: Int, paid: Int, start: Long, group: Long = 100L): List<Txn> {
        val amounts = instAmounts(total, n, paid)
        return (paid until n).map { i ->
            Txn(
                id = group + i - paid, bookId = 1L, type = TxType.EXPENSE, amount = amounts[i - paid], categoryId = 5L, accountId = 2L,
                toAccountId = null, day = LocalDate.ofEpochDay(start).plusMonths((i - paid).toLong()).toEpochDay(), note = "冰箱", tags = emptyList(),
                instGroup = group, instIndex = i + 1, instTotal = n, fee = if (i == 0) 30L else 0L, shop = "家電行",
            )
        }
    }

    @Test
    fun textAndTotal() {
        val g = group(14_808L, 12, 5, day(2026, 12, 11))
        assertEquals("分期 6/12", g[0].instText())
        assertEquals("分期 9～12/12", g[3].copy(instTo = 12).instText())
        assertEquals(1234L, instPerAmount(g))
        // 已繳 5 期：記了 7 筆 × 1,234，加回 5 期 × 1,234
        assertEquals(14_808L, instTotalAmount(g))
        // 記了第 1 期：全部加起來（零頭在第 1 期）
        val all = group(1_050L, 24, 0, day(2026, 12, 11))
        assertEquals(61L, all[0].amount)
        assertEquals(1_050L, instTotalAmount(all))
        // 已繳過第 1 期、總額有零頭：零頭推不回來（畫面寫跟帳單不一樣可以改）
        assertEquals(1_032L, instTotalAmount(group(1_050L, 24, 3, day(2026, 12, 11))))
        assertEquals(0L, instTotalAmount(emptyList()))
    }

    /** 使用者 12/12：已繳 5 期、第 6 期另外改過金額，推回已繳的期數不能拿第 6 期當每期金額（以前會算成 $10,398） */
    @Test
    fun perAmountIgnoresEditedPeriod() {
        val g = group(10_000L, 12, 5, day(2026, 12, 11))
        assertEquals(833L, g[0].amount)
        val edited = listOf(g[0].copy(amount = 900L)) + g.drop(1)
        // 出現最多次的金額才是每期金額
        assertEquals(833L, instPerAmount(edited))
        // 900 + 833 × 6 + 已繳 5 期 × 833（第 1 期的 4 元零頭推不回來）
        assertEquals(10_063L, instTotalAmount(edited))
        // 改的是最後一期也一樣
        val last = g.dropLast(1) + g.last().copy(amount = 700L)
        assertEquals(833L, instPerAmount(last))
        // 一樣多次時用前面那期
        assertEquals(500L, instPerAmount(listOf(g[5].copy(amount = 500L), g[6].copy(amount = 600L))))
    }

    @Test
    fun remainingPeriods() {
        // 第 6 期 12/11、第 7 期 1/11、第 8 期 2/11、第 9 期 3/11…；今天 2/20：還沒到的第一期是第 9 期
        val g = group(14_808L, 12, 5, day(2026, 12, 11))
        val today = day(2027, 2, 20)
        assertEquals(9, instDefaultStart(g, today)?.instIndex)
        assertEquals(listOf(9, 10, 11, 12), instFrom(g, 9).map { it.instIndex })
        assertEquals(4_936L, instFrom(g, 9).sumOf { it.amount })
        // 都過了：最後一期
        assertEquals(12, instDefaultStart(g, day(2028, 1, 1))?.instIndex)
        assertNull(instDefaultStart(emptyList(), today))
        // 提前結清那筆：還在同一組，代表第 9～12 期，手續費、入帳月份、報銷都不帶
        val base = g.first { it.instIndex == 9 }.copy(billMonth = 202703)
        val s = instSettleTxn(base, 999L, 9, 4_900L, today)
        assertEquals(999L, s.id)
        assertEquals(100L, s.instGroup)
        assertEquals(9, s.instIndex)
        assertEquals(12, s.instTo)
        assertEquals(4_900L, s.amount)
        assertEquals(today, s.day)
        assertEquals(0, s.billMonth)
        assertEquals(0L, s.fee)
        assertEquals("冰箱 提前結清（第 9～12 期）", s.note)
        assertEquals(5L, s.categoryId)
        assertEquals("家電行", s.shop)
        // 結清那筆不能再當「從哪一期開始」，但從前面的期數開始時會一起算進去
        val after = g.filter { it.instIndex < 9 } + s
        assertEquals(listOf(6, 7, 8), instStarts(after).map { it.instIndex })
        assertEquals(listOf(8, 9), instFrom(after, 8).map { it.instIndex })
        assertTrue(instFrom(after, 8).any { it.instTo == 12 })
    }

    @Test
    fun groupOrderAndCodec() {
        val g = group(14_808L, 12, 5, day(2026, 12, 11))
        val other = group(600L, 3, 0, day(2026, 12, 1), group = 500L)
        val s = instSettleTxn(g[3], 900L, 9, 4_936L, day(2027, 2, 20))
        val d = Defaults.create().let { it.copy(txns = (g.take(3) + s + other).reversed(), nextId = 1000L) }
        assertEquals(listOf(6, 7, 8, 9), d.instGroupTxns(100L).map { it.instIndex })
        assertEquals(3, d.instGroupTxns(500L).size)
        // instTo 存得回來；舊資料沒有這個欄位＝0（一般的一期），一般的一期不寫這個欄位
        val back = Codec.decode(Codec.encode(d))
        assertEquals(12, back.txns.first { it.id == 900L }.instTo)
        assertEquals(0, back.txns.first { it.id == g[0].id }.instTo)
        assertTrue(!Codec.encode(d.copy(txns = g)).contains("\"instTo\""))
    }
}
