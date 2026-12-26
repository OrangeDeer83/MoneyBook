package tw.moneybook.app

import kotlin.math.roundToLong

/**
 * 一筆買進或賣出，歸在某個投資帳戶底下。
 * 單價用 currency 這個幣別記（空白＝台幣；美股用 USD，單價就是美金）；用外幣記時，rate 是這筆成交當時
 * 「1 單位外幣 = 幾元台幣」，成本與損益用它換成台幣算。手續費 fee 一律是台幣。
 */
data class Trade(
    val id: Long,
    val accountId: Long,
    /** 代號，例如 0050、2330、AAPL、BTC-USD；抓價時照這個代號查 */
    val symbol: String,
    val name: String,
    val day: Long,
    val buy: Boolean,
    val qty: Double,
    val price: Double,
    /** 手續費與證交稅：買進加進成本，賣出從收入扣掉 */
    val fee: Long = 0L,
    /** 買賣時一起記的資金移動（銀行 ⇄ 投資帳戶的轉帳）；沒有連動就是 null */
    val txnId: Long? = null,
    /** 市場（見 Markets）；空白是舊資料，抓價時自動判斷 */
    val market: String = "",
    /** 單價的幣別；空白是台幣（舊資料、台股都是） */
    val currency: String = "",
    /** 外幣單價換台幣的匯率（currency 不是空白才有意義） */
    val rate: Double = 0.0,
)

/**
 * 某個代號在某一天的價格（抓到的或手動輸入的），每天的都留著，投資成效的折線用它算每天的現值。
 * currency 是價格的幣別，空白是台幣；close＝從 Yahoo 補抓的那天收盤價（判斷歷史補到哪裡用）
 */
data class PriceSnap(val symbol: String, val day: Long, val price: Double, val currency: String = "", val close: Boolean = false)

/** 目前持有的部位 */
data class Position(
    val accountId: Long,
    val symbol: String,
    val name: String,
    val qty: Double,
    /** 這些持股的成本（含買進手續費；賣掉一部分時按比例扣掉） */
    val cost: Long,
    val price: Double,
    /** 這個價格是哪一天的 */
    val priceDay: Long,
    val market: String = "",
    /** 單價（price、avgPrice）的幣別；空白是台幣。cost、value、gain 一律是台幣 */
    val currency: String = "",
    /** 把單價換成台幣用的匯率（台幣是 1.0） */
    val rate: Double = 1.0,
    /** 每股平均成本（用單價的幣別；美股是美金） */
    val avgPrice: Double = 0.0,
    /** 這一檔領過的現金股利（台幣，全部） */
    val dividend: Long = 0L,
    /** 其中還持有的股份領的（賣掉一部分時按比例扣掉），算含股利的報酬率用 */
    val divHeld: Long = 0L,
) {
    val value: Long get() = (qty * price * rate).roundToLong()
    val gain: Long get() = value - cost
    val gainPct: Double get() = if (cost > 0L) gain.toDouble() / cost else 0.0
    /** 含股利的報酬率 */
    val totalPct: Double get() = if (cost > 0L) (gain + divHeld).toDouble() / cost else 0.0
}

/** 一個投資帳戶（或全部帳戶）的持股總覽 */
data class Portfolio(
    val positions: List<Position>,
    /** 已經賣掉的部分實現的損益（賣出收入扣手續費，減掉當初的成本） */
    val realized: Long,
    /** 領過的現金股利（台幣，賣光的也算） */
    val dividend: Long = 0L,
) {
    val value: Long get() = positions.sumOf { it.value }
    val cost: Long get() = positions.sumOf { it.cost }
    val gain: Long get() = value - cost
}

/**
 * 歷史收盤價要從哪一天開始補抓（往前多抓 7 天，避開週末、連假）：
 * have＝已經補到的收盤價日期，start..end＝需要價格的期間（第一次買進到今天；已經賣光是到最後一筆買賣）。
 * 開頭還沒補過就從 start 抓；補過了就從最後一筆接著抓；已經賣光、而且補到 end 了就不用抓（回傳 null）。
 */
fun histFrom(have: Collection<Long>, start: Long, end: Long, today: Long): Long? {
    val min = have.minOrNull()
    val max = have.maxOrNull()
    if (min == null || max == null || min > start + 7) return start - 7
    if (end < today && max >= end - 7) return null
    return maxOf(start, max) - 7
}

