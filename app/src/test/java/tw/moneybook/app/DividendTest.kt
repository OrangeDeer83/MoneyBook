package tw.moneybook.app

import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 股息、股利：現金股利記成收入、股票股利只加股數、含股利的報酬率（使用者 12/26） */
class DividendTest {
    private fun day(m: Int, d: Int) = LocalDate.of(2020, m, d).toEpochDay()
    private val bank = Account(1, "國泰銀行", "", AccountType.BANK, 100_000, 0)
    private val cathay = Account(2, "國泰證券", "", AccountType.INVEST, 0, 1)
    private val first = Account(3, "Firstrade", "", AccountType.INVEST, 0, 2, holdCash = true, currency = "USD")

    private fun trade(id: Long, acc: Long, sym: String, day: Long, buy: Boolean, qty: Double, price: Double, cur: String = "", rate: Double = 0.0) =
        Trade(id, acc, sym, "", day, buy, qty, price, 0L, null, if (cur.isEmpty()) "TW" else "US", cur, rate)

    private fun data(vararg ts: Trade) = Defaults.create().copy(
        accounts = listOf(bank, cathay, first), txns = emptyList(), trades = ts.toList(), prices = emptyList(),
        rates = listOf(FxRate("USD", 32.0, day(1, 1))), nextId = 100,
    )

    private fun cashDiv(day: Long, gross: Double, fee: Double = 0.0, qty: Double = 1000.0, sym: String = "0056") =
        Dividend(0L, 2, sym, "元大高股息", day, false, qty, gross / qty, gross, fee)

    private val hold = trade(10, 2, "0056", day(3, 2), true, 1000.0, 36.0)

