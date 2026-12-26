package tw.moneybook.app

import java.time.LocalDate

/*
 * 投資帳戶的總值（使用者 12/26，草圖 ci-out/invest_cash.png）：
 * 有買賣記錄的投資帳戶自動算，總值＝持股市值，有開「帳戶裡可以放現金」的再加上現金；
 * 沒有買賣記錄、也沒放現金的（例如從舊 App 匯入、只有餘額的「台股」）照舊用餘額。
 *
 * 有放現金的帳戶，balances() 算出來的就是現金（用帳戶的幣別，例如 Firstrade 是美金），不包括：
 * 打開現金以前的記錄（那時候的餘額混著股票，id 比 cashFrom 小）、從別的帳戶付款的買賣（錢直接變成股票，沒有變成現金）。
 */

/** 這個投資帳戶有放現金 */
val Account.hasCash: Boolean get() = type == AccountType.INVEST && holdCash

/** 總值自動算的投資帳戶（有買賣記錄，或有放現金） */
fun AppData.autoValued(a: Account): Boolean = a.type == AccountType.INVEST && (a.holdCash || a.id in stockValues)

/** 這個帳戶的持股市值（台幣）；沒有買賣記錄是 0 */
fun AppData.stockValue(accountId: Long): Long = stockValues[accountId] ?: 0L

/** 這筆記錄算不算進帳戶 a 的餘額；只有「有放現金的投資帳戶」會有不算的，見檔案開頭 */
fun AppData.countsIn(t: Txn, a: Account): Boolean {
    if (!a.hasCash) return true
    if (t.id < a.cashFrom) return false
    return !(t.type == TxType.TRANSFER && tradeByTxn[t.id]?.accountId == a.id)
}

/** 這筆記錄讓帳戶 a 的餘額增減多少；不算進餘額的是 0 */
fun AppData.flowIn(t: Txn, a: Account): Long = if (countsIn(t, a)) t.flowFor(a) else 0L

/** 這筆買賣是用投資帳戶自己的現金付款／收款（記成那個帳戶的一筆「餘額調整」，不算收支） */
fun Trade.ownCash(link: Txn?): Boolean = link != null && link.adjust && link.accountId == accountId

/**
 * 選帳戶時每個帳戶旁邊寫的金額（用帳戶的幣別）：沒放現金、自動算的投資帳戶是持股市值，其他是餘額（有放現金的就是現金）
 */
fun AppData.shownBalances(bal: Map<Long, Long> = balances()): Map<Long, Long> =
    bal.mapValues { (id, v) -> accMap[id]?.takeIf { autoValued(it) && !it.holdCash }?.let { stockValue(id) } ?: v }

/**
 * 帳戶的總值換成台幣（總資產、帳戶分頁用）；bal 是這個帳戶在 [AppData.balances] 的餘額，stock 是持股市值。
 * 還沒有匯率、沒辦法換成台幣回傳 null；投資帳戶的現金沒有匯率時，還是算得出持股的部分。
 */
fun AppData.worthOf(a: Account, bal: Long, stock: Long = stockValue(a.id)): Long? = when {
    !autoValued(a) -> twdValue(a, bal)
    !a.holdCash -> stock
    else -> twdValue(a, bal)?.let { it + stock } ?: stock.takeIf { a.id in stockValues }
}

/** 投資帳戶（自動算總值的）在 days 每一天結束時的持股市值與累計投入：帳戶 id → 每一天一點，順序和 days 一樣 */
internal fun AppData.stockPoints(days: List<Long>, today: Long = LocalDate.now().toEpochDay()): Map<Long, List<InvestPoint>> {
    val order = days.indices.sortedBy { days[it] }
    return visibleAccounts.filter { it.type == AccountType.INVEST && it.id in stockValues }.associate { a ->
        val got = investSeries(days, setOf(a.id), today = today)
        val out = arrayOfNulls<InvestPoint>(days.size)
        order.forEachIndexed { k, i -> out[i] = got[k] }
        a.id to out.map { it!! }
    }
}

/**
 * 存帳戶時整理投資帳戶的現金：剛打開「帳戶裡可以放現金」（或換了現金的幣別）時，填的金額就是現在的現金，
 * 之前的記錄不算進現金；關掉就清乾淨。old 是修改前的帳戶（新增是 null），nextId 是下一個可以用的 id。
 */
fun Account.withCashStart(old: Account?, nextId: Long): Account = when {
    !hasCash -> copy(holdCash = false, cashFrom = 0L, currency = if (type == AccountType.INVEST) "" else currency)
    old != null && old.hasCash && old.currency == currency -> copy(cashFrom = old.cashFrom)
    else -> copy(cashFrom = nextId)
}