/** 把新抓到的價格併進去：同一個代號同一天只留一筆，新的取代舊的 */
fun mergePrices(old: List<PriceSnap>, got: List<PriceSnap>): List<PriceSnap> {
    if (got.isEmpty()) return old
    val keys = got.map { it.symbol to it.day }.toHashSet()
    return (old.filterNot { (it.symbol to it.day) in keys } + got).sortedBy { it.day }
}

/** 把新抓到的歷史匯率併進去：同一個幣別同一天只留一筆 */
fun mergeRates(old: List<FxRate>, got: List<FxRate>): List<FxRate> {
    if (got.isEmpty()) return old
    val keys = got.map { it.code to it.day }.toHashSet()
    return (old.filterNot { (it.code to it.day) in keys } + got).sortedBy { it.day }
}

/** 要抓價的一檔：代號、市場、幣別，和需要價格的期間（第一次買進到今天；已經賣光是到最後一筆買賣） */
data class PriceTarget(val symbol: String, val market: String, val currency: String, val start: Long, val end: Long, val held: Boolean)

/** 依買賣記錄列出要抓價的代號（accountId 有填就只看那個帳戶）；同一個代號在不同帳戶合在一起算 */
fun AppData.priceTargets(today: Long, accountId: Long? = null): List<PriceTarget> {
    val list = trades.filter { accountId == null || it.accountId == accountId }.sortedWith(compareBy({ it.day }, { it.id }))
    return list.groupBy { it.symbol }.map { (sym, ts) ->
        // 每個帳戶分開算剩下幾股，有一個帳戶還有就算持有中
        val held = ts.map { it.accountId }.distinct().any { sharesAt(it, sym, Long.MAX_VALUE) > EPS }
        val last = ts.last()
        PriceTarget(
            symbol = sym, market = ts.lastOrNull { it.market.isNotBlank() }?.market ?: "", currency = last.currency,
            start = ts.first().day, end = if (held) today else last.day, held = held,
        )
    }
}

/** 單位數量小於這個值就當作已經賣光（避免小數誤差留下 0.0000001 股） */
private const val EPS = 1e-9

/**
 * 依買賣記錄算出持股，成本用平均成本法：
 * 買進：成本 += 數量 × 價格 + 手續費；賣出：照比例扣掉成本，賣出收入扣手續費後減掉那部分成本就是已實現損益。
 * 股票股利只加股數、成本不變；現金股利不影響成本，另外加總。
 * 價格用最新的一筆：手動／抓到的價格，或最後一筆成交價，看哪個日期比較新。
 */
fun AppData.portfolio(accountId: Long? = null): Portfolio {
    val latest = HashMap<String, PriceSnap>()
    for (p in prices) {
        val o = latest[p.symbol]
        if (o == null || p.day >= o.day) latest[p.symbol] = p
    }
    class Acc(var name: String) {
        var market = ""
        var currency = ""
        var lastRate = 1.0
        var qty = 0.0
        var cost = 0.0           // 台幣
        var costNative = 0.0     // 單價幣別（美股是美金）
        var lastPrice = 0.0
        var lastDay = Long.MIN_VALUE
        var div = 0L
        var divHeld = 0.0
    }
    val m = LinkedHashMap<Pair<Long, String>, Acc>()
    var realized = 0.0
    var dividend = 0L
    for (e in holdingEvents { a, _ -> accountId == null || a == accountId }) {
        val v = e.div
        if (v != null) {
            val a = m.getOrPut(v.accountId to v.symbol) { Acc(v.name).apply { currency = v.currency } }
            if (v.stock) a.qty += v.qty
            else {
                val got = v.netTwd
                dividend += got
                a.div += got
                // 領的時候已經賣掉一部分：只算還持有的那幾股領的
                a.divHeld += if (a.qty <= EPS) 0.0 else if (v.qty > EPS) got * minOf(1.0, a.qty / v.qty) else got.toDouble()
            }
            continue
        }
        val t = e.trade!!
        val a = m.getOrPut(t.accountId to t.symbol) { Acc(t.name) }
        if (t.name.isNotBlank()) a.name = t.name
        if (t.market.isNotBlank()) a.market = t.market
        a.lastPrice = t.price
        a.lastDay = t.day
        a.currency = t.currency
        // 外幣單價：成交金額用「這筆的匯率」換成台幣；台幣就是 1
        val r = if (t.currency.isNotEmpty() && t.rate > 0.0) t.rate else 1.0
        a.lastRate = r
        if (t.buy) {
            a.cost += t.qty * t.price * r + t.fee
            a.costNative += t.qty * t.price
            a.qty += t.qty
        } else {
            val sold = minOf(t.qty, a.qty)
            val out = if (a.qty > EPS) a.cost / a.qty * sold else 0.0
            val outNative = if (a.qty > EPS) a.costNative / a.qty * sold else 0.0
            realized += t.qty * t.price * r - t.fee - out
            a.divHeld = if (a.qty - sold > EPS) a.divHeld * (1.0 - sold / a.qty) else 0.0
            a.cost -= out
            a.costNative -= outNative
            a.qty -= sold
        }
    }
    val list = m.entries.filter { it.value.qty > EPS }.map { (k, a) ->
        val snap = latest[k.second]
        // 手動／抓到的價格比最後一筆成交價新（或一樣新）、而且幣別一樣才用它（舊的台幣價格不能當美金用）
        val useSnap = snap != null && snap.day >= a.lastDay && snap.currency == a.currency
        // 外幣持股用「目前匯率」算市值：手動設定的、最近一次買賣外幣的匯率，都沒有就用最後一筆成交的匯率
        val rate = if (a.currency.isEmpty()) 1.0 else rateOf(a.currency) ?: a.lastRate
        Position(
            accountId = k.first, symbol = k.second, name = a.name,
            qty = a.qty, cost = a.cost.roundToLong(), market = a.market,
            price = if (useSnap) snap!!.price else a.lastPrice,
            priceDay = if (useSnap) snap!!.day else a.lastDay,
            currency = a.currency, rate = rate,
            avgPrice = if (a.currency.isEmpty()) (if (a.qty > EPS) a.cost / a.qty else 0.0) else (if (a.qty > EPS) a.costNative / a.qty else 0.0),
            dividend = a.div, divHeld = a.divHeld.roundToLong(),
        )
    }.sortedByDescending { it.value }
    return Portfolio(list, realized.roundToLong(), dividend)
}

