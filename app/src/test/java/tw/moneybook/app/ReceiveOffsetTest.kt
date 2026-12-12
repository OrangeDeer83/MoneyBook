package tw.moneybook.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收款時一起扣掉我欠他的、還款時一起扣掉他欠我的（使用者 12/12：不用先免除再收款；
 * 草圖 ci-out/receive_with_debt.png，使用者選：當成互相抵銷、預設不勾、還款頁也要）
 */
class ReceiveOffsetTest {
    private val bank = Account(10, "銀行", AccountType.BANK.emoji, AccountType.BANK, 50_000L, 1)

    private fun base(vararg txns: Txn): AppData {
        val b = Defaults.create()
        return b.copy(accounts = listOf(bank), txns = txns.toList().map { it.copy(bookId = b.currentBook.id) }.sortedByDescending { it.id }, nextId = 1000)
    }

    /** 我從銀行付了 amount，Hua 要還我 owed（報銷） */
    private fun claim(id: Long, day: Long, owed: Long, amount: Long = owed) =
        Txn(id, 1L, TxType.EXPENSE, amount, null, 10L, null, day, "", emptyList())
            .withItems(listOf(ReimbItem("Hua", owed)))

    /** Hua 幫我付了 amount（我欠她，台幣） */
    private fun debt(id: Long, day: Long, amount: Long) =
        Txn(id, 1L, TxType.EXPENSE, amount, null, null, null, day, "", emptyList(), debtItems = listOf(DebtItem("Hua", amount)))

    private fun AppData.r(id: Long) = txns.first { it.id == id }.items[0]
    private fun AppData.dt(id: Long) = txns.first { it.id == id }.debtItems[0]

    @Test
    fun spreadsOldestFirst() {
        assertArrayEquals(longArrayOf(300, 200, 0), spreadOldestFirst(listOf(300, 400, 100), 500))
        assertArrayEquals(longArrayOf(0, 0), spreadOldestFirst(listOf(300, 400), 0))
    }

    @Test
    fun receiveMinusWhatIOweOffsetsThenReceives() {
        // Hua 欠我蛋糕 $800；我欠 Hua 計程車 $300、午餐 $150；只勾計程車，Hua 轉給我 $500
        val d = base(claim(1, 100, 800), debt(2, 98, 300), debt(3, 96, 150))
        val bal = d.balances()[10]!!
        val x = d.withReceiveAndOffset(
            "Hua", listOf(ReimbReceipt(1, 0, 500, chase = true)), 10L, 200, 600,
            claimKeys = setOf(1L to 0), debtKeys = setOf(2L to 0),
        )!!
        assertTrue(x.r(1).closed)                                   // 蛋糕收齊：抵 300＋收 500
        assertEquals(listOf(300L, 500L), x.r(1).pays.map { it.amount })
        assertEquals(1000L, x.r(1).pays[0].offsetId)                 // 抵銷用一個編號
        assertEquals(0L, x.r(1).pays[1].offsetId)
        assertTrue(x.dt(2).done)                                     // 計程車用抵的還清
        assertFalse(x.dt(3).done)                                    // 午餐沒勾，照舊還欠
        assertEquals(150L, x.dt(3).remainingTwd)
        assertEquals(bal + 500L, x.balances()[10])                   // 帳戶只進實際收到的 $500
        assertEquals(1001L, x.nextId)
        // 刪掉那次抵銷：蛋糕剩收到的 $500（還在追 $300），計程車回到還欠
        val back = x.withOffsetRemoved(1000L)!!
        assertFalse(back.r(1).closed)
        assertEquals(300L, back.r(1).remaining)
        assertFalse(back.dt(2).done)
    }

    @Test
    fun receivedLessAfterOffsetStillChasesOrGivesUp() {
        val d = base(claim(1, 100, 800), debt(2, 98, 300))
        val keys = setOf(1L to 0)
        val chase = d.withReceiveAndOffset("Hua", listOf(ReimbReceipt(1, 0, 400, chase = true)), 10L, 200, 600, keys, setOf(2L to 0))!!
        assertFalse(chase.r(1).closed)
        assertEquals(100L, chase.r(1).remaining)
        val giveUp = d.withReceiveAndOffset("Hua", listOf(ReimbReceipt(1, 0, 400, chase = false)), 10L, 200, 600, keys, setOf(2L to 0))!!
        assertTrue(giveUp.r(1).closed)
        assertEquals(700L, giveUp.r(1).effective)
    }

    @Test
    fun owingMoreThanTheyOweOnlyOffsets() {
        // 我欠的 $1,000 比蛋糕 $800 多：只抵 $800、沒有收到錢，欠款還剩 $200
        val d = base(claim(1, 100, 800), debt(2, 98, 1000))
        val x = d.withReceiveAndOffset("Hua", emptyList(), 10L, 200, 600, setOf(1L to 0), setOf(2L to 0))!!
        assertTrue(x.r(1).closed)
        assertFalse(x.dt(2).done)
        assertEquals(200L, x.dt(2).remainingTwd)
        assertEquals(d.balances()[10], x.balances()[10])
    }

    @Test
    fun plainReceiveStillWorksAndNothingIsNull() {
        val d = base(claim(1, 100, 800))
        val x = d.withReceiveAndOffset("Hua", listOf(ReimbReceipt(1, 0, 800, chase = true)), 10L, 200, 600, emptySet(), emptySet())!!
        assertTrue(x.r(1).closed)
        assertEquals(d.nextId, x.nextId)                             // 沒有抵銷就不用編號
        assertNull(d.withReceiveAndOffset("Hua", emptyList(), 10L, 200, 600, emptySet(), emptySet()))
    }

    @Test
    fun repayMinusWhatTheyOweOffsetsThenRepays() {
        // 我欠計程車 $300、午餐 $150；Hua 欠我蛋糕 $200 → 先抵 $200（抵最舊的午餐 150、計程車 50），再從銀行還 $250
        val d = base(claim(1, 100, 200), debt(2, 98, 300), debt(3, 96, 150))
        val bal = d.balances()[10]!!
        val only = setOf(2L to 0, 3L to 0)
        val x = d.withRepayAndOffset(
            "Hua", listOf(DebtRepayPart("", 10L, 250, 0L, false, only)), 200, 600,
            claimKeys = setOf(1L to 0), debtKeys = only,
        )!!
        assertTrue(x.r(1).closed)
        assertTrue(x.dt(2).done)
        assertTrue(x.dt(3).done)
        assertEquals(bal - 250L, x.balances()[10])
        // 只抵不還
        val off = d.withRepayAndOffset("Hua", emptyList(), 200, 600, setOf(1L to 0), only)!!
        assertTrue(off.r(1).closed)
        assertEquals(250L, off.dt(2).remainingTwd + off.dt(3).remainingTwd)
        assertNull(d.withRepayAndOffset("Hua", emptyList(), 200, 600, emptySet(), emptySet()))
    }
}
