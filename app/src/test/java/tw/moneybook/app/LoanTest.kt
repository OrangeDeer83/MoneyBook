package tw.moneybook.app

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 貸款每月還款（使用者 12/8，草圖 ci-out/loan_inst.png ②～④）：利率、拆本金利息、記成的記錄、摘要、存檔 */
class LoanTest {
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private val start = day(2026, 12, 10)

    /** 借 50 萬、3.5%、60 期，已繳 12 期，還欠 406,863；每期 9,096 從第一個帳戶扣 */
    private fun data(owe: Long = 406_863L, rate: Int = 3500): Pair<AppData, Sub> {
        val base = Defaults.create()
        val loan = Account(88, "信貸", AccountType.LOAN.emoji, AccountType.LOAN, -owe, 9)
        val pay = base.accounts.first()
        val s = Sub(
            id = 500, bookId = base.currentBook.id, name = "信貸還款", amount = 9096L, categoryId = 77L, accountId = pay.id,
            days = listOf(10), start = start, endMode = Sub.END_COUNT, endCount = 48, doneUntil = start - 1,
            loanAcc = 88L, loanPaid = 12, loanRate = rate,
        )
        return base.copy(accounts = base.accounts + loan, subs = listOf(s), nextId = 1000) to s
    }

    @Test
    fun rateTextRoundTrip() {
        assertEquals(3500, parseLoanRate("3.5"))
        assertEquals(2875, parseLoanRate("2.875%"))
        assertEquals(0, parseLoanRate(" "))
        assertNull(parseLoanRate("abc"))
        assertNull(parseLoanRate("120"))
        assertEquals("3.5", loanRateText(3500))
        assertEquals("2.875", loanRateText(2875))
        assertEquals("3", loanRateText(3000))
        assertEquals(1187L, loanInterest(406_863L, 3500))
        assertEquals(0L, loanInterest(406_863L, 0))
    }

    @Test
    fun splitAndRecordTwoTxns() {
        val (d, s) = data()
        val sp = d.loanSplit(s, start)
        assertEquals(LoanSplit(7909L, 1187L, 13, 60, 406_863L), sp)
        assertEquals("第 13/60 期", sp.periodText())
        val ts = d.subTxns(s, start, 1000L, 9096L, true)
        assertEquals(2, ts.size)
        val tr = ts[0]
        assertEquals(TxType.TRANSFER, tr.type)
        assertEquals(7909L, tr.amount)
        assertEquals(s.accountId, tr.accountId)
        assertEquals(88L, tr.toAccountId)
        assertEquals(1000L, tr.id)
        assertTrue(Sub.TAG in tr.tags)
        val it = ts[1]
        assertEquals(TxType.EXPENSE, it.type)
        assertEquals(1187L, it.amount)
        assertEquals(77L, it.categoryId)
        assertEquals(1001L, it.id)
        assertEquals("信貸 第 13/60 期 利息", it.note)
        // 記好以後：欠款少了本金，下一期照新的欠款算利息
        val d2 = d.copy(txns = ts, subs = listOf(s.markDone(start)))
        val next = day(2027, 1, 10)
        assertEquals(-(406_863L - 7909L), d2.balances()[88L])
        assertEquals(LoanSplit(7932L, 1164L, 14, 60, 398_954L), d2.loanSplit(s, next))
        // 已經記了：可能已經記過那筆是自己記的才算，訂閱記的有 #訂閱 不算
        assertNull(d2.subHad(s, next))
    }

    /** 使用者 12/9：好幾期都還沒記時每期拆得一樣；後面那期要照「前面那期記完以後」的欠款算 */
    @Test
    fun unrecordedEarlierPeriodsCount() {
        val (d, s) = data()
        val next = day(2027, 1, 10)
        // 12/10 還沒記：1/10 這一期跟記完 12/10 以後一樣（欠款少 7,909，利息 1,164、本金 7,932）
        assertEquals(LoanSplit(7932L, 1164L, 14, 60, 398_954L), d.loanSplit(s, next))
        // 12/10 略過（沒還）：1/10 照原本的欠款算
        val skipped = s.markDone(start)
        assertEquals(LoanSplit(7909L, 1187L, 14, 60, 406_863L), d.copy(subs = listOf(skipped)).loanSplit(skipped, next))
    }

    @Test
    fun lastPeriodNoRateAndNoBalance() {
        // 最後一期：還欠的比本金少，只還還欠的
        val (d, s) = data(owe = 5000L)
        val sp = d.loanSplit(s, start)
        assertEquals(15L, sp.interest)
        assertEquals(5000L, sp.principal)
        // 沒填年利率：整筆都當還本金，只記一筆轉帳
        val (d0, s0) = data(rate = 0)
        assertEquals(LoanSplit(9096L, 0L, 13, 60, 406_863L), d0.loanSplit(s0, start))
        assertEquals(1, d0.subTxns(s0, start, 1000L, 9096L, true).size)
        // 還沒填欠款（帳戶是 0）：利息算不出來，整筆當本金
        val (dz, sz) = data(owe = 0L)
        assertEquals(LoanSplit(9096L, 0L, 13, 60, 0L), dz.loanSplit(sz, start))
    }

    @Test
    fun infoAndHadAndPlanOf() {
        val (d, s) = data()
        val info = d.loanInfo(s, day(2026, 12, 8))
        assertEquals(start, info.next)
        assertEquals(48, info.left)
        assertEquals(12, info.paid)
        assertEquals(day(2030, 11, 10), info.lastDay)
        assertEquals(s, d.loanPlanOf(88L))
        assertNull(d.loanPlanOf(1L))
        // 自己記了一筆轉到貸款帳戶的（金額不同也算）：提醒問「已經記過了」
        val mine = Txn(900, s.bookId, TxType.TRANSFER, 9096L, null, s.accountId, 88L, start + 1, "", emptyList())
        assertEquals(900L, d.copy(txns = listOf(mine)).subHad(s, start)?.id)
        // 都繳完了
        val done = s.copy(doneUntil = day(2030, 11, 10))
        val fin = d.loanInfo(done, day(2031, 1, 1))
        assertNull(fin.next)
        assertEquals(0, fin.left)
        assertEquals(60, fin.paid)
    }

    @Test
    fun codecKeepsLoanFieldsAndOldDataIsNotLoan() {
        val (d, s) = data()
        val back = Codec.decode(Codec.encode(d))
        assertEquals(listOf(s), back.subs)
        val plain = s.copy(loanAcc = null, loanPaid = 0, loanRate = 0)
        assertTrue(!SubCodec.toJson(listOf(plain)).getJSONObject(0).has("loanAcc"))
        assertTrue(!Codec.decode(Codec.encode(d.copy(subs = listOf(plain)))).subs.single().isLoan)
    }
}
