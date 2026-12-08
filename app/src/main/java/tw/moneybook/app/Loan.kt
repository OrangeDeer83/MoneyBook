package tw.moneybook.app

import java.math.BigDecimal
import java.math.RoundingMode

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

/** 一期的利息：還欠的本金 × 年利率 ÷ 12（四捨五入）；rate 是年利率 × 1000 */
fun loanInterest(owe: Long, rate: Int): Long =
    if (rate <= 0 || owe <= 0L) 0L else Math.round(owe.toDouble() * rate / 100_000.0 / 12.0)

/** 這一期：本金、利息、第幾期、總共幾期、還款前還欠多少（正數） */
data class LoanSplit(val principal: Long, val interest: Long, val index: Int, val total: Int, val owe: Long)

/** 還款前（前一天結束時）貸款帳戶還欠多少，正數；帳戶不見了或沒有欠款是 0 */
fun AppData.loanOwe(s: Sub, day: Long): Long =
    s.loanAcc?.takeIf { accMap[it] != null }?.let { (-balanceAt(it, day - 1, 1440)).coerceAtLeast(0L) } ?: 0L

/**
 * day 這一期怎麼拆：利息照還款前還欠的本金算（欠款用「更新餘額」改過也跟著變），本金＝每期金額－利息；
 * 還欠的比本金少（最後一期）就只還還欠的。欠款是 0（還沒填目前欠多少）時整筆都當本金。
 */
fun AppData.loanSplit(s: Sub, day: Long): LoanSplit {
    val owe = loanOwe(s, day)
    val interest = loanInterest(owe, s.loanRate).coerceAtMost(s.amount)
    var principal = s.amount - interest
    if (owe in 1 until principal) principal = owe
    return LoanSplit(principal, interest, s.loanIndex(day), s.loanTotal, owe)
}

/** 「第 13/60 期」 */
fun LoanSplit.periodText(): String = "第 $index/$total 期"

/** 這一期要記的記錄：轉帳到貸款帳戶（還本金）＋利息支出（沒有利息就只有轉帳）；都加 #訂閱 */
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
            day = day, note = "$loanName ${sp.periodText()} 利息", tags = tags,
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