/**
 * 修改某個帳戶裡一檔持股的代號、名稱、市場（打錯了要改）：這個帳戶這個代號的所有買賣都跟著改。
 * 代號改了，而且別的帳戶沒有在用舊代號時，舊代號的價格記錄一起搬到新代號（價格不用重填）。新代號空白就不改。
 *
 * 市場可以換成不同幣別的（例如台股選成美股）：這檔每筆買賣的單價就改成用新市場的幣別解讀（數字不變），
 * 匯率用 newRate（新幣別不是台幣時要填；沒填就沿用各筆原本的匯率）。已經記好的轉帳金額不會跟著變。
 */
fun AppData.renameHolding(
    accountId: Long, symbol: String, newSymbol: String, newName: String, newMarket: String,
    newRate: Double = 0.0,
): AppData {
    val ns = newSymbol.trim().uppercase()
    if (ns.isEmpty()) return this
    val nc = Markets.currencyOf(newMarket)
    // 市場空白（舊資料）就不動幣別
    fun fix(t: Trade): Trade {
        val moved = t.copy(symbol = ns, name = newName.trim(), market = newMarket)
        if (newMarket.isBlank() || nc == t.currency) return moved
        return moved.copy(currency = nc, rate = if (nc.isEmpty()) 0.0 else if (newRate > 0.0) newRate else t.rate)
    }
    val nt = trades.map { if (it.accountId == accountId && it.symbol == symbol) fix(it) else it }
    val nd = dividends.map { v ->
        if (v.accountId != accountId || v.symbol != symbol) v
        else v.copy(symbol = ns, name = newName.trim()).let { x ->
            if (newMarket.isBlank() || nc == v.currency) x
            else x.copy(currency = nc, rate = if (nc.isEmpty() || v.stock) 0.0 else if (newRate > 0.0) newRate else v.rate)
        }
    }
    // 別的帳戶還有這個代號時，價格記錄是大家共用的，不動
    val usedElsewhere = trades.any { it.accountId != accountId && it.symbol == symbol }
    val np = if (usedElsewhere) prices else prices.map { if (it.symbol == symbol) it.copy(symbol = ns, currency = if (newMarket.isBlank()) it.currency else nc) else it }
    return copy(trades = nt, prices = np, dividends = nd)
}

/** 快速加入庫存的一檔：代號、股數、每股成本（單價的幣別由市場決定）、市場 */
data class QuickHolding(val symbol: String, val qty: Double, val avgPrice: Double, val market: String)

