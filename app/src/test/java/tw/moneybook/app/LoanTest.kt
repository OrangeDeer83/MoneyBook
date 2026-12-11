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
        val done = s.markDone(start) // App 按「記」時同時標成已記（還沒標的期數會當作預計要還，見 unrecordedEarlierPeriodsCount）
        val d2 = d.copy(txns = ts, subs = listOf(done))
        val next = day(2027, 1, 10)
        assertEquals(-(406_863L - 7909L), d2.balances()[88L])
        assertEquals(LoanSplit(7932L, 1164L, 14, 60, 398_954L), d2.loanSplit(done, next))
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

    /** 還欠 20 萬、3.6%、總共 36 期已繳 12 期（還剩 24 期）；method 本息／本金平均攤還 */
    private fun data2(method: Int): Pair<AppData, Sub> {
        val (d, s0) = data(owe = 200_000L, rate = 3600)
        val s = s0.copy(amount = if (method == LOAN_EQ_PRIN) 0L else 8649L, endCount = 24, loanMethod = method)
        return d.copy(subs = listOf(s)) to s
    }

    /** 使用者 12/12：利息照實際天數算。信貸 17 號扣、還欠 1,138,000、2.46%，第 8 期（11/17～12/17 共 30 天）銀行是本金 8,990＋利息 2,301 */
    @Test
    fun interestByActualDays() {
        assertEquals(2301L, loanInterest(1_138_000L, 2460, 30))
        assertEquals(2333L, loanInterest(1_138_000L, 2460)) // 每個月一樣（÷ 12）：使用者手機上看到的 8,958＋2,333
        assertEquals(0L, loanInterest(1_138_000L, 0, 30))
        val (d0, s0) = data(owe = 1_138_000L, rate = 2460)
        val dec17 = day(2026, 12, 17)
        val s = s0.copy(amount = 11_291L, days = listOf(17), start = dec17, endCount = 113, loanPaid = 7, doneUntil = dec17 - 1, loanDays = true)
        val d = d0.copy(subs = listOf(s))
        assertEquals(LoanSplit(8990L, 2301L, 8, 120, 1_138_000L, 30), d.loanSplit(s, dec17))
        assertEquals(LoanSplit(8958L, 2333L, 8, 120, 1_138_000L), d.loanSplit(s.copy(loanDays = false), dec17))
        // 每期天數：第一期往前推一個月；12/17～1/17 是 31 天、2/17～3/17 是 28 天
        assertEquals(30, s.loanDaysOf(dec17))
        assertEquals(31, s.loanDaysOf(day(2027, 1, 17)))
        assertEquals(28, s.loanDaysOf(day(2027, 3, 17)))
        val rows = d.loanSchedule(s)
        assertEquals(113, rows.size)
        assertEquals(listOf(30, 31, 31, 28), rows.take(4).map { it.split.days })
        // 本息平均攤還：每期合計一樣，利息隨天數上下，本金跟著上下；第 9 期照第 8 期還完的欠款算
        assertEquals(LoanSplit(8932L, 2359L, 9, 120, 1_129_010L, 31), rows[1].split)
        assertTrue(rows.dropLast(1).all { it.split.pay == 11_291L })
        assertEquals(0L, rows.last().split.owe - rows.last().split.principal) // 最後一期還完
        // 每月月底扣：3/31 往前推是 2/28（31 天）、4/30 是 30 天
        val me = s.copy(days = listOf(Sub.MONTH_END), start = day(2027, 3, 31))
        assertEquals(31, me.loanDaysOf(day(2027, 3, 31)))
        assertEquals(30, me.loanDaysOf(day(2027, 4, 30)))
        // 存得回來；舊的貸款設定沒有這個欄位＝每個月一樣
        assertEquals(listOf(s), Codec.decode(Codec.encode(d)).subs)
        val old = SubCodec.toJson(listOf(s)).apply { getJSONObject(0).remove("loanDays") }
        assertTrue(!SubCodec.fromJson(old, s.bookId).single().loanDays)
    }

    /** 使用者 12/9：選還款方式、App 算每期金額、每期明細 */
    @Test
    fun methodsAndSchedule() {
        assertEquals(8649L, loanPmt(200_000L, 3600, 24))
        assertEquals(8334L, loanPmt(200_000L, 0, 24))
        assertEquals(0L, loanPmt(0L, 3600, 24))
        // 本息平均攤還：每期 8,649，利息越來越少、本金越來越多，最後一期把剩下的還完
        val (d, s) = data2(LOAN_EQ_PAY)
        val rows = d.loanSchedule(s)
        assertEquals(24, rows.size)
        assertEquals(LoanSplit(8049L, 600L, 13, 36, 200_000L), rows[0].split)
        assertEquals(LoanSplit(8073L, 576L, 14, 36, 191_951L), rows[1].split)
        assertEquals(LoanSplit(8632L, 26L, 36, 36, 8632L), rows[23].split)
        assertEquals(7585L, rows.sumOf { it.split.interest })
        assertEquals(start, rows[0].day)
        assertEquals(day(2027, 1, 10), rows[1].day)
        // 首頁提醒的那一期跟明細一樣
        assertEquals(rows[1].split, d.loanSplit(s, day(2027, 1, 10)))
        // 本金平均攤還：每期本金一樣，利息越來越少，每期要繳的越來越少
        val (d2, s2) = data2(LOAN_EQ_PRIN)
        val rows2 = d2.loanSchedule(s2)
        assertEquals(LoanSplit(8333L, 600L, 13, 36, 200_000L), rows2[0].split)
        assertEquals(LoanSplit(8333L, 575L, 14, 36, 191_667L), rows2[1].split)
        assertEquals(LoanSplit(8341L, 25L, 36, 36, 8341L), rows2[23].split) // 零頭留到最後一期
        assertTrue(rows2.dropLast(1).all { it.split.principal == 8333L }) // 每期本金都一樣，不會 8,333、8,334 跳來跳去
        assertEquals(7500L, rows2.sumOf { it.split.interest })
        assertEquals(8933L, rows2[0].split.pay)
        // 記了第 13 期以後，明細從第 14 期開始，照記完的欠款算
        val ts = d2.subTxns(s2, start, 1000L, 0L, true)
        assertEquals(listOf(8333L, 600L), ts.map { it.amount })
        val done = s2.markDone(start)
        val rows3 = d2.copy(txns = ts, subs = listOf(done)).loanSchedule(done)
        assertEquals(23, rows3.size)
        assertEquals(rows2[1].split, rows3[0].split)
        // 本金平均攤還還沒填欠款：算不出來，本金和利息都是 0
        val (d0, s0) = data(owe = 0L)
        val p0 = s0.copy(loanMethod = LOAN_EQ_PRIN)
        assertEquals(LoanSplit(0L, 0L, 13, 60, 0L), d0.loanSplit(p0, start))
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
        // 還款方式：存得回來；舊的貸款設定沒有這個欄位＝本息平均攤還
        val prin = s.copy(loanMethod = LOAN_EQ_PRIN)
        assertEquals(listOf(prin), Codec.decode(Codec.encode(d.copy(subs = listOf(prin)))).subs)
        val old = SubCodec.toJson(listOf(prin)).apply { getJSONObject(0).remove("loanMethod") }
        assertEquals(LOAN_EQ_PAY, SubCodec.fromJson(old, s.bookId).single().loanMethod)
    }
}