    @Test
    fun cashDividendIsIncomeAndCountsInReturn() {
        val d = data(hold).withDividendSaved(cashDiv(day(7, 1), 1200.0, 10.0), 1)!!
        val t = d.txns.single()
        assertEquals(TxType.INCOME, t.type)
        assertEquals(1190L, t.amount)
        assertEquals(DIVIDEND_CAT, d.catMap[t.categoryId]!!.name)
        assertEquals("元大高股息 0056", t.note)
        assertEquals(101_190L, d.balances()[1])
        assertEquals(1190L, d.txns.incomeSum())
        assertEquals(1190L, d.portfolio(2).dividend)
        // 成本、市值、未實現損益都不變
        val p = d.portfolio(2).positions.single()
        assertEquals(36_000L, p.cost)
        assertEquals(0L, p.gain)
        assertEquals(1190.0 / 36_000, p.totalPct, 1e-9)
        val r = d.divReturn(setOf(2L), "0056")
        assertEquals(1190L, r.total)
        assertEquals(1190L, r.allDiv)
        // 第二次用同一個分類、id 不重複
        val e = d.withDividendSaved(cashDiv(day(10, 1), 500.0), 1)!!
        assertEquals(d.categories.size, e.categories.size)
        assertEquals(1690L, e.portfolio().dividend)
        val ids = e.txns.map { it.id } + e.dividends.map { it.id } + e.categories.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.all { it < e.nextId })
    }

    @Test
    fun editKeepsCategoryAndTagsAndDeleteRemovesIncome() {
        var d = data(hold).withDividendSaved(cashDiv(day(7, 1), 1200.0), 1)!!
        val v = d.dividends.single()
        val other = d.categories.first { it.kind == TxType.INCOME && it.name == "投資" }.id
        d = d.copy(txns = d.txns.map { it.copy(categoryId = other, tags = listOf("存股"), note = "自己寫的") })
        val e = d.withDividendSaved(v.copy(gross = 1300.0, fee = 10.0, day = day(7, 5)), 1)!!
        val t = e.txns.single()
        assertEquals(v.txnId, t.id)
        assertEquals(1290L, t.amount)
        assertEquals(day(7, 5), t.day)
        assertEquals(other, t.categoryId)
        assertEquals(listOf("存股"), t.tags)
        assertEquals("自己寫的", t.note)
        // 改成不存進帳戶：收入拿掉，還是算在報酬裡
        val n = e.withDividendSaved(e.dividends.single(), null)!!
        assertTrue(n.txns.isEmpty())
        assertNull(n.dividends.single().txnId)
        assertEquals(1290L, n.portfolio().dividend)
        val x = e.withDividendRemoved(v.id)!!
        assertTrue(x.txns.isEmpty() && x.dividends.isEmpty())
    }

    @Test
    fun badInputIsRefused() {
        val d = data(hold)
        assertNull(d.withDividendSaved(cashDiv(day(7, 1), 0.0), 1))
        assertNull(d.withDividendSaved(cashDiv(day(7, 1), 10.0, 10.0), 1))
        assertNull(d.withDividendSaved(cashDiv(day(7, 1), 10.0).copy(currency = "USD"), 1))
        assertNull(d.withDividendSaved(Dividend(0L, 2, "0056", "", day(7, 1), true, 0.0), null))
        assertNull(d.withDividendSaved(cashDiv(day(7, 1), 10.0).copy(accountId = 99), 1))
    }

    @Test
    fun usdDividendGoesIntoOwnCash() {
        val d = data(trade(10, 3, "VOO", day(3, 2), true, 10.0, 500.0, "USD", 30.0))
        assertEquals(3L, d.defaultDividendAccount(first, "USD"))
        assertEquals(1L, d.defaultDividendAccount(cathay, ""))
        // 每股 1.7 × 10 股＝17.00，預扣 30%＝5.10，收到 11.90 美元
        assertEquals(1700L, dividendGross(1.7, 10.0, "USD"))
        val v = Dividend(0L, 3, "VOO", "", day(7, 1), false, 10.0, 1.7, 17.0, 5.1, "USD", 32.0)
        assertEquals(1190L, v.netMinor)
        assertEquals(381L, v.netTwd)   // 11.9 × 32＝380.8
        val e = d.withDividendSaved(v, 3)!!
        assertEquals(1190L, e.balances()[3])
        assertEquals(381L, e.txns.single().amount)
        assertEquals(1190L, e.txns.single().fxAmount)
        // 改存進台幣帳戶：換成台幣、重新編號
        val f = e.withDividendSaved(e.dividends.single(), 1)!!
        assertEquals(100_381L, f.balances()[1])
        assertEquals(0L, f.balances()[3])
        assertNotEquals(e.txns.single().id, f.txns.single().id)
        assertEquals(0L, f.txns.single().fxAmount)
    }

    @Test
    fun stockDividendAddsSharesOnly() {
        val d = data(trade(10, 2, "2330", day(3, 2), true, 10.0, 900.0)).copy(prices = listOf(PriceSnap("2330", day(8, 1), 1000.0)))
        val e = d.withDividendSaved(Dividend(0L, 2, "2330", "", day(7, 1), true, 1.0), 1)!!
        assertTrue(e.txns.isEmpty())
        val p = e.portfolio(2).positions.single()
        assertEquals(11.0, p.qty, 1e-9)
        assertEquals(9000L, p.cost)
        assertEquals(818.18, p.avgPrice, 0.01)
        assertEquals(11_000L, p.value)
        assertEquals(0L, e.portfolio(2).dividend)
        assertEquals(10.0, e.sharesAt(2, "2330", day(6, 30)), 1e-9)
        assertEquals(11.0, e.sharesAt(2, "2330", day(7, 1)), 1e-9)
        // 投資成效的折線：配股那天起股數變多、投入的錢不變
        val (a, b) = e.investSeries(listOf(day(6, 30), day(7, 1)), today = day(12, 1))
        assertEquals(9000L, a.value)
        assertEquals(9900L, b.value)
        assertEquals(a.flow, b.flow)
        assertEquals(a.cost, b.cost)
        // 配到的股可以賣；買進改少、配股改少到不夠賣都不行
        val s = e.copy(trades = e.trades + trade(50, 2, "2330", day(9, 1), false, 11.0, 1000.0))
        assertTrue(s.portfolio(2).positions.isEmpty())
        assertFalse(s.priceTargets(day(12, 1)).single().held)
        assertTrue(e.priceTargets(day(12, 1)).single().held)
        assertNull(s.withTradeUpdated(10, day(3, 2), 9.0, 900.0, 0, null))
        assertNotNull(s.withTradeUpdated(10, day(3, 2), 10.0, 910.0, 0, null))
        assertNull(s.withDividendSaved(s.dividends.single().copy(qty = 0.5), null))
        assertNotNull(s.withDividendSaved(s.dividends.single().copy(qty = 2.0), null))
    }

    @Test
    fun soldSharesTakeTheirDividendsAway() {
        // 領了 1,200，之後賣掉一半：還持有的只算 600；全部賣光後總共還是領了 1,200
        val d = data(hold, trade(11, 2, "0056", day(8, 1), false, 500.0, 40.0)).withDividendSaved(cashDiv(day(7, 1), 1200.0), 1)!!
        val p = d.portfolio(2).positions.single()
        assertEquals(1200L, p.dividend)
        assertEquals(600L, p.divHeld)
        val r = d.divReturn(setOf(2L))
        assertEquals(600L, r.div)
        assertEquals(1200L, r.allDiv)
        val all = d.copy(trades = d.trades + trade(12, 2, "0056", day(9, 1), false, 500.0, 40.0))
        assertTrue(all.portfolio(2).positions.isEmpty())
        assertEquals(1200L, all.portfolio(2).dividend)
        assertEquals(0L, all.divReturn(setOf(2L)).div)
        // 賣掉一半以後才入帳（用原本的 1,000 股算的）：只算還持有的一半
        assertEquals(1200L, d.withDividendSaved(cashDiv(day(8, 20), 1200.0), 1)!!.portfolio(2).positions.single().divHeld)
    }

    @Test
    fun grossRounding() {
        // 台幣不到 1 元捨去；小數不會因為浮點數少 1
        assertEquals(1234L, dividendGross(1.2345, 1000.0, ""))
        assertEquals(290L, dividendGross(0.29, 1000.0, ""))
        assertEquals(124L, dividendGross(0.1236, 10.0, "USD"))
    }

    @Test
    fun renameHoldingMovesDividends() {
        val d = data(hold).withDividendSaved(cashDiv(day(7, 1), 1200.0), 1)!!.renameHolding(2, "0056", "0050", "元大50", "TW")
        assertEquals("0050", d.dividends.single().symbol)
        assertEquals(1200L, d.portfolio(2).positions.single().dividend)
    }

    @Test
    fun netWorthCountsDividendAsSaved() {
        val d = data(hold).withDividendSaved(cashDiv(day(7, 1), 1200.0), 1)!!
        val r = d.netWorthReasons(YearMonth.of(2020, 7), LocalDate.of(2020, 12, 1))
        assertEquals(1200L, r.saved)
        assertEquals(1200L, r.change)
        assertEquals(0L, r.invest)
    }

    @Test
    fun backupKeepsDividendsAndOldBackupsStillLoad() {
        val d = data(hold).withDividendSaved(cashDiv(day(7, 1), 1200.0, 10.0), 1)!!
            .withDividendSaved(Dividend(0L, 2, "0056", "", day(7, 2), true, 5.0), null)!!
        val back = Codec.decode(Codec.encode(d))
        assertEquals(d.dividends, back.dividends)
        assertEquals(d.nextId, back.nextId)
        // 沒有股利的資料不會多寫欄位，讀舊備份就是空的
        assertFalse(Codec.encode(data(hold)).contains("\"dividends\""))
        assertTrue(Codec.decode(Codec.encode(data(hold))).dividends.isEmpty())
    }
}