/**
 * 一次加入現有的持股：每一檔記成一筆當天（day）的買進，不連動帳戶、手續費 0，所以不會從任何帳戶扣錢；
 * 之後再按買進，平均成本會接著算。外幣市場（美股等）的匯率從 rates 取（幣別 → 1 單位外幣 = 幾元台幣），缺匯率回傳 null。
 * 找不到帳戶、沒有任何一檔、或股數、成本不對也回傳 null。
 */
fun AppData.withQuickHoldings(accountId: Long, day: Long, items: List<QuickHolding>, rates: Map<String, Double>): AppData? {
    if (accMap[accountId] == null || items.isEmpty()) return null
    var next = nextId
    val added = ArrayList<Trade>()
    for (it in items) {
        val sym = it.symbol.trim().uppercase()
        if (sym.isEmpty() || it.qty <= 0.0 || it.avgPrice <= 0.0) return null
        val cur = Markets.currencyOf(it.market)
        val rate = if (cur.isEmpty()) 0.0 else rates[cur] ?: return null
        if (cur.isNotEmpty() && rate <= 0.0) return null
        added.add(Trade(next++, accountId, sym, "", day, true, it.qty, it.avgPrice, 0L, null, it.market, cur, rate))
    }
    return copy(trades = trades + added, nextId = next)
}

/** 買賣金額（不含手續費），四捨五入到元 */
fun tradeAmount(qty: Double, price: Double): Long = (qty * price).roundToLong()

/**
 * 用投資帳戶自己的現金買賣，現金增減多少（帳戶幣別的最小單位，買進是負的）；這個帳戶沒放現金、或幣別對不上回傳 null。
 * 現金是台幣：外幣股票照匯率換成台幣，手續費 fee 是台幣；現金是外幣：要和股票同幣別，手續費用外幣 feeNative。
 */
fun Account.tradeCashDelta(buy: Boolean, qty: Double, price: Double, fee: Long, currency: String, rate: Double, feeNative: Double): Long? {
    if (!hasCash) return null
    val r = if (currency.isNotEmpty()) rate.takeIf { it > 0.0 } ?: return null else 1.0
    if (!isForeign) return if (buy) -(tradeAmount(qty, price * r) + fee) else (tradeAmount(qty, price * r) - fee).coerceAtLeast(0L)
    if (this.currency != currency) return null
    val dec = cur.decimals
    val total = (qty * price + if (buy) feeNative else -feeNative).coerceAtLeast(0.0)
    val minor = java.math.BigDecimal(total).setScale(dec, java.math.RoundingMode.HALF_UP).movePointRight(dec).toLong()
    return if (buy) -minor else minor
}

/**
 * 買賣一起記的資金移動（銀行 ⇄ 投資帳戶的轉帳；用投資帳戶自己的現金時，是那個帳戶的一筆「餘額調整」）。回傳連動的轉帳（沒有連動就是 null，id 用 linkId）與台幣手續費。
 * 買進＝銀行轉到投資帳戶（手續費算在轉帳上）；賣出＝投資帳戶轉回銀行（收入扣掉手續費）；
 * 用同幣別的外幣帳戶付款／收款時，手續費用外幣（feeNative）記，轉帳金額含手續費。
 */
