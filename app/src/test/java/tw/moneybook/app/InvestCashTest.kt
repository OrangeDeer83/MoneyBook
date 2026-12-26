package tw.moneybook.app

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 投資帳戶的總值自動算（持股市值＋現金）、用帳戶裡的現金買賣、總資產與變化原因 */
class InvestCashTest {
    private fun day(m: Int, d: Int) = LocalDate.of(2020, m, d).toEpochDay()
    private val bank = Account(1, "銀行", "", AccountType.BANK, 100_000, 0)
    private val cathay = Account(2, "國泰證券", "", AccountType.INVEST, 0, 1)
    private val first = Account(3, "Firstrade", "", AccountType.INVEST, 0, 2)

    private fun data(vararg accs: Account) =
        Defaults.create().copy(accounts = accs.toList(), txns = emptyList(), trades = emptyList(), prices = emptyList(), rates = listOf(FxRate("USD", 32.0, day(1, 1))), nextId = 100)

    /** 記一筆買賣（和 MoneyViewModel.saveTrade 一樣的組法） */
    private fun AppData.trade(acc: Long, sym: String, day: Long, buy: Boolean, qty: Double, price: Double, fee: Long, cash: Long?, cur: String = "", rate: Double = 0.0, feeNative: Double = 0.0): AppData {
        val (link, feeTwd) = buildTradeLink(nextId, acc, sym, day, buy, qty, price, fee, cash, cur, rate, feeNative)
        val t = Trade(nextId + 1, acc, sym, "", day, buy, qty, price, feeTwd, link?.id, if (cur.isEmpty()) "TW" else "US", cur, rate)
        return copy(txns = sortTxns(txns + listOfNotNull(link)), trades = trades + t, nextId = nextId + 2)
    }

    private fun AppData.worth(id: Long) = worthOf(accMap[id]!!, balances()[id] ?: 0L)
    private fun AppData.open(id: Long, cur: String, cash: Long) = saveAccountTo(this, id, accMap[id]!!.copy(holdCash = true, currency = cur, initial = cash))

    @Test
    fun withoutTradesKeepsBalance() {
        // 從舊 App 匯入、只有餘額的投資帳戶照舊
        val d = data(bank, cathay.copy(initial = 5000))
        assertFalse(d.autoValued(d.accMap[2]!!))
        assertEquals(5000L, d.worth(2))
    }

    @Test
    fun withTradesUsesMarketValue() {
        var d = data(bank, cathay).trade(2, "0050", day(3, 2), true, 100.0, 100.0, 20, 1)
        assertEquals(10_000L, d.worth(2))
        d = d.copy(prices = listOf(PriceSnap("0050", day(3, 10), 120.0)))
        assertEquals(12_000L, d.worth(2))
        assertEquals(12_000L, d.shownBalances()[2])
        assertTrue(d.runningBalances(2).isEmpty())
        // 以前按「同步市值」留下的餘額調整不影響總值
        val old = Txn(90, 1L, TxType.INCOME, 777, null, 2, null, day(3, 5), "", emptyList(), adjust = true)
        assertEquals(12_000L, d.copy(txns = sortTxns(d.txns + old)).worth(2))
        // 不連動（快速加入庫存）也算得到，賣光是 0、不會變成負的
        assertEquals(20_000L, data(bank, cathay).trade(2, "2330", day(3, 2), true, 10.0, 2000.0, 0, null).worth(2))
        assertEquals(0L, d.trade(2, "0050", day(3, 12), false, 100.0, 130.0, 0, 1).worth(2))
    }

