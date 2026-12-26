package tw.moneybook.app

import java.math.BigDecimal
import java.math.RoundingMode

/*
 * 股息、股利（使用者 12/26，草圖 ci-out/dividend.png）：
 * 現金股利＝一筆「股利」分類的收入（存進選的帳戶），也算在那一檔的報酬裡；
 * 股票股利＝股數變多、成本不變（均價變低），不動任何帳戶、不算收入。
 * 跟買賣分開存（AppData.dividends），舊資料沒有這個欄位。
 */

/** 收現金股利的收入分類；沒有就新增一個 */
const val DIVIDEND_CAT = "股利"

/** 一筆股利。金額（perShare、gross、fee）用 currency 這個幣別記（空白＝台幣），和買賣的單價一樣 */
data class Dividend(
    val id: Long,
    val accountId: Long,
    val symbol: String,
    val name: String,
    val day: Long,
    /** true＝股票股利（配股），只看 qty */
    val stock: Boolean,
    /** 股票股利：拿到幾股；現金股利：用幾股算的（直接打總額時是 0） */
    val qty: Double = 0.0,
    /** 每股配多少（直接打總額時是 0） */
    val perShare: Double = 0.0,
    /** 配息金額（還沒扣掉費用） */
    val gross: Double = 0.0,
    /** 被扣掉的錢：匯費、健保補充保費、美國預扣的稅 */
    val fee: Double = 0.0,
    val currency: String = "",
    /** 外幣換台幣的匯率（currency 不是空白才有意義） */
    val rate: Double = 0.0,
    /** 一起記的那筆收入；沒有存進帳戶就是 null */
    val txnId: Long? = null,
)

private fun decOf(currency: String): Int = if (currency.isEmpty()) 0 else Currencies.of(currency).decimals

/** 金額 → 最小單位（台幣是元、美金是分） */
fun divMinor(v: Double, currency: String): Long =
    BigDecimal.valueOf(v).setScale(decOf(currency), RoundingMode.HALF_UP).movePointRight(decOf(currency)).toLong()

/** 每股 × 股數：台幣不到 1 元的捨去（公司發股利的算法），外幣四捨五入到最小單位；回傳最小單位 */
fun dividendGross(perShare: Double, qty: Double, currency: String): Long {
    val v = BigDecimal.valueOf(perShare).multiply(BigDecimal.valueOf(qty))
    val dec = decOf(currency)
    return v.setScale(dec, if (currency.isEmpty()) RoundingMode.DOWN else RoundingMode.HALF_UP).movePointRight(dec).toLong()
}

/** 實際收到的錢（最小單位，用股利的幣別） */
val Dividend.netMinor: Long get() = if (stock) 0L else divMinor(gross, currency) - divMinor(fee, currency)

/** 實際收到的錢換成台幣 */
val Dividend.netTwd: Long get() = if (currency.isEmpty()) netMinor else fxToTwd(netMinor, decOf(currency), rate)

/** 照日期（同一天照記的先後）排好的買賣與股利：每一項只有一個不是 null */
internal class HoldingEvent(val trade: Trade?, val div: Dividend?) {
    val day: Long get() = trade?.day ?: div!!.day
    val id: Long get() = trade?.id ?: div!!.id
}

internal fun AppData.holdingEvents(want: (accountId: Long, symbol: String) -> Boolean): List<HoldingEvent> =
    (trades.filter { want(it.accountId, it.symbol) }.map { HoldingEvent(it, null) } +
        dividends.filter { want(it.accountId, it.symbol) }.map { HoldingEvent(null, it) })
        .sortedWith(compareBy({ it.day }, { it.id }))

/** 這個帳戶這一檔在 day 那天結束時有幾股 */
fun AppData.sharesAt(accountId: Long, symbol: String, day: Long): Double {
    var q = 0.0
    for (e in holdingEvents { a, s -> a == accountId && s == symbol }) {
        if (e.day > day) break
        val t = e.trade
        if (t != null) q = if (t.buy) q + t.qty else (q - t.qty).coerceAtLeast(0.0)
        else if (e.div!!.stock) q += e.div.qty
    }
    return q
}

/** 叫「股利」的收入分類（子分類也算） */
fun AppData.dividendCatId(): Long? = categories.firstOrNull { it.kind == TxType.INCOME && it.name == DIVIDEND_CAT }?.id

/** 現金股利可以存進哪些帳戶：投資帳戶自己的現金（台幣，或跟股利同幣別）、台幣帳戶、同幣別的外幣帳戶 */
fun AppData.dividendAccounts(a: Account, currency: String): List<Account> =
    (if (a.hasCash && (!a.isForeign || a.currency == currency)) listOf(a) else emptyList()) +
        visibleAccounts.filter { it.id != a.id && it.type != AccountType.INVEST && (!it.isForeign || (currency.isNotEmpty() && it.currency == currency)) }

/** 預設存進哪個帳戶：能放自己的現金就放現金，再來是上次收這個投資帳戶股利的帳戶，都沒有就照買賣的付款帳戶；null＝不存進帳戶 */
fun AppData.defaultDividendAccount(a: Account, currency: String): Long? {
    val choices = dividendAccounts(a, currency)
    if (choices.any { it.id == a.id }) return a.id
    val last = dividends.filter { it.accountId == a.id && it.txnId != null }.maxWithOrNull(compareBy({ it.day }, { it.id }))
        ?.let { txnMap[it.txnId!!]?.accountId }
    return last?.takeIf { id -> choices.any { it.id == id } } ?: defaultPayAccount(a, choices)
}