fun AppData.buildTradeLink(
    linkId: Long, accountId: Long, sym: String, day: Long, buy: Boolean, qty: Double, price: Double, fee: Long,
    cashAccountId: Long?, currency: String, rate: Double, feeNative: Double,
): Pair<Txn?, Long> {
    val fxTrade = currency.isNotEmpty() && rate > 0.0
    val r = if (fxTrade) rate else 1.0
    val cashAcc = cashAccountId?.let { accMap[it] }
    // 用同幣別的外幣帳戶（例如第一證券的美金）付款或收款
    val cashFx = fxTrade && cashAcc != null && cashAcc.isForeign && cashAcc.currency == currency
    val dec = Currencies.of(currency).decimals
    val feeTwd = if (cashFx) (feeNative * r).roundToLong() else fee
    val amount = tradeAmount(qty, price * r)
    var linked: Txn? = null
    if (cashAccountId != null && cashAcc != null) {
        val note = "${if (buy) "買進" else "賣出"} $sym ${qtyText(qty)} @ ${if (fxTrade) Currencies.of(currency).symbol else ""}${priceText(price)}"
        if (cashAccountId == accountId) {
            val delta = cashAcc.tradeCashDelta(buy, qty, price, feeTwd, if (fxTrade) currency else "", rate, feeNative) ?: 0L
            val abs = kotlin.math.abs(delta)
            if (abs > 0L) {
                linked = Txn(
                    id = linkId, bookId = currentBook.id, type = if (buy) TxType.EXPENSE else TxType.INCOME,
                    amount = if (cashFx) fxToTwd(abs, dec, r) else abs,
                    categoryId = null, accountId = accountId, toAccountId = null, day = day, note = note, tags = emptyList(),
                    adjust = true, fxAmount = if (cashFx) abs else 0L,
                )
            }
        } else if (cashFx) {
            // 外幣帳戶實際增減的外幣金額（買進含手續費、賣出扣掉手續費）；台幣那邊用同一個匯率換算
            val nativeTotal = (qty * price + if (buy) feeNative else -feeNative).coerceAtLeast(0.0)
            val fxMinor = java.math.BigDecimal(nativeTotal).setScale(dec, java.math.RoundingMode.HALF_UP).movePointRight(dec).toLong()
            if (fxMinor > 0L) {
                linked = Txn(
                    id = linkId, bookId = currentBook.id, type = TxType.TRANSFER, amount = fxToTwd(fxMinor, dec, r),
                    categoryId = null,
                    accountId = if (buy) cashAccountId else accountId,
                    toAccountId = if (buy) accountId else cashAccountId,
                    day = day, note = note, tags = emptyList(), fxAmount = fxMinor,
                )
            }
        } else {
            val cashAmount = if (buy) amount else (amount - feeTwd).coerceAtLeast(0L)
            if (cashAmount > 0L && !cashAcc.isForeign) {
                linked = Txn(
                    id = linkId, bookId = currentBook.id, type = TxType.TRANSFER, amount = cashAmount,
                    categoryId = null,
                    accountId = if (buy) cashAccountId else accountId,
                    toAccountId = if (buy) accountId else cashAccountId,
                    day = day, note = note, tags = emptyList(),
                    fee = if (buy) feeTwd else 0L,
                )
            }
        }
    }
    return linked to feeTwd
}

/**
 * 修改一筆買賣的日期、股數、單價、手續費、匯率、付款／收款帳戶（買賣方向、代號、名稱、市場不能改）。
 * 連動的轉帳以這筆買賣為準重新產生：原本有、現在不連動就刪掉；原本沒有、現在要連動就新增。
 * 找不到這一筆、數值不對、或改完這檔持股會變成負的，回傳 null。
 */
fun AppData.withTradeUpdated(
    id: Long, day: Long, qty: Double, price: Double, fee: Long, cashAccountId: Long?, rate: Double = 0.0, feeNative: Double = 0.0,
): AppData? {
    val old = trades.firstOrNull { it.id == id } ?: return null
    if (qty <= 0.0 || price <= 0.0) return null
    val others = trades.filter { it.accountId == old.accountId && it.symbol == old.symbol && it.id != id }.sumOf { if (it.buy) it.qty else -it.qty } +
        dividends.filter { it.stock && it.accountId == old.accountId && it.symbol == old.symbol }.sumOf { it.qty }
    if (others + (if (old.buy) qty else -qty) < -1e-9) return null
    val oldLink = old.txnId?.let { tid -> txns.firstOrNull { it.id == tid } }
    val fxTrade = old.currency.isNotEmpty() && rate > 0.0
    // 換成（或不再）用投資帳戶自己的現金時重新編號：現金只算打開以後的記錄（id 比 cashFrom 大的），不能沿用以前的 id
    val keep = oldLink?.takeIf { old.ownCash(it) == (cashAccountId == old.accountId) }
    val (made, feeTwd) = buildTradeLink(keep?.id ?: nextId, old.accountId, old.symbol, day, old.buy, qty, price, fee, cashAccountId, old.currency, rate, feeNative)
    val link = made?.copy(bookId = oldLink?.bookId ?: made.bookId)
    val trade = old.copy(
        day = day, qty = qty, price = price, fee = feeTwd, txnId = link?.id,
        currency = if (fxTrade) old.currency else "", rate = if (fxTrade) rate else 0.0,
    )
    return copy(
        trades = trades.map { if (it.id == id) trade else it },
        txns = sortTxns(txns.filter { it.id != oldLink?.id } + listOfNotNull(link)),
        nextId = if (link != null && keep == null) nextId + 1 else nextId,
    )
}

