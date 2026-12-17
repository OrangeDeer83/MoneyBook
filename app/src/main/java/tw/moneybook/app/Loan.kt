package tw.moneybook.app

import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth

/*
 * 貸款每月還款（使用者 12/8 問已經繳了幾期的信貸怎麼記；草圖 ci-out/loan_inst.png ②～④，使用者選：
 * 填年利率 App 自己算利息、設定放在貸款帳戶頁＋固定扣款清單都有）。
 * 用訂閱（Sub）存：loanAcc 不是 null 就是貸款還款；到了還款日首頁提醒，按「記」記成
 * 「轉帳到貸款帳戶（還本金，不算支出）」＋「利息（支出）」兩筆。
 */

val Sub.isLoan: Boolean get() = loanAcc != null

/** 貸款總共幾期（設定時已經繳的＋設定時還剩的） */
val Sub.loanTotal: Int get() = loanPaid + endCount

/** day 這一次是第幾期（從 1 數）：設定前已經繳的＋從開始那天數到 day 是第幾次 */
fun Sub.loanIndex(day: Long): Int = loanPaid + dates(day).size

/**
 * 一期的利息（四捨五入）；rate 是年利率 × 1000。
 * days 是 null：還欠的本金 × 年利率 ÷ 12（每個月一樣）；
 * 有 days：還欠的本金 × 年利率 × 這期天數 ÷ 365（照實際天數，大部分銀行這樣算；使用者 12/12 的信貸第 8 期 30 天 2,301 對得上）
 */
fun loanInterest(owe: Long, rate: Int, days: Int? = null): Long =
    if (rate <= 0 || owe <= 0L) 0L
    else if (days != null) Math.round(owe.toDouble() * rate / 100_000.0 * days / 365.0)
    else Math.round(owe.toDouble() * rate / 100_000.0 / 12.0)

/** 這一期：本金、利息、第幾期、總共幾期、還款前還欠多少（正數）、照幾天算利息（0＝每個月一樣） */
data class LoanSplit(val principal: Long, val interest: Long, val index: Int, val total: Int, val owe: Long, val days: Int = 0)

/** day 這一期有幾天：上一期扣款日到 day；第一期（start）往前推一個月（照每月幾號，31 號遇到小月是月底） */
fun Sub.loanDaysOf(day: Long): Int {
    val prev = dates(day - 1).lastOrNull() ?: run {
        val ym = YearMonth.from(LocalDate.ofEpochDay(day)).minusMonths(every.coerceAtLeast(1).toLong())
        val dm = days.firstOrNull() ?: LocalDate.ofEpochDay(day).dayOfMonth
        (if (dm >= Sub.MONTH_END) ym.atEndOfMonth() else ym.atDay(dm.coerceIn(1, ym.lengthOfMonth()))).toEpochDay()
    }
    return (day - prev).toInt().coerceAtLeast(1)
}

/** 還款前（前一天結束時）貸款帳戶照記錄還欠多少，正數；帳戶不見了或沒有欠款是 0（還沒記的期數不算，見 [loanSplit]） */
fun AppData.loanOwe(s: Sub, day: Long): Long = s.loanAcc?.let { loanOweAcc(it, day) } ?: 0L

/** 貸款帳戶 day 那天還款前（前一天結束時）還欠多少，正數 */
fun AppData.loanOweAcc(accId: Long, day: Long): Long =
    if (accMap[accId] == null) 0L else (-balanceAt(accId, day - 1, 1440)).coerceAtLeast(0L)

/** 還款方式（使用者 12/9，草圖 ci-out/loan_method.png）：本息平均攤還（每期金額一樣）、本金平均攤還（每期本金一樣） */
const val LOAN_EQ_PAY = 0
const val LOAN_EQ_PRIN = 1

fun loanMethodText(m: Int): String = if (m == LOAN_EQ_PRIN) "本金平均攤還" else "本息平均攤還"

/** 本息平均攤還每期要還多少：還欠 owe、年利率 rate（× 1000）、還剩 n 期；沒有利率就平均分（無條件進位） */
fun loanPmt(owe: Long, rate: Int, n: Int): Long {
    if (owe <= 0L || n <= 0) return 0L
    if (rate <= 0) return (owe + n - 1) / n
    val r = rate / 100_000.0 / 12.0
    return Math.round(owe * r / (1.0 - Math.pow(1.0 + r, -n.toDouble())))
}

