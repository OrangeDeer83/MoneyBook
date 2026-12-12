package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** 年度回顧（使用者 12/12，草圖 ci-out/plan_review.png）：7 張的數字、沒資料就跳過、首頁泡泡的期間 */
class YearReviewTest {
    private val base = Defaults.create()
    private val acc = base.accounts.first().id
    private val cats = base.topCategories(TxType.EXPENSE)
    private val food = cats[0]
    private val traffic = cats[1]
    private val shop = cats[2]
    private val salary = base.topCategories(TxType.INCOME).first()
    private var nid = 9000L
    private fun day(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).toEpochDay()
    private val endOf2026 = LocalDate.of(2027, 1, 10)

    private fun exp(day: Long, amount: Long, cat: Category = food, note: String = "", shopName: String = "", bookId: Long = base.currentBook.id) =
        Txn(nid++, bookId, TxType.EXPENSE, amount, cat.id, acc, null, day, note, emptyList(), shop = shopName)
    private fun inc(day: Long, amount: Long) = Txn(nid++, base.currentBook.id, TxType.INCOME, amount, salary.id, acc, null, day, "", emptyList())

    private fun data(vararg t: Txn, goals: List<Goal> = emptyList()): AppData =
        base.copy(txns = sortTxns(t.toList()), goals = goals, nextId = 99999)

    @Test
    fun noRecordsNoReview() {
        assertNull(data(exp(day(2025, 3, 1), 100)).yearReview(2026, endOf2026))
        // 只有餘額調整也不算
        val adj = exp(day(2026, 3, 1), 500).copy(adjust = true)
        assertNull(data(adj).yearReview(2026, endOf2026))
    }

    @Test
    fun countDaysAndLongestStreak() {
        val r = data(
            exp(day(2026, 1, 1), 100), exp(day(2026, 1, 1), 50), exp(day(2026, 1, 2), 80), exp(day(2026, 1, 3), 60),
            exp(day(2026, 5, 10), 100), exp(day(2026, 5, 11), 100),
            inc(day(2026, 6, 1), 1000),
            // 餘額調整不算筆數、不算天數；別的年份、別的帳本也不算
            exp(day(2026, 1, 4), 999).copy(adjust = true),
            exp(day(2025, 12, 31), 100),
            exp(day(2026, 1, 4), 100, bookId = 424242L),
        ).yearReview(2026, endOf2026)!!
        assertEquals(7, r.count)
        assertEquals(6, r.days)
        assertEquals(3, r.streak)
    }

    @Test
    fun incomeExpenseSavedAndVsLastYear() {
        val r = data(
            inc(day(2026, 1, 5), 50_000), exp(day(2026, 2, 1), 9_000), exp(day(2026, 8, 1), 9_000),
            exp(day(2025, 6, 1), 20_000),
        ).yearReview(2026, endOf2026)!!
        assertEquals(50_000L, r.income)
        assertEquals(18_000L, r.expense)
        assertEquals(32_000L, r.saved)
        assertEquals(-2_000L, r.vsPrev)
        assertEquals(-10L, r.vsPrevPct)
        assertFalse(r.partial)
        // 2026 年 365 天
        assertEquals(18_000L / 365, r.perDay)
        // 沒有去年資料就不比
        val first = data(exp(day(2026, 2, 1), 9_000)).yearReview(2026, endOf2026)!!
        assertNull(first.vsPrev)
        assertNull(first.vsPrevPct)
    }

    @Test
    fun thisYearComparesSamePeriodLastYear() {
        val today = LocalDate.of(2026, 6, 30)
        val r = data(
            exp(day(2026, 3, 1), 3_000),
            exp(day(2025, 3, 1), 2_000), exp(day(2025, 10, 1), 50_000),
        ).yearReview(2026, today)!!
        assertTrue(r.partial)
        // 去年只算到 6/30：$2,000，今年多花 $1,000（+50%）
        assertEquals(2_000L, r.prevExpense)
        assertEquals(50L, r.vsPrevPct)
        assertEquals(3_000L / today.dayOfYear, r.perDay)
    }

    @Test
    fun spentNotAmountAndRefundsAndReimb() {
        val lunch = exp(day(2026, 4, 1), 1_000)
        // 報銷 $400：只算 $600
        val reimb = exp(day(2026, 4, 2), 1_000, traffic).withItems(listOf(ReimbItem("Hua", 400)))
        // 退款 $300 扣回原本那筆的分類（餐飲）
        val refund = Txn(nid++, base.currentBook.id, TxType.INCOME, 300, salary.id, acc, null, day(2026, 4, 3), "", emptyList(), refundOf = lunch.id)
        val r = data(lunch, reimb, refund).yearReview(2026, endOf2026)!!
        assertEquals(1_300L, r.expense)
        assertEquals(listOf(food.id to 700L, traffic.id to 600L), r.topCats.map { it.id to it.amount })
        assertEquals(0L, r.income)
    }