/** 抓到的價格和上次差超過這個比例，就在抓價結果提醒確認（常見原因：選錯市場、股票分割／合併） */
const val PRICE_JUMP = 0.30

/**
 * 一檔的抓價結果（抓價完成後列給使用者看）。prev／prevDay：這次抓之前最近一次記下的價格（抓價或手動輸入的，同幣別）；
 * value：這一檔的台幣市值（所有帳戶合計），結果只列市值最大的幾檔。
 */
data class FetchResult(
    val symbol: String, val name: String, val market: String, val price: Double?, val currency: String = "",
    val prev: Double? = null, val prevDay: Long = 0L, val value: Long = 0L,
    /** 沒抓到的原因（見 PriceFetcher.lastError）；空白是不知道 */
    val reason: String = "",
) {
    val ok: Boolean get() = price != null

    /** 抓到了，但和上次的價格差超過 PRICE_JUMP */
    val bigMove: Boolean get() = price != null && prev != null && prev > 0.0 && kotlin.math.abs(price / prev - 1.0) > PRICE_JUMP
}

/**
 * 市場：決定抓價時代號要怎麼補後綴（Yahoo Finance 的格式）。
 * 台股 0050 → 0050.TW（上櫃是 .TWO）、日股 7203 → 7203.T、韓股 005930 → 005930.KS（或 .KQ）、
 * 港股 700 → 0700.HK、加密貨幣 BTC → BTC-USD、美股照原樣。空白（舊資料）：4～6 位數字當台股，其他照原樣。
 */
object Markets {
    val all: List<Pair<String, String>> = listOf(
        "TW" to "台股", "US" to "美股", "JP" to "日股", "KR" to "韓股", "HK" to "港股", "CRYPTO" to "加密貨幣",
    )

    fun label(code: String): String = all.firstOrNull { it.first == code }?.second ?: ""

    /** 這個市場的單價用什麼幣別記：台股是台幣（空白），美股與加密貨幣是美金，其他是當地幣別 */
    fun currencyOf(code: String): String = when (code) {
        "US", "CRYPTO" -> "USD"
        "JP" -> "JPY"
        "KR" -> "KRW"
        "HK" -> "HKD"
        else -> ""
    }

    /** 代號欄的範例 */
    fun example(code: String): String = when (code) {
        "TW" -> "例如 0050、2330"
        "US" -> "例如 AAPL、VOO"
        "JP" -> "例如 7203"
        "KR" -> "例如 005930"
        "HK" -> "例如 0700"
        "CRYPTO" -> "例如 BTC、ETH"
        else -> "例如 0050、AAPL"
    }

    private val taiwan = Regex("^[0-9]{4,6}[A-Z]?$")

    /** 快速加入庫存時，依代號猜市場：-USD 結尾是加密貨幣、含英文字母（又不是 00679B 這種債券 ETF）是美股，其他當台股；猜錯可以手動換 */
    fun guess(symbol: String): String {
        val s = symbol.trim().uppercase()
        return when {
            s.endsWith("-USD") -> "CRYPTO"
            s.any { it in 'A'..'Z' } && !taiwan.matches(s) -> "US"
            else -> "TW"
        }
    }

    /** 要依序嘗試的 Yahoo 代號；使用者自己已經帶了後綴（有「.」）就照用 */
    fun candidates(symbol: String, market: String): List<String> {
        val s = symbol.trim().uppercase()
        if (s.isEmpty()) return emptyList()
        return when (market) {
            "US" -> listOf(s)
            "JP" -> if ('.' in s) listOf(s) else listOf("$s.T")
            "KR" -> if ('.' in s) listOf(s) else listOf("$s.KS", "$s.KQ")
            "HK" -> if ('.' in s) listOf(s) else listOf(s.trimStart('0').padStart(4, '0') + ".HK")
            "CRYPTO" -> if ('-' in s) listOf(s) else listOf("$s-USD")
            else -> if ('.' !in s && taiwan.matches(s)) listOf("$s.TW", "$s.TWO") else listOf(s)   // 台股與舊資料
        }
    }
}

/** 數量：最多 4 位小數，去掉多餘的 0（100 → 100，0.5000 → 0.5） */
fun qtyText(q: Double): String =
    java.math.BigDecimal(q).setScale(4, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

/** 價格：1 元以上 2 位小數，不到 1 元（例如小幣種）4 位小數 */
fun priceText(p: Double): String = String.format(java.util.Locale.US, if (p >= 1.0) "%,.2f" else "%.4f", p)