/**
 * 欠 owe、第 index 期（總共 total 期）怎麼拆；prin：本金平均攤還每期固定的本金（null＝照這期還欠的 ÷ 還剩幾期）。
 * 本金平均攤還每期都重新除會因為四捨五入 8,333、8,334 跳來跳去，所以一次算好的每期本金都一樣，零頭留到最後一期（跟銀行一樣）
 */
private fun Sub.splitAt(owe: Long, index: Int, prin: Long? = null, days: Int? = null): LoanSplit {
    val total = loanTotal
    if (owe <= 0L) {
        // 還沒填目前欠多少：本息平均攤還整筆都當本金；本金平均攤還算不出來
        return LoanSplit(if (loanMethod == LOAN_EQ_PRIN) 0L else amount, 0L, index, total, 0L)
    }
    val rawInterest = loanInterest(owe, loanRate, days)
    val interest = if (loanMethod == LOAN_EQ_PRIN) rawInterest else rawInterest.coerceAtMost(amount)
    val principal = when {
        index >= total -> owe // 最後一期：把剩下的還完
        loanMethod == LOAN_EQ_PRIN -> (prin ?: Math.round(owe.toDouble() / (total - index + 1))).coerceAtMost(owe)
        else -> (amount - interest).coerceAtMost(owe)
    }
    return LoanSplit(principal, interest, index, total, owe, days ?: 0)
}

/** 一期：哪天、怎麼拆 */
data class LoanRow(val day: Long, val split: LoanSplit)

/**
 * 依序算 days（由早到晚，要是還沒記的期數）每期怎麼拆：欠款照記錄（[loanOweAcc]），再扣掉前面還沒記的期數預計要還的本金
 * （使用者 12/9：好幾期還沒記時每期拆得一樣）。貸款帳戶最後一筆記錄以後欠款不會變，就不用每期重算餘額。
 */
private fun AppData.loanWalk(s: Sub, days: List<Long>): List<LoanRow> {
    val acc = s.loanAcc ?: return days.map { LoanRow(it, s.splitAt(0L, s.loanIndex(it))) }
    val lastTouch = txns.filter { it.accountId == acc || it.toAccountId == acc }.maxOfOrNull { it.day } ?: Long.MIN_VALUE
    var pending = 0L
    var base = 0L
    var settled = false // 已經算到最後一筆記錄以後：欠款不會再變
    var prin: Long? = null // 本金平均攤還：第一期（還沒記的最早那期）算好的每期本金，之後每期都用這個
    val out = ArrayList<LoanRow>(days.size)
    for (dd in days) {
        if (!settled) { base = loanOweAcc(acc, dd); settled = dd - 1 >= lastTouch }
        val owe = (base - pending).coerceAtLeast(0L)
        val sp = s.splitAt(owe, s.loanIndex(dd), prin, if (s.loanDays) s.loanDaysOf(dd) else null)
        if (prin == null && s.loanMethod == LOAN_EQ_PRIN && owe > 0L && sp.index < sp.total) prin = sp.principal
        out.add(LoanRow(dd, sp))
        pending += sp.principal
    }
    return out
}

/**
 * day 這一期怎麼拆：利息照還款前還欠的本金算（欠款用「更新餘額」改過也跟著變；前面還沒記的期數當作照預計還了），
 * 本息平均攤還的本金＝每期金額－利息，本金平均攤還的本金＝還欠的 ÷ 還剩幾期；最後一期把剩下的還完。
 * 欠款是 0（還沒填目前欠多少）時本息平均攤還整筆都當本金。
 */
fun AppData.loanSplit(s: Sub, day: Long): LoanSplit {
    val before = s.dates(day - 1).filter { !s.isDone(it) }
    return loanWalk(s, before + day).last().split
}

/** 還沒記的每一期（由早到晚，到最後一期）：設定頁和帳戶頁的「每期明細」 */
fun AppData.loanSchedule(s: Sub): List<LoanRow> =
    loanWalk(s, s.dates(s.start + 31L * (s.endCount + 1)).filter { !s.isDone(it) })

/** 這一期一共要繳多少（本金＋利息） */
val LoanSplit.pay: Long get() = principal + interest

