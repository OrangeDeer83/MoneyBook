package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 刪掉報銷收款（使用者 12/12：收款時選「不追了」結案，記錯數字把那筆收款刪掉，
 * 那一項還是「已結案」、沒有任何收款紀錄，記一筆改不了金額、按前往也找不到紀錄）
 */
class ReimbPayDeleteTest {
    private val bank = Account(10, "銀行", AccountType.BANK.emoji, AccountType.BANK, 50_000L, 1)

    private fun base(vararg txns: Txn): AppData {
        val b = Defaults.create()
        return b.copy(accounts = listOf(bank), txns = txns.toList().map { it.copy(bookId = b.currentBook.id) }.sortedByDescending { it.id }, nextId = 1000)
    }

    /** 我付了 1,000，Amy 要還我 owed；收過 received 這幾筆，closed＝已結案 */
    private fun claim(id: Long, owed: Long, vararg received: Long, closed: Boolean = false) =
        Txn(id, 1L, TxType.EXPENSE, 1_000, null, 10L, null, 100, "", emptyList())
            .withItems(listOf(ReimbItem("Amy", owed, received.map { ReimbPay(101, 10L, it) }, closed)))

    private fun AppData.item(id: Long) = txns.first { it.id == id }.items[0]

    @Test
    fun deletingTheReceiptOfNotChasingReopens() {
        // 欠 1,000 只收到 800、選「不追了」→ 刪掉那 800：回到還沒收，可以改金額、重新收
        val d = base(claim(1, 1_000, 800, closed = true))
        val x = d.withReimbPays(1, 0, deleting = true) { it.drop(1) }
        assertFalse(x.item(1).closed)
        assertTrue(x.item(1).pays.isEmpty())
        assertEquals(1_000L, x.item(1).remaining)
        assertEquals(1, x.txns.first { it.id == 1L }.reimb)        // 不是「全部結案」
    }

    @Test
    fun deletingOneOfSeveralReceiptsAlsoReopens() {
        // 先收 300、再收 500 時選不追了 → 刪掉任何一筆都回到還在追（要再結案就重新收或免除）
        val d = base(claim(1, 1_000, 300, 500, closed = true))
        val x = d.withReimbPays(1, 0, deleting = true) { it.dropLast(1) }
        assertFalse(x.item(1).closed)
        assertEquals(700L, x.item(1).remaining)
    }

    @Test
    fun fullyReceivedThenDeleteReopensAsBefore() {
        val d = base(claim(1, 1_000, 1_000, closed = true))
        val x = d.withReimbPays(1, 0, deleting = true) { emptyList() }
        assertFalse(x.item(1).closed)
        assertEquals(1_000L, x.item(1).remaining)
    }

    @Test
    fun waivedStaysClosedUntilTheWaiveIsDeleted() {
        // 收了 300、剩下的免除 → 刪掉 300 那筆：免除的紀錄還在，照樣結案；刪掉免除才回到還沒收
        val w = base(claim(1, 1_000, 300)).withWaive("Amy", true, listOf(reimbKey(1, 0)), 200, 600)!!
        val x = w.withReimbPays(1, 0, deleting = true) { emptyList() }
        assertTrue(x.item(1).closed)
        val back = x.withWaiveRemoved(x.waives.single().id)!!
        assertFalse(back.item(1).closed)
        assertEquals(1_000L, back.item(1).remaining)
    }

    @Test
    fun editingAReceiptKeepsNotChasing() {
        // 修改收款（不是刪除）：還是不追了
        val d = base(claim(1, 1_000, 800, closed = true))
        val x = d.withReimbPays(1, 0, deleting = false) { listOf(it[0].copy(amount = 700)) }
        assertTrue(x.item(1).closed)
        assertEquals(700L, x.item(1).received)
    }

    @Test
    fun stuckDataFromOldVersionIsReopened() {
        // 舊版刪掉收款留下來的：結案、沒有任何收款、也不是免除或分帳結清的 → 打開 App 時恢復成還沒收
        val stuck = claim(1, 1_000, closed = true)
        val waived = claim(2, 500)
        val ok = claim(3, 1_000, 800, closed = true)                // 不追了，收款還在：不動
        val d = base(stuck, waived, ok).withWaive("Amy", true, listOf(reimbKey(2, 0)), 200, 600)!!
        val x = d.withStuckReimbReopened()
        assertFalse(x.item(1).closed)
        assertEquals(1_000L, x.item(1).remaining)
        assertTrue(x.item(2).closed)                                 // 免除的整項沒收到，照樣結案
        assertTrue(x.item(3).closed)
        // 沒有卡住的：原封不動（不用重新存）
        assertSame(x, x.withStuckReimbReopened())
    }
}