    @Test
    fun topThreeCategories() {
        val r = data(
            exp(day(2026, 1, 1), 500, food), exp(day(2026, 1, 2), 300, traffic), exp(day(2026, 1, 3), 900, shop),
            exp(day(2026, 1, 4), 100, cats[3]),
        ).yearReview(2026, endOf2026)!!
        assertEquals(listOf(shop.name, food.name, traffic.name), r.topCats.map { it.name })
        assertEquals(listOf(900L, 500L, 300L), r.topCats.map { it.amount })
    }

    @Test
    fun favouriteShopsOnlyNamedOnes() {
        val r = data(
            exp(day(2026, 1, 1), 50, shopName = "7-ELEVEN"), exp(day(2026, 1, 2), 70, shopName = "7-eleven "),
            exp(day(2026, 1, 3), 60, shopName = "7-ELEVEN"),
            exp(day(2026, 2, 1), 300, shopName = "全聯"), exp(day(2026, 2, 2), 200, shopName = "全聯"),
            exp(day(2026, 3, 1), 5_000, shopName = "IKEA"),
            exp(day(2026, 3, 2), 9_999), exp(day(2026, 3, 3), 9_999), exp(day(2026, 3, 4), 9_999),
        ).yearReview(2026, endOf2026)!!
        assertEquals(2, r.shops.size)
        assertEquals("7-ELEVEN", r.shops[0].name)
        assertEquals(3, r.shops[0].count)
        assertEquals(180L, r.shops[0].total)
        assertEquals(60L, r.shops[0].avg)
        assertEquals("全聯", r.shops[1].name)
        assertNull(r.often)
        assertTrue(YrPage.SHOPS in r.pages)
        assertFalse(YrPage.OFTEN in r.pages)
    }

    @Test
    fun installmentCountsAsOneVisit() {
        val g = 777L
        val parts = (1..3).map { i ->
            exp(day(2026, i, 5), 1_000, shopName = "燦坤").copy(instGroup = g, instIndex = i, instTotal = 3)
        }
        val r = data(*parts.toTypedArray()).yearReview(2026, endOf2026)!!
        assertEquals(1, r.shops[0].count)
        assertEquals(3_000L, r.shops[0].total)
    }

    @Test
    fun noShopNamesFallsBackToMostOftenCategory() {
        val r = data(
            exp(day(2026, 1, 1), 50, food), exp(day(2026, 1, 2), 60, food), exp(day(2026, 1, 3), 5_000, shop),
        ).yearReview(2026, endOf2026)!!
        assertTrue(r.shops.isEmpty())
        assertEquals(food.name, r.often!!.name)
        assertEquals(2, r.often!!.count)
        assertEquals(110L, r.often!!.total)
        assertTrue(YrPage.OFTEN in r.pages)
        assertFalse(YrPage.SHOPS in r.pages)
    }

    @Test
    fun cheapestPriciestBiggest() {
        val r = data(
            exp(day(2026, 2, 1), 2_000), exp(day(2026, 2, 3), 400),
            exp(day(2026, 7, 12), 18_900, traffic, note = "機票"), exp(day(2026, 7, 20), 3_000),
            exp(day(2026, 9, 1), 5_000),
            // 3 月只有收入：不算最省的月份
            inc(day(2026, 3, 5), 30_000),
        ).yearReview(2026, endOf2026)!!
        assertEquals(2, r.cheapest!!.month)
        assertEquals(2_400L, r.cheapest!!.spent)
        assertEquals(7, r.priciest!!.month)
        assertEquals(21_900L, r.priciest!!.spent)
        // 那個月特別大的一筆寫在後面
        assertEquals("機票", r.priciest!!.note)
        assertEquals(18_900L, r.biggest!!.amount)
        assertEquals("機票", r.biggest!!.name)
        assertEquals(day(2026, 7, 12), r.biggest!!.day)
    }

    @Test
    fun thisMonthNotYetOverIsNotCheapest() {
        val today = LocalDate.of(2026, 12, 16)
        val r = data(exp(day(2026, 10, 1), 3_000), exp(day(2026, 11, 1), 5_000), exp(day(2026, 12, 1), 100))
            .yearReview(2026, today)!!
        assertEquals(10, r.cheapest!!.month)
        assertEquals(11, r.priciest!!.month)
        // 只有一個月：不寫最省的
        val one = data(exp(day(2026, 10, 1), 3_000)).yearReview(2026, endOf2026)!!
        assertNull(one.cheapest)
        assertEquals(10, one.priciest!!.month)
    }