/** 「第 13/60 期」 */
fun LoanSplit.periodText(): String = "第 $index/$total 期"

/** 這筆貸款的利息算不算預算外（[Sub.loanBudget] 沒設就看利息分類） */
fun AppData.loanInterestOut(s: Sub): Boolean = when (s.loanBudget) {
    1 -> true
    2 -> false
    else -> categoryOutOfBudget(s.categoryId ?: interestCatId())
}

/** 設定頁選了「不算預算」（out）要存的值：和利息分類一樣就存 0（跟著分類） */
fun AppData.loanBudgetOf(catId: Long?, out: Boolean): Int =
    if (out == categoryOutOfBudget(catId ?: interestCatId())) 0 else if (out) 1 else 2

/** 這一期要記的記錄：轉帳到貸款帳戶（還本金）＋利息支出（沒有利息就只有轉帳）；都加 #訂閱；利息照 [Sub.loanBudget] 標預算外 */
fun AppData.loanTxns(s: Sub, day: Long, startId: Long): List<Txn> {
    val sp = loanSplit(s, day)
    val loanName = s.loanAcc?.let { accMap[it] }?.name ?: s.name
    val tags = (s.tags + Sub.TAG).distinct()
    val out = ArrayList<Txn>()
    out.add(
        Txn(
            id = startId, bookId = s.bookId, type = TxType.TRANSFER, amount = sp.principal,
            categoryId = null, accountId = s.accountId, toAccountId = s.loanAcc,
            day = day, note = "$loanName ${sp.periodText()} 還本金", tags = tags,
        )
    )
    if (sp.interest > 0L) out.add(
        Txn(
            id = startId + 1, bookId = s.bookId, type = TxType.EXPENSE, amount = sp.interest,
            categoryId = s.categoryId, accountId = s.accountId, toAccountId = null,
            day = day, note = "$loanName ${sp.periodText()} 利息", tags = tags, budgetOut = s.loanBudget,
        )
    )
    return out
}

/** 訂閱這一次要記的記錄：一般訂閱一筆（見 [subTxn]），貸款兩筆（見 [loanTxns]） */
fun AppData.subTxns(s: Sub, day: Long, startId: Long, twd: Long, pending: Boolean): List<Txn> =
    if (s.isLoan) loanTxns(s, day, startId) else listOf(subTxn(s, day, startId, twd, pending))

/** 這個貸款帳戶的每月還款設定（沒有回傳 null） */
fun AppData.loanPlanOf(accId: Long): Sub? = subs.firstOrNull { it.loanAcc == accId }

/** 帳戶頁的摘要：下一期哪天（還完了是 null）、下一期怎麼拆、還剩幾期、最後一期哪天 */
data class LoanInfo(val next: Long?, val split: LoanSplit?, val left: Int, val paid: Int, val lastDay: Long?)

fun AppData.loanInfo(s: Sub, today: Long): LoanInfo {
    val all = s.dates(s.start + 31L * (s.endCount + 1))
    val left = all.count { !s.isDone(it) }
    val next = s.next(today)
    return LoanInfo(next, next?.let { loanSplit(s, it) }, left, s.loanTotal - left, all.lastOrNull())
}

/** 叫「利息」的支出分類（子分類也算）；沒有回傳 null（存設定時新增一個） */
fun AppData.interestCatId(): Long? = categories.firstOrNull { it.kind == TxType.EXPENSE && it.name == INTEREST_CAT }?.id

const val INTEREST_CAT = "利息"

/** 年利率文字 → 年利率 × 1000：「3.5」→ 3500、「2.875%」→ 2875；空白是 0；看不懂或超過 100% 回傳 null */
fun parseLoanRate(text: String): Int? {
    val t = text.trim().removeSuffix("%").trim()
    if (t.isEmpty()) return 0
    val v = t.toBigDecimalOrNull() ?: return null
    if (v < BigDecimal.ZERO || v > BigDecimal(100)) return null
    return v.movePointRight(3).setScale(0, RoundingMode.HALF_UP).toInt()
}

/** 年利率 × 1000 → 文字：3500 →「3.5」 */
fun loanRateText(rate: Int): String = BigDecimal(rate).movePointLeft(3).stripTrailingZeros().toPlainString()

