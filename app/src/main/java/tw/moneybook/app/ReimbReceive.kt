package tw.moneybook.app

/**
 * 報銷收款的分配：把「這次收到的錢」（可以同時有好幾種幣別）分配到某個人還欠的幾筆帳。
 * 所有帳的應收都用台幣記（外幣消費的是當時換算的台幣）；收外幣時用「那筆消費當時的匯率」換算，
 * 所以對方還你原本付的外幣金額就剛好收齊，不會因為匯率變動出現差額。
 */

/** 一次收款裡的一種幣別：currency 空白是台幣；amount 是該幣別的最小單位（美元是分） */
class ReceiptLine(val accountId: Long?, val currency: String, val amount: Long)

/** 要分配的一筆帳：remaining 是還欠的台幣 */
class ClaimInput(val key: String, val txn: Txn, val remaining: Long)

/** 某一種幣別分給這筆帳多少：units 是該幣別收的金額；credit 是沖掉的台幣 */
class ReceiptPart(val line: Int, val units: Long, val credit: Long)

class ClaimOutcome(val key: String, val remaining: Long, val parts: List<ReceiptPart>) {
    /** 這次沖掉的台幣（含多收的部分） */
    val credit: Long get() = parts.sumOf { it.credit }

    /** 有收到、但沒收齊 */
    val short: Boolean get() = credit in 1 until remaining
}

/**
 * 分配規則：
 * 1. 外幣的先分：只分給「同幣別外幣消費」的帳，由舊到新；台幣最後分，可以分給所有還有欠的帳。
 * 2. 每一種幣別由舊到新分配，多收的算在最後一筆。
 * 3. overrides：使用者手動改的金額（帳的 key → 第一種幣別的金額），只套用在第 0 種。
 * claimCurrency：這筆帳是用哪個外幣付的（台幣付的回傳空白）。
 */
fun allocateReceipt(
    claims: List<ClaimInput>,
    lines: List<ReceiptLine>,
    claimCurrency: (Txn) -> String,
    overrides: Map<String, Long> = emptyMap(),
): List<ClaimOutcome> {
    val rem = claims.map { it.remaining }.toMutableList()
    val parts = claims.map { ArrayList<ReceiptPart>() }
    val order = lines.indices.sortedBy { if (lines[it].currency.isEmpty()) 1 else 0 }
    for (li in order) {
        val line = lines[li]
        val cur = line.currency
        val eligible = claims.indices.filter { cur.isEmpty() || claimCurrency(claims[it].txn) == cur }
        fun remU(i: Int): Long = if (cur.isEmpty()) rem[i] else claims[i].txn.twdToFxAt(rem[i])
        var left = line.amount
        val auto = HashMap<Int, Long>()
        for (i in eligible) {
            val a = minOf(remU(i), left)
            auto[i] = a
            left -= a
        }
        if (left > 0L && eligible.isNotEmpty()) auto[eligible.last()] = (auto[eligible.last()] ?: 0L) + left
        for (i in eligible) {
            val u = (if (li == 0) overrides[claims[i].key] else null) ?: auto[i] ?: 0L
            if (u <= 0L) continue
            val r = remU(i)
            val credit = when {
                cur.isEmpty() -> u
                u == r -> rem[i]
                u > r -> rem[i] + claims[i].txn.fxToTwdAt(u - r)
                else -> claims[i].txn.fxToTwdAt(u)
            }
            parts[i].add(ReceiptPart(li, u, credit))
            rem[i] = (rem[i] - credit).coerceAtLeast(0L)
        }
    }
    return claims.indices.map { ClaimOutcome(claims[it].key, claims[it].remaining, parts[it]) }
}

/** 一次抵掉的錢由舊到新分：items 是每一筆還剩多少（照日期排好），x 是要抵的合計；回傳每一筆分到多少 */
fun spreadOldestFirst(items: List<Long>, x: Long): LongArray {
    val out = LongArray(items.size)
    var left = x
    for (i in items.indices) {
        if (left <= 0L) break
        val a = minOf(items[i].coerceAtLeast(0L), left)
        out[i] = a
        left -= a
    }
    return out
}

