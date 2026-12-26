package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Test
import tw.moneybook.app.ui.ledgerEntries
import tw.moneybook.app.ui.reimbRecvsOf

/** 帳戶明細同一天的順序：由下往上讀，餘額一筆一筆加上去，最上面是最多的（和算餘額的順序剛好相反） */
class LedgerOrderTest {
    private val bank = Account(10, "銀行", AccountType.BANK.emoji, AccountType.BANK, 50_000L, 1)
    private val cash = Account(11, "現金", AccountType.CASH.emoji, AccountType.CASH, 0L, 0)
    private fun day(d: Int) = 20_000L + d

    /** 一筆待報銷的支出（記在現金），報銷款當天收進銀行 */
    private fun reimbExpense(id: Long, expDay: Int, amount: Long, payDay: Int, payTime: Int = -1): Txn {
        val t = Txn(id, 1L, TxType.EXPENSE, amount, null, 11L, null, day(expDay), "", emptyList(), reimb = 1, reimbAmount = amount)
        return t.withItems(listOf(ReimbItem("公司", amount, pays = listOf(ReimbPay(day(payDay), 10L, amount, payTime)))))
    }

    private fun data(vararg t: Txn) = Defaults.create().copy(accounts = listOf(cash, bank), txns = sortTxns(t.toList()))

    private fun rowBalance(d: AppData, e: tw.moneybook.app.ui.LedgerEntry): Long =
        d.runningBalances(10)[e.recv?.runKey ?: "t${e.txn!!.id}"]!!

    @Test
    fun sameDayReimbReceiptsReadBottomToTopWithGrowingBalance() {
        // 三個人的報銷款都在同一天收進銀行（沒有時間），支出的日期亂排
        fun one(id: Long, expDay: Int, amount: Long, who: String) = reimbExpense(id, expDay, amount, 20).let { t -> t.withItems(t.items.map { it.copy(who = who) }) }
        val d = data(one(1, 5, 100, "甲"), one(2, 9, 200, "乙"), one(3, 7, 300, "丙"))
        val rows = ledgerEntries(emptyList(), reimbRecvsOf(d.txns))
        // 算餘額是依記錄編號：編號 1 → 50,100、2 → 50,300、3 → 50,600；明細由上到下要是 3、2、1（餘額由大到小）
        assertEquals(listOf(50_600L, 50_300L, 50_100L), rows.map { rowBalance(d, it) })
        // 每一筆的餘額 − 它自己的金額 = 下面那一筆的餘額
        rows.zipWithNext().forEach { (up, down) -> assertEquals(rowBalance(d, down), rowBalance(d, up) - up.recvs.sumOf { it.pay.amount }) }
    }

    @Test
    fun oneReceiveOfManyBillsIsOneRow() {
        // 同一個人 18:30 一次還了 1、3、4 號三筆；中間夾著同一分鐘記的 2 號支出：三筆合併成一列，餘額還是接得起來
        val spend = Txn(2, 1L, TxType.EXPENSE, 50, null, 10L, null, day(20), "", emptyList(), time = 1110)
        val d = data(reimbExpense(1, 5, 100, 20, 1110), spend, reimbExpense(3, 7, 300, 20, 1110), reimbExpense(4, 8, 400, 20, 1110), reimbExpense(5, 8, 7, 20, 1111))
        val rows = ledgerEntries(listOf(spend), reimbRecvsOf(d.txns))
        assertEquals(listOf(listOf(5L), listOf(4L, 3L, 1L), emptyList()), rows.map { r -> r.recvs.map { it.t.id } })
        assertEquals(listOf(50_757L, 50_750L, 49_950L), rows.map { rowBalance(d, it) })
        assertEquals(d.balances()[10L], rowBalance(d, rows.first()))
    }

    @Test
    fun differentPersonTimeOrAccountIsAnotherReceive() {
        val base = reimbExpense(1, 5, 100, 20, 600)
        fun other(id: Long, f: (ReimbItem) -> ReimbItem) = reimbExpense(id, 5, 100, 20, 600).let { t -> t.withItems(t.items.map(f)) }
        val d = data(
            base, other(2) { it.copy(who = "Amy") }, other(3) { i -> i.copy(pays = i.pays.map { it.copy(time = 601) }) },
            other(4) { i -> i.copy(pays = i.pays.map { it.copy(accountId = 11L) }) }, other(5) { it.copy(who = " 公司 ") },
        )
        val rows = ledgerEntries(emptyList(), reimbRecvsOf(d.txns))
        assertEquals(setOf(setOf(1L, 5L), setOf(2L), setOf(3L), setOf(4L)), rows.map { r -> r.recvs.map { it.t.id }.toSet() }.toSet())
    }

    @Test
    fun removeWholeReceiveReopensEveryBill() {
        val two = reimbExpense(2, 6, 500, 20).let { t -> t.withItems(listOf(t.items[0].copy(pays = listOf(ReimbPay(day(20), 10L, 200), ReimbPay(day(21), 10L, 100), ReimbPay(day(20), 10L, 200))))) }
        val d = data(reimbExpense(1, 5, 100, 20), two)
        val after = d.withPaysRemoved(listOf(PayRef(1, 0, 0, false), PayRef(2, 0, 0, false), PayRef(2, 0, 2, false)))!!
        assertEquals(50_100L, after.balances()[10L])
        val m = after.txns.associateBy { it.id }
        assertEquals(listOf(0, 1), listOf(m[1L]!!.items[0].pays.size, m[2L]!!.items[0].pays.size))
        assertEquals(listOf(false, false), listOf(m[1L]!!.items[0].closed, m[2L]!!.items[0].closed))
        assertEquals(null, d.withPaysRemoved(listOf(PayRef(1, 0, 9, false), PayRef(99, 0, 0, true))))
    }

    @Test
    fun receiptsWithATimeFollowTheirTimeAndNoTimeComesLast() {
        // 1 號有收款時間 09:00（540 分）、2 號沒有時間：同一天，沒有時間的當成當天最後 → 在最上面（時間不同，不是同一次）
        val d = data(reimbExpense(1, 5, 100, 20, payTime = 540), reimbExpense(2, 5, 200, 20))
        val running = d.runningBalances(10)
        val rows = ledgerEntries(emptyList(), reimbRecvsOf(d.txns))
        assertEquals(listOf(2L, 1L), rows.map { it.recv!!.t.id })
        assertEquals(listOf(50_300L, 50_100L), rows.map { running["p${it.recv!!.t.id}_${it.recv!!.idx}"]!! })
    }

    @Test
    fun receiptComesAfterTheExpenseOfTheSameRecordOnTheSameDay() {
        // 同一天記的支出，銀行收到它的報銷款：收款排在比較上面（算餘額時收款在後）
        val t = reimbExpense(1, 20, 100, 20).copy(accountId = 10L)
        val d = data(t)
        val rows = ledgerEntries(listOf(t), reimbRecvsOf(d.txns))
        assertEquals(listOf(null, 1L), rows.map { it.txn?.id })
    }
}