    @Test
    fun usdCashBuyAndSell() {
        // 之前從銀行付款買的、手動調整的都不算進現金
        var d = data(bank, first).trade(3, "VOO", day(3, 2), true, 5.0, 560.0, 0, 1, "USD", 32.0).open(3, "USD", 50_000)
        assertEquals(50_000L, d.balances()[3])
        assertEquals(5 * 560 * 32 + 500 * 32L, d.worth(3))
        // 用現金買 1 股 100、手續費 1.5
        d = d.trade(3, "VT", day(3, 3), true, 1.0, 100.0, 0, 3, "USD", 32.0, 1.5)
        assertEquals(50_000L - 10_150L, d.balances()[3])
        val link = d.txns.single { it.adjust }
        assertTrue(d.trades.last().ownCash(link))
        assertEquals(0L, link.spent)
        assertEquals(39_850L, d.runningBalances(3)["t${link.id}"])
        assertEquals(39_850L, d.balanceAt(3, day(12, 31), 1439))
        // 從銀行付款的不動現金
        val bankBuy = d.trade(3, "VT", day(3, 4), true, 1.0, 100.0, 0, 1, "USD", 32.0)
        assertEquals(39_850L, bankBuy.balances()[3])
        // 賣掉收回現金
        d = d.trade(3, "VT", day(3, 5), false, 1.0, 110.0, 0, 3, "USD", 32.0, 1.0)
        assertEquals(39_850L + 10_900L, d.balances()[3])
        // 不夠也能記：變成負的
        d = d.trade(3, "VT", day(3, 6), true, 10.0, 100.0, 0, 3, "USD", 32.0)
        assertEquals(50_750L - 100_000L, d.balances()[3])
    }

    @Test
    fun depositCountsAsCash() {
        val d = data(bank, first).open(3, "USD", 0)
        val dep = Txn(d.nextId, 1L, TxType.TRANSFER, 32_000, null, 1, 3, day(3, 2), "", emptyList(), fxAmount = 100_000)
        val e = d.copy(txns = listOf(dep), nextId = d.nextId + 1)
        assertEquals(100_000L, e.balances()[3])
        assertEquals(32_000L, e.worth(3))
        assertEquals(68_000L, e.balances()[1])
    }

    @Test
    fun twdCashAndMismatch() {
        val d = data(bank, cathay).open(2, "", 30_000)
        assertEquals(30_000L - 10_020L, d.trade(2, "0050", day(3, 2), true, 100.0, 100.0, 20, 2).balances()[2])
        assertEquals(30_000L + 9_980L, d.trade(2, "0050", day(3, 2), true, 100.0, 100.0, 0, 1).trade(2, "0050", day(3, 3), false, 100.0, 100.0, 20, 2).balances()[2])
        // 現金是美金、買台股：不能用
        assertNull(data(first).open(3, "USD", 0).accMap[3]!!.tradeCashDelta(true, 1.0, 1.0, 0, "", 0.0, 0.0))
        assertNull(cathay.tradeCashDelta(true, 1.0, 1.0, 0, "", 0.0, 0.0))
    }

    @Test
    fun switchPaymentBetweenBankAndCash() {
        // 打開現金以前從銀行付的，改成用現金：要換新的編號才算得進現金
        var d = data(bank, first).trade(3, "VOO", day(3, 2), true, 1.0, 100.0, 0, 1, "USD", 32.0).open(3, "USD", 50_000)
        val id = d.trades.single().id
        d = d.withTradeUpdated(id, day(3, 2), 1.0, 100.0, 0, 3, 32.0)!!
        assertEquals(40_000L, d.balances()[3])
        assertEquals(100_000L, d.balances()[1])
        assertEquals(1, d.txns.size)
        d = d.withTradeUpdated(id, day(3, 2), 1.0, 200.0, 0, 3, 32.0)!!
        assertEquals(30_000L, d.balances()[3])
        d = d.withTradeUpdated(id, day(3, 2), 1.0, 100.0, 0, 1, 32.0)!!
        assertEquals(50_000L, d.balances()[3])
        assertEquals(100_000L - 3_200L, d.balances()[1])
        assertEquals(d.txns.size, d.txns.map { it.id }.distinct().size)
        assertTrue(d.txns.all { it.id < d.nextId })
    }