/**
 * 存一筆股利（v.id 是 0＝新增，不是 0＝修改那一筆）。cashId 是現金股利存進的帳戶（null＝不動帳戶、也不算收入）。
 * 修改時沿用那筆收入的分類、標籤、備註、帳本。找不到帳戶、金額或股數不對、改完持股會變成負的回傳 null。
 */
fun AppData.withDividendSaved(v: Dividend, cashId: Long?): AppData? {
    val sym = v.symbol.trim().uppercase()
    if (accMap[v.accountId] == null || sym.isEmpty()) return null
    val old = if (v.id == 0L) null else dividends.firstOrNull { it.id == v.id } ?: return null
    val oldLink = old?.txnId?.let { txnMap[it] }
    if (v.stock) {
        if (v.qty <= 0.0) return null
        if (old != null && old.stock) {
            val after = holdingEvents { a, s -> a == v.accountId && s == sym }
                .sumOf { e -> e.trade?.let { if (it.buy) it.qty else -it.qty } ?: e.div!!.let { if (it.stock && it.id != v.id) it.qty else 0.0 } } + v.qty
            if (after < -1e-9) return null
        }
    } else if (v.netMinor <= 0L || v.fee < 0.0 || (v.currency.isNotEmpty() && v.rate <= 0.0)) return null

    var next = nextId
    val id = if (old != null) v.id else next++
    var cats = categories
    var link: Txn? = null
    val cash = if (v.stock) null else cashId?.let { accMap[it] }
    if (cash != null) {
        val fx = cash.isForeign
        // 換幣別不合的帳戶不連動（畫面上選不到）
        if (!fx || cash.currency == v.currency) {
            var cat = oldLink?.categoryId?.takeIf { catMap[it] != null } ?: dividendCatId()
            if (cat == null) {
                cat = next++
                cats = cats + Category(cat, DIVIDEND_CAT, "img:extra_cashstack", 2, TxType.INCOME, null, categories.count { it.kind == TxType.INCOME && it.parentId == null })
            }
            // 換成（或不再）放投資帳戶自己的現金時重新編號：現金只算打開以後的記錄（見 withTradeUpdated）
            val keep = oldLink?.takeIf { (it.accountId == v.accountId) == (cash.id == v.accountId) }
            val base = oldLink ?: Txn(
                id = 0L, bookId = currentBook.id, type = TxType.INCOME, amount = 0L, categoryId = cat, accountId = cash.id, toAccountId = null,
                day = v.day, note = listOf(v.name.trim(), sym).filter { it.isNotEmpty() }.joinToString(" "), tags = emptyList(),
            )
            link = base.copy(
                id = keep?.id ?: next++, amount = v.netTwd, fxAmount = if (fx) v.netMinor else 0L,
                categoryId = cat, accountId = cash.id, day = v.day,
            )
        }
    }
    val div = v.copy(
        id = id, symbol = sym, name = v.name.trim(), txnId = link?.id,
        rate = if (v.currency.isEmpty() || v.stock) 0.0 else v.rate,
        perShare = if (v.stock) 0.0 else v.perShare, gross = if (v.stock) 0.0 else v.gross, fee = if (v.stock) 0.0 else v.fee,
    )
    return copy(
        categories = cats,
        dividends = if (old != null) dividends.map { if (it.id == id) div else it } else dividends + div,
        txns = if (link != null || oldLink != null) sortTxns(txns.filter { it.id != oldLink?.id } + listOfNotNull(link)) else txns,
        nextId = next,
    )
}

/** 刪除一筆股利，一起記的收入也刪掉 */
fun AppData.withDividendRemoved(id: Long): AppData? {
    val v = dividends.firstOrNull { it.id == id } ?: return null
    return copy(dividends = dividends.filter { it.id != id }, txns = if (v.txnId != null) txns.filter { it.id != v.txnId } else txns)
}

/**
 * 含股利的報酬：gain＝未實現損益（不含股利）、cost＝成本、div＝還持有的股份領過的股利
 * （賣掉的那幾股領的不算，才能和「還持有的成本」相比；沒賣過就是全部的已領股利）
 */
data class DivReturn(val gain: Long, val cost: Long, val div: Long, val allDiv: Long) {
    val total: Long get() = gain + div
    val pct: Double? get() = if (cost > 0L) gain.toDouble() / cost else null
    val totalPct: Double? get() = if (cost > 0L) total.toDouble() / cost else null
}

/** accountIds 是 null＝所有帳戶；symbol 有填就只算那一檔 */
fun AppData.divReturn(accountIds: Set<Long>? = null, symbol: String? = null): DivReturn {
    fun want(a: Long, s: String) = (accountIds == null || a in accountIds) && (symbol == null || s == symbol)
    val ps = portfolio().positions.filter { want(it.accountId, it.symbol) }
    return DivReturn(ps.sumOf { it.gain }, ps.sumOf { it.cost }, ps.sumOf { it.divHeld }, dividendSum(accountIds, symbol))
}

/** 領過的現金股利加起來（台幣） */
fun AppData.dividendSum(accountIds: Set<Long>? = null, symbol: String? = null): Long =
    dividends.filter { !it.stock && (accountIds == null || it.accountId in accountIds) && (symbol == null || it.symbol == symbol) }.sumOf { it.netTwd }
