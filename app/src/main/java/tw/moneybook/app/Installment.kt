package tw.moneybook.app

/*
 * 分期整組處理（使用者 12/12：記錯數字或日期、分類備註店家選錯、提前結清、退貨／取消都會遇到；草圖 ci-out/inst_manage.png）。
 * 修改頁點「分期 6/12 ›」：整組重新編輯（用記一筆的畫面帶入當初的內容，存了整組換掉），
 * 或處理剩下的期數（一次付清記成一筆、或不用付了直接刪掉）。都可以復原。
 */

/** 「分期 6/12」；提前結清的那筆是「分期 9～12/12」 */
fun Txn.instText(): String = if (instTo > instIndex) "分期 $instIndex～$instTo/$instTotal" else "分期 $instIndex/$instTotal"

/** 同一組分期的記錄，照期數排 */
fun AppData.instGroupTxns(group: Long): List<Txn> =
    txns.filter { it.instGroup == group }.sortedWith(compareBy<Txn>({ it.instIndex }, { it.day }, { it.id }))

/**
 * 推回來的每期金額：第 2 期以後的一般一期（第 1 期有零頭）裡出現最多次的金額（一樣多次用前面那期）；沒有回傳 null。
 * 不能直接拿第一筆：那期另外改過金額時，推回已繳的期數會整個算錯（使用者 12/12）
 */
fun instPerAmount(list: List<Txn>): Long? = modeOf(list.filter { it.instIndex > 1 && it.instTo <= it.instIndex }.map { it.amount })

/** 出現最多次的值；一樣多次用前面那個；空的回傳 null */
internal fun <T> modeOf(values: List<T>): T? {
    if (values.isEmpty()) return null
    val count = values.groupingBy { it }.eachCount()
    val max = count.values.max()
    return values.first { count[it] == max }
}

/**
 * 整組重新編輯時的分期總額：記了第 1 期就是全部加起來；已經繳過的期數沒有記錄，照每期金額補回去
 * （第 1 期的零頭推不回來，畫面上寫「跟帳單不一樣可以改」）
 */
fun instTotalAmount(list: List<Txn>): Long {
    if (list.isEmpty()) return 0L
    val sum = list.sumOf { it.amount }
    val first = list.minOf { it.instIndex }
    if (first <= 1) return sum
    val per = instPerAmount(list) ?: return sum
    return sum + per * (first - 1)
}

/** 剩下的期數可以從哪幾期開始（一般的一期，不含提前結清那筆） */
fun instStarts(list: List<Txn>): List<Txn> = list.filter { it.instTo <= it.instIndex }

/** 預設從哪一期開始：還沒到的第一期（今天以後）；都過了就最後一期 */
fun instDefaultStart(list: List<Txn>, today: Long): Txn? = instStarts(list).let { s -> s.firstOrNull { it.day > today } ?: s.lastOrNull() }

/** 第 from 期（含）以後的記錄（包含之前結清的那筆） */
fun instFrom(list: List<Txn>, from: Int): List<Txn> = list.filter { it.instIndex >= from }

/**
 * 提前結清的那一筆：照 base（被結清的第一期）的分類、帳戶、店家、標籤，記在 day、金額 amount，
 * 代表第 from～最後一期，還在同一組（整組刪除、整組重新編輯會連它一起）
 */
fun instSettleTxn(base: Txn, id: Long, from: Int, amount: Long, day: Long): Txn = base.copy(
    id = id, amount = amount, day = day, instIndex = from, instTo = base.instTotal,
    note = (base.note.trim() + " 提前結清（第 $from～${base.instTotal} 期）").trim(),
    fee = 0L, discount = 0L, billMonth = 0,
    reimb = 0, reimbAccountId = null, reimbDay = null, reimbAmount = 0L, reimbItems = emptyList(),
    debtItems = emptyList(), debtSelf = 0L, refundOf = 0L, est = false, noti = null,
    fxSpendAmount = 0L, fxSpendCur = "", fxPending = false,
)
