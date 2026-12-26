package tw.moneybook.app

/**
 * 「同一次」收款／還款（使用者 12/26：一次收款勾了 3 筆就拆成 3 列，看起來很亂）：
 * 收款、還款是一筆一筆記在各自的帳上（ReimbPay、DebtPay），沒有另外存「這是同一次」；
 * 同一本帳本、同一個人、同一天同一分鐘、同一個帳戶的就算同一次（以前記的也分得出來），互相抵銷看編號。
 * 明細、帳戶明細、報銷／欠款的紀錄都用這個分組，餘額的先後順序也照它（見 AppData.runningBalances）。
 */
fun payGroupKey(bookId: Long, who: String, debt: Boolean, day: Long, time: Int, accountId: Long?, offsetId: Long): String =
    if (offsetId != 0L) "o$offsetId"
    else "${if (debt) "d" else "r"}$bookId|$day|${maxOf(time, -1)}|${accountId ?: 0L}|${who.trim()}"

/** 某一筆收款（debt＝false）或還款（debt＝true）在哪裡：哪筆記錄、第幾個對象、那個對象的第幾筆 */
data class PayRef(val txnId: Long, val itemIndex: Int, val payIndex: Int, val debt: Boolean)

/** 一次刪掉好幾筆收款／還款（同一次動作的），規則和一筆一筆刪一樣；一筆都沒刪到回傳 null */
fun AppData.withPaysRemoved(refs: List<PayRef>): AppData? {
    var d = this
    // 同一個對象有好幾筆時從後面刪，前面的編號才不會跑掉
    refs.distinct().sortedByDescending { it.payIndex }.forEach { r ->
        if (r.debt) d = d.withDebtPayRemoved(r.txnId, r.itemIndex, r.payIndex) ?: d
        else {
            val n = d.txns.firstOrNull { it.id == r.txnId }?.items?.getOrNull(r.itemIndex)?.pays?.size ?: 0
            if (r.payIndex in 0 until n) d = d.withReimbPays(r.txnId, r.itemIndex, deleting = true) { l -> l.filterIndexed { i, _ -> i != r.payIndex } }
        }
    }
    return d.takeIf { it !== this }
}
