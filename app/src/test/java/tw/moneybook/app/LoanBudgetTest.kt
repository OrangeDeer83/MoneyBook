package tw.moneybook.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 信貸還款的利息可以設定不算預算（使用者 12/17，草圖 ci-out/loan_budget.png ①）：Sub.loanBudget */
class LoanBudgetTest {
    private val start = LocalDate.of(2026, 12, 20).toEpochDay()

    private fun data(catMode: Int = 0, loanBudget: Int = 0): Pair<AppData, Sub> {
        val base = Defaults.create()
        val interest = Category(77, INTEREST_CAT, "img:cat_interest", 8, TxType.EXPENSE, null, 99, budgetMode = catMode)
        val loan = Account(88, "信貸", AccountType.LOAN.emoji, AccountType.LOAN, -1_137_802L, 9)
        val pay = base.accounts.first()
        val s = Sub(
            id = 500, bookId = base.currentBook.id, name = "信貸還款", amount = 11_291L, categoryId = 77L, accountId = pay.id,
            days = listOf(20), start = start, endMode = Sub.END_COUNT, endCount = 113, doneUntil = start - 1,
            loanAcc = 88L, loanPaid = 7, loanRate = 2460, loanDays = true, loanBudget = loanBudget,
        )
        return base.copy(categories = base.categories + interest, accounts = base.accounts + loan, subs = listOf(s), nextId = 1000) to s
    }

    /** 記下來的兩筆：本金轉帳本來就不算預算；利息照設定 */
    private fun record(d: AppData, s: Sub): AppData {
        val ts = d.subTxns(s, start, d.nextId, s.amount, true)
        return d.copy(txns = d.txns + ts, nextId = d.nextId + ts.size)
    }

    @Test
    fun defaultCountsInBudget() {
        val (d0, s) = data()
        val d = record(d0, s)
        val interest = d.txns.single { it.type == TxType.EXPENSE }
        assertEquals(0, interest.budgetOut)
        assertFalse(d.isOutOfBudget(interest))
        assertEquals(interest.amount, d.budgetSpent(d.txns))
        assertFalse(d.loanInterestOut(s))
    }

    @Test
    fun outOfBudgetMarksInterest() {
        val (d0, s) = data(loanBudget = 1)
        val d = record(d0, s)
        val interest = d.txns.single { it.type == TxType.EXPENSE }
        assertEquals(1, interest.budgetOut)
        assertTrue(d.isOutOfBudget(interest))
        // 不算預算，但支出照樣算
        assertEquals(0L, d.budgetSpent(d.txns))
        assertEquals(interest.amount, d.outOfBudgetSpent(d.txns))
        assertTrue(interest.amount > 0L)
        // 本金轉帳不是支出
        val tr = d.txns.single { it.type == TxType.TRANSFER }
        assertFalse(d.isOutOfBudget(tr))
        assertFalse(d.countsInBudget(tr))
        assertTrue(d.loanInterestOut(s))
    }

    @Test
    fun followsInterestCategoryWhenUnset() {
        // 利息分類本身是預算外，貸款沒設 → 跟著分類
        val (d0, s) = data(catMode = 1)
        assertTrue(d0.loanInterestOut(s))
        val d = record(d0, s)
        assertTrue(d.isOutOfBudget(d.txns.single { it.type == TxType.EXPENSE }))
        // 分類是預算外，但這筆貸款選「算預算」→ 存 2，記下來的利息算預算
        val (d1, s1) = data(catMode = 1, loanBudget = 2)
        assertFalse(d1.loanInterestOut(s1))
        val r1 = record(d1, s1)
        assertEquals(2, r1.txns.single { it.type == TxType.EXPENSE }.budgetOut)
        assertFalse(r1.isOutOfBudget(r1.txns.single { it.type == TxType.EXPENSE }))
    }

    @Test
    fun settingStoresDiffFromCategory() {
        val (d, _) = data()
        assertEquals(0, d.loanBudgetOf(77L, false))
        assertEquals(1, d.loanBudgetOf(77L, true))
        val (dOut, _) = data(catMode = 1)
        assertEquals(0, dOut.loanBudgetOf(77L, true))
        assertEquals(2, dOut.loanBudgetOf(77L, false))
        // 還沒選分類（存設定時才新增「利息」）：照找得到的利息分類
        assertEquals(0, dOut.loanBudgetOf(null, true))
        val (dNone, _) = data().let { (x, s) -> x.copy(categories = x.categories.filter { it.id != 77L }) to s }
        assertEquals(1, dNone.loanBudgetOf(null, true))
        assertEquals(0, dNone.loanBudgetOf(null, false))
    }

    @Test
    fun codecRoundTripAndOldData() {
        val (d, s) = data(loanBudget = 1)
        assertEquals(listOf(s), Codec.decode(Codec.encode(d)).subs)
        assertEquals(1, SubCodec.toJson(listOf(s)).getJSONObject(0).getInt("loanBudget"))
        // 舊資料沒有這個欄位 → 0（跟著分類）
        val old = SubCodec.toJson(listOf(s)).apply { getJSONObject(0).remove("loanBudget") }
        assertEquals(0, SubCodec.fromJson(old, s.bookId).single().loanBudget)
        // 亂七八糟的值 → 0
        val bad = SubCodec.toJson(listOf(s)).apply { getJSONObject(0).put("loanBudget", 9) }
        assertEquals(0, SubCodec.fromJson(bad, s.bookId).single().loanBudget)
        // 一般訂閱不存
        val plain = s.copy(loanAcc = null)
        assertFalse(SubCodec.toJson(listOf(plain)).getJSONObject(0).has("loanBudget"))
    }
}