    @Test
    fun goalsSavedAndReachedThisYear() {
        val phone = Goal(1, "新手機", target = 30_000, moves = listOf(
            GoalMove(11, day(2025, 12, 1), acc, 10_000),
            GoalMove(12, day(2026, 3, 1), acc, 25_000),
        ))
        val trip = Goal(2, "日本旅遊", target = 60_000, moves = listOf(
            GoalMove(13, day(2026, 5, 1), acc, 20_000),
            GoalMove(14, day(2026, 6, 1), acc, -5_000),
        ))
        val old = Goal(3, "舊目標", target = 1_000, moves = listOf(GoalMove(15, day(2024, 1, 1), acc, 1_000)))
        val r = data(exp(day(2026, 1, 1), 100), goals = listOf(trip, phone, old)).yearReview(2026, endOf2026)!!
        assertEquals(listOf("新手機", "日本旅遊"), r.goals.map { it.name })
        assertEquals(listOf("新手機"), r.goalsReached)
        assertEquals(25_000L + 15_000L, r.goalSaved)
        assertEquals(0.25f, r.goals[1].frac, 0.001f)
        assertTrue(YrPage.GOALS in r.pages)
        // 沒有目標就跳過那張
        val none = data(exp(day(2026, 1, 1), 100), goals = listOf(old)).yearReview(2026, endOf2026)!!
        assertFalse(YrPage.GOALS in none.pages)
    }

    @Test
    fun pagesSkipWhatIsMissing() {
        // 只有收入：沒有分類、店、月份那幾張
        val r = data(inc(day(2026, 1, 5), 1_000)).yearReview(2026, endOf2026)!!
        assertEquals(listOf(YrPage.COUNT, YrPage.MONEY, YrPage.END), r.pages)
    }

    @Test
    fun closingPicksTheRightLine() {
        Money.hidden = false
        val goal = Goal(1, "新手機", target = 1_000, moves = listOf(GoalMove(11, day(2026, 3, 1), acc, 1_000)))
        val reached = data(inc(day(2026, 1, 5), 50_000), exp(day(2026, 2, 1), 10_000), goals = listOf(goal)).yearReview(2026, endOf2026)!!
        assertEquals("今年存下了 $40,000，「新手機」目標也達成了。明年也一起加油吧！", reached.closing())
        val less = data(inc(day(2026, 1, 5), 50_000), exp(day(2026, 2, 1), 10_000), exp(day(2025, 2, 1), 20_000)).yearReview(2026, endOf2026)!!
        assertEquals("今年存下了 $40,000，還比去年少花了 50%，好厲害！明年也一起加油吧！", less.closing())
        val over = data(inc(day(2026, 1, 5), 5_000), exp(day(2026, 2, 1), 10_000)).yearReview(2026, endOf2026)!!
        assertTrue(over.closing().startsWith("今年花的比賺的多"))
        assertFalse(over.happy)
        // 金額蓋起來
        Money.hidden = true
        try {
            assertEquals("今年存下了 $***，「新手機」目標也達成了。明年也一起加油吧！", reached.closing())
        } finally {
            Money.hidden = false
        }
    }

    @Test
    fun homeBubbleWindowAndSeen() {
        assertNull(reviewBubbleYear(LocalDate.of(2026, 12, 14)))
        assertEquals(2026, reviewBubbleYear(LocalDate.of(2026, 12, 15)))
        assertEquals(2026, reviewBubbleYear(LocalDate.of(2027, 1, 31)))
        assertNull(reviewBubbleYear(LocalDate.of(2027, 2, 1)))
        val d = data(exp(day(2026, 3, 1), 100))
        assertEquals(2026, d.reviewBubble(LocalDate.of(2026, 12, 20)))
        assertEquals(2026, d.reviewBubble(LocalDate.of(2027, 1, 3)))
        // 點過或關掉：這一年不再冒
        val seen = d.copy(prefs = d.prefs.copy(reviewSeen = 2026))
        assertNull(seen.reviewBubble(LocalDate.of(2027, 1, 3)))
        // 那一年沒有記錄不冒
        assertNull(d.reviewBubble(LocalDate.of(2025, 12, 20)))
    }

    @Test
    fun reviewSeenSurvivesSaveAndOldDataDefaultsToZero() {
        val d = data(exp(day(2026, 3, 1), 100)).let { it.copy(prefs = it.prefs.copy(reviewSeen = 2026)) }
        val back = Codec.decode(Codec.encode(d))
        assertEquals(2026, back.prefs.reviewSeen)
        val old = org.json.JSONObject(Codec.encode(d)).apply { getJSONObject("prefs").remove("reviewSeen") }.toString()
        assertEquals(0, Codec.decode(old).prefs.reviewSeen)
    }

    @Test
    fun shareOnlyOpensTheCacheShareFolder() {
        // 存成圖片分享：FileProvider 不對外、只開放暫存資料夾的 share/（單元測試的工作資料夾是 app/）
        val m = java.io.File("src/main/AndroidManifest.xml").readText()
        val p = m.substringAfter("androidx.core.content.FileProvider").substringBefore("</provider>")
        assertTrue(p.contains("android:exported=\"false\""))
        assertTrue(p.contains("android:grantUriPermissions=\"true\""))
        assertTrue(p.contains("\${applicationId}.share"))
        val paths = java.io.File("src/main/res/xml/share_paths.xml").readText()
        assertEquals(listOf("<cache-path name=\"share\" path=\"share/\" />"), Regex("<[a-z-]+-path[^>]*>").findAll(paths).map { it.value }.toList())
        assertFalse(m.contains("android.permission.WRITE_EXTERNAL_STORAGE"))
    }
}
