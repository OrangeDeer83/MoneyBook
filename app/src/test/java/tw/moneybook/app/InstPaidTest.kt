package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** 已經繳了幾期的分期：只記剩下的那幾期（使用者 12/8，草圖 ci-out/loan_inst.png ①） */
class InstPaidTest {
    @Test
    fun noPaidKeepsRemainderInFirstPeriod() {
        val a = instAmounts(1050, 24)
        assertEquals(24, a.size)
        assertEquals(61L, a.first())
        assertEquals(43L, a[1])
        assertEquals(1050L, a.sum())
    }

    @Test
    fun paidPeriodsAreSkipped() {
        // 12 期已繳 5 期：只記第 6～12 期，每期 1,000
        assertEquals(List(7) { 1000L }, instAmounts(12000, 12, 5))
        // 有零頭：零頭在第 1 期，已經繳掉了，剩下的都是 base
        assertEquals(List(23) { 43L }, instAmounts(1050, 24, 1))
        // 只剩最後一期
        assertEquals(listOf(1000L), instAmounts(12000, 12, 11))
        // 超過範圍的 paid 收斂：至少留一期
        assertEquals(listOf(1000L), instAmounts(12000, 12, 99))
        assertEquals(instAmounts(12000, 12), instAmounts(12000, 12, -3))
        // 不分期
        assertEquals(listOf(500L), instAmounts(500, 1, 3))
    }

    @Test
    fun paidText() {
        assertEquals("第 6～12 期，每期 \$1,000", instPaidText(12000, 12, 5))
        assertEquals("第 12 期 \$1,000", instPaidText(12000, 12, 11))
        assertEquals(instSplitText(1050, 24), instPaidText(1050, 24, 0))
    }
}
