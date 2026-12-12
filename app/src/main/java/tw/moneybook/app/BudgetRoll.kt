package tw.moneybook.app

import java.time.YearMonth

/*
 * 預算沒花完的留到下個月（使用者 12/12，草圖 ci-out/plan_budget_roll.png）：
 * 每本帳本分開設定；沒花完的一直累積下去（使用者選的，不是只留上個月）；
 * 「超支的從下個月扣」另外一個開關（關掉的話超支就算了）；從打開的那個月開始算，之前的月份不會滾進來；
 * 還沒到的月份不算留下的（這個月還沒過完）。有一個月沒設預算（0）就從那裡重新開始
 */

/** 一個月的預算怎麼來的：基本預算＋前面留下的（carryIn，超支扣的是負的），用掉 used */
data class RollMonth(val month: YearMonth, val base: Long, val carryIn: Long, val used: Long) {
    val total: Long get() = base + carryIn
    val left: Long get() = total - used
}

/** 從哪個月開始算（沒打開、或沒記到開始月份就是 null） */
fun Book.rollStart(): YearMonth? =
    if (!rollover) null else runCatching { YearMonth.parse(rolloverFrom) }.getOrNull()

/** 從開始的月份一路算到 end（含）；花了多少由 used 給 */
fun rollMonths(book: Book, end: YearMonth, used: (YearMonth) -> Long): List<RollMonth> {
    val start = book.rollStart() ?: return emptyList()
    if (end < start) return emptyList()
    val out = ArrayList<RollMonth>()
    var carry = 0L
    var cur = start
    while (cur <= end) {
        val base = book.budgetFor(cur)
        val r = RollMonth(cur, base.coerceAtLeast(0L), if (base > 0) carry else 0L, used(cur))
        out += r
        carry = when {
            base <= 0 -> 0L
            r.left < 0 && !book.rolloverNeg -> 0L
            else -> r.left
        }
        cur = cur.plusMonths(1)
    }
    return out
}

/** 目前帳本每個月算預算用掉的（支出＋預購預留，跟首頁預算卡一樣） */
private fun AppData.rollUsed(from: YearMonth, to: YearMonth): (YearMonth) -> Long {
    val byMonth = bookTxns.filter { val m = YearMonth.from(it.date); m >= from && m <= to }.groupBy { YearMonth.from(it.date) }
    return { m -> budgetUsed(byMonth[m].orEmpty(), m) }
}

/** 目前帳本：從開始到這個月（now）每個月怎麼滾的（「預算怎麼來的」那頁），舊的在前 */
fun AppData.budgetRollList(now: YearMonth = YearMonth.now()): List<RollMonth> {
    val start = currentBook.rollStart() ?: return emptyList()
    return rollMonths(currentBook, now, rollUsed(start, now))
}

/** 目前帳本 m 月從前面留下來的（負的是超支扣的）；還沒到的月份、沒打開都是 0 */
fun AppData.budgetCarry(m: YearMonth, now: YearMonth = YearMonth.now()): Long {
    val start = currentBook.rollStart() ?: return 0L
    if (m > now || m <= start) return 0L
    return rollMonths(currentBook, m, rollUsed(start, m)).lastOrNull()?.takeIf { it.month == m }?.carryIn ?: 0L
}

/**
 * 目前帳本 m 月的預算（基本預算＋前面留下的）：首頁預算卡、吉祥物、本月重點、預算排行、桌面小工具都用它。
 * 沒設預算是 0；超支扣到不剩也是 0
 */
fun AppData.budgetTotal(m: YearMonth, now: YearMonth = YearMonth.now()): Long {
    val base = currentBook.budgetFor(m)
    if (base <= 0L) return 0L
    return (base + budgetCarry(m, now)).coerceAtLeast(0L)
}