/**
 * 收到報銷款：每一筆收款對應一個報銷對象；收齊自動結案，沒收齊時看 chase 決定繼續追或結案不追。
 * 同一個對象可以一次收好幾種幣別（好幾筆 ReimbReceipt），全部記完再判斷收齊沒有；
 * ReimbReceipt.accountId 沒填就用 accountId。已經結案的跳過。
 */
fun AppData.withReimbReceived(list: List<ReimbReceipt>, accountId: Long?, day: Long, time: Int = -1): AppData =
    copy(txns = txns.map { t ->
        val mine = list.filter { it.txnId == t.id }
        if (mine.isEmpty()) t
        else {
            val items = t.items.toMutableList()
            for ((idx, rs) in mine.groupBy { it.index }) {
                val cur = items.getOrNull(idx) ?: continue
                if (cur.closed) continue
                val add = rs.filter { it.amount > 0L }.map { ReimbPay(day, it.accountId ?: accountId, it.amount, time, it.fx) }
                val pays = cur.pays + add
                items[idx] = cur.copy(pays = pays, closed = pays.sumOf { it.amount } >= cur.amount || !rs.first().chase)
            }
            t.withItems(items)
        }
    })

/**
 * 收款時一起扣掉我欠他的（使用者 12/12：不用先抵銷或免除再收款）：先把勾的報銷 claimKeys 和勾的欠款 debtKeys 互相抵銷
 * （見 withOffset，抵兩邊比較小的、由舊到新），再照實際收到的錢收款（list 要照抵完之後還剩的分）。
 * 沒勾欠款就是一般收款；抵不了、或什麼都沒做回傳 null。
 */
fun AppData.withReceiveAndOffset(
    who: String, list: List<ReimbReceipt>, accountId: Long?, day: Long, time: Int,
    claimKeys: Set<Pair<Long, Int>>, debtKeys: Set<Pair<Long, Int>>,
): AppData? {
    val base = if (debtKeys.isEmpty()) this else withOffset(who, claimKeys, debtKeys, day, time) ?: return null
    if (debtKeys.isEmpty() && list.none { it.amount > 0L }) return null
    return base.withReimbReceived(list, accountId, day, time)
}

/**
 * 還款時一起扣掉他欠我的（使用者 12/12）：先把勾的報銷 claimKeys 和要還的欠款 debtKeys 互相抵銷（見 withOffset），
 * 再照實際還的錢還款（parts 要照抵完之後還欠的算，見 withDebtsRepaid）。只抵不還時 parts 是空的。抵不了、或什麼都沒做回傳 null。
 */
fun AppData.withRepayAndOffset(
    who: String, parts: List<DebtRepayPart>, day: Long, time: Int,
    claimKeys: Set<Pair<Long, Int>>, debtKeys: Set<Pair<Long, Int>>,
): AppData? {
    val base = if (claimKeys.isEmpty()) this else withOffset(who, claimKeys, debtKeys, day, time) ?: return null
    if (parts.isEmpty()) return if (claimKeys.isEmpty()) null else base
    return base.withDebtsRepaid(who, parts, day, time)
}

/**
 * 收款頁下面改了某一筆（使用者 12/12：上面「這次收到多少」和下面每一筆要永遠一樣，按鈕照上面）：
 * 其他筆固定成現在分到的金額（shown），這一筆換成 value；回傳每一筆的金額和加起來的合計（上面改成這個）。
 * 要重來就改上面：照舊到新重新分（見 allocateReceipt）。
 */
fun editOneClaim(shown: Map<String, Long>, key: String, value: Long): Pair<Map<String, Long>, Long> {
    val m = LinkedHashMap(shown)
    m[key] = value
    return m to m.values.sum()
}