    @Test
    fun turningOffAndEditingKeepsCashRight() {
        var d = data(bank, first).open(3, "USD", 50_000)
        val from = d.accMap[3]!!.cashFrom
        d = d.trade(3, "VT", day(3, 3), true, 1.0, 100.0, 0, 3, "USD", 32.0)
        // 只改名字：現金不變
        d = saveAccountTo(d, 3, d.accMap[3]!!.copy(name = "FT"))
        assertEquals(from, d.accMap[3]!!.cashFrom)
        assertEquals(40_000L, d.balances()[3])
        // 關掉：幣別清掉、總值只剩持股
        d = saveAccountTo(d, 3, d.accMap[3]!!.copy(holdCash = false, initial = 0))
        assertEquals("", d.accMap[3]!!.currency)
        assertEquals(3_200L, d.worth(3))
        // 外幣帳戶不受影響
        val fx = saveAccountTo(d, null, Account(0, "美金", "", AccountType.FOREIGN, 100, 9, currency = "USD"))
        assertEquals("USD", fx.accounts.last().currency)
    }

    @Test
    fun noRateStillCountsStocks() {
        val d = data(bank, cathay).trade(2, "0050", day(3, 2), true, 10.0, 100.0, 0, 1).open(2, "EUR", 10_000)
        assertEquals(1_000L, d.worth(2))
        assertNull(data(first).open(3, "EUR", 10_000).worth(3))
    }

    @Test
    fun netWorthFollowsDailyPrices() {
        // 3/2 買 100 股 @100（手續費 20）；3 月底 110、4 月底 90
        val d = data(bank, cathay).trade(2, "0050", day(3, 2), true, 100.0, 100.0, 20, 1)
            .copy(prices = listOf(PriceSnap("0050", day(3, 31), 110.0), PriceSnap("0050", day(4, 30), 90.0)))
        val (feb, mar, apr, now) = d.netWorthAt(listOf(day(2, 28), day(3, 31), day(4, 30), Long.MAX_VALUE))
        assertEquals(NetWorthPoint(100_000, 0, 0), feb)
        assertEquals(NetWorthPoint(89_980, 11_000, 0), mar)
        assertEquals(NetWorthPoint(89_980, 9_000, 0), apr)
        assertEquals(d.visibleAccounts.sumOf { d.worth(it.id)!! }, now.net)
        val r = d.netWorthReasons(YearMonth.of(2020, 3))
        assertEquals(980L, r.change)
        assertEquals(-20L, r.saved)
        assertEquals(1_000L, r.invest)
        assertEquals(0L, r.other)
        val r2 = d.netWorthReasons(YearMonth.of(2020, 4))
        assertEquals(-2_000L, r2.invest)
        assertEquals(0L, r2.other)
    }

    @Test
    fun reasonsWithOwnCash() {
        var d = data(bank, first).open(3, "USD", 50_000).trade(3, "VT", day(3, 3), true, 1.0, 100.0, 0, 3, "USD", 32.0)
        // 配息 5 美金（更新現金）
        d = d.copy(
            txns = sortTxns(d.txns + Txn(d.nextId, 1L, TxType.INCOME, 160, null, 3, null, day(3, 20), "", emptyList(), adjust = true, fxAmount = 500)),
            nextId = d.nextId + 1, prices = listOf(PriceSnap("VT", day(3, 31), 110.0, "USD")),
        )
        val r = d.netWorthReasons(YearMonth.of(2020, 3))
        assertEquals(320L + 160L, r.change)
        assertEquals(480L, r.invest)
        assertEquals(0L, r.saved)
        assertEquals(0L, r.other)
    }

    @Test
    fun codecKeepsCashAndOldDataHasNone() {
        val d = data(bank, first).open(3, "USD", 50_000)
        val back = Codec.decode(Codec.encode(d))
        assertEquals(d.accMap[3], back.accMap[3])
        assertFalse(back.accMap[1]!!.holdCash)
        assertEquals(0L, back.accMap[1]!!.cashFrom)
    }
}
