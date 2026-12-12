package tw.moneybook.app

import java.time.LocalDate
import java.time.Year

/*
 * 年度回顧（使用者 12/12，草圖 ci-out/plan_review.png）：統計 → 年最上面一張「YYYY 年度回顧」，點進去左右滑 7 張；
 * 12/15～1/31 首頁吉祥物旁邊也冒一個小泡泡（點了或關掉就不再出現，記在 Prefs.reviewSeen）。
 * 只算目前帳本（bookTxns）、排除餘額調整；支出用 spent（報銷的不算、退款扣回原本的分類），收入跟統計一樣用 incomeSum。
 * 這裡只算數字，畫面在 ui/YearReview.kt。
 */

/** 花最多的大分類（id＝-1 是未分類） */
data class YrCat(val id: Long, val name: String, val emoji: String, val color: Int, val amount: Long)

/** 一家店：去了幾次（同一組分期算一次）、一共花多少 */
data class YrShop(val name: String, val count: Int, val total: Long) {
    val avg: Long get() = if (count == 0) 0L else total / count
}

/** 沒填店名時換成「最常記的分類」：記了幾次、一共多少 */
data class YrOften(val name: String, val emoji: String, val color: Int, val count: Int, val total: Long)

/** 某個月花了多少；note 是那個月特別大的一筆（佔那個月三成以上）的叫法，沒有是空白 */
data class YrMonth(val month: Int, val spent: Long, val note: String = "")

/** 單筆最大 */
data class YrBig(val day: Long, val name: String, val amount: Long)

/** 這一年有動過的存錢目標：這一年存進去多少（拿出來的扣掉）、是不是這一年達成的、年底存到幾 % */
data class YrGoal(val name: String, val emoji: String, val color: Int, val savedInYear: Long, val reachedInYear: Boolean, val frac: Float)

/** 年度回顧的每一張（順序固定；沒有資料的那張不出現） */
enum class YrPage { COUNT, MONEY, CATS, SHOPS, OFTEN, MONTHS, GOALS, END }

data class YearReview(
    val year: Int,
    /** 記了幾筆（不算餘額調整） */
    val count: Int,
    /** 有記帳的日子 */
    val days: Int,
    /** 最長連續記了幾天 */
    val streak: Int,
    val income: Long,
    val expense: Long,
    /** 去年（今年還沒過完時是去年同一段日子）的支出；去年沒有記錄是 null，就不比 */
    val prevExpense: Long?,
    /** 今年還沒過完：跟去年「同期」比 */
    val partial: Boolean,
    /** 平均每天花多少（今年只算到今天） */
    val perDay: Long,
    val topCats: List<YrCat>,
    /** 最常去的店（最多兩家：第一名、第二名）；都沒有店名是空的 */
    val shops: List<YrShop>,
    /** 沒有店名時的替代：最常記的分類 */
    val often: YrOften?,
    /** 最省的月份（只看已經過完、有記錄的月份；跟花最多的同一個月就不寫） */
    val cheapest: YrMonth?,
    val priciest: YrMonth?,
    val biggest: YrBig?,
    val goals: List<YrGoal>,
) {
    val saved: Long get() = income - expense

    /** 比去年多花（正）或少花（負）多少；沒有去年資料是 null */
    val vsPrev: Long? get() = prevExpense?.let { expense - it }

    /** 比去年多花或少花幾 %（四捨五入）；沒有去年資料是 null */
    val vsPrevPct: Long? get() = prevExpense?.takeIf { it > 0L }?.let { Math.round((expense - it) * 100.0 / it) }

    val goalSaved: Long get() = goals.sumOf { it.savedInYear }
    val goalsReached: List<String> get() = goals.filter { it.reachedInYear }.map { it.name }

    /** 這一年要顯示哪幾張 */
    val pages: List<YrPage>
        get() = buildList {
            add(YrPage.COUNT)
            add(YrPage.MONEY)
            if (topCats.isNotEmpty()) add(YrPage.CATS)
            if (shops.isNotEmpty()) add(YrPage.SHOPS) else if (often != null) add(YrPage.OFTEN)
            if (priciest != null || biggest != null) add(YrPage.MONTHS)
            if (goals.isNotEmpty()) add(YrPage.GOALS)
            add(YrPage.END)
        }

    /** 吉祥物結語：照實際情況挑一句（金額照目前是否蓋起來顯示） */
    fun closing(): String {
        val reached = goalsReached
        val pct = vsPrevPct
        return when {
            saved > 0 && reached.isNotEmpty() ->
                "今年存下了 ${formatMoney(saved)}，「${reached.first()}」目標也達成了。明年也一起加油吧！"
            saved > 0 && pct != null && pct <= -5 ->
                "今年存下了 ${formatMoney(saved)}，還比去年少花了 ${-pct}%，好厲害！明年也一起加油吧！"
            saved > 0 && streak >= 30 ->
                "今年存下了 ${formatMoney(saved)}，還連續記了 $streak 天，真的很有毅力！明年也一起加油吧！"
            saved > 0 -> "今年存下了 ${formatMoney(saved)}，每一筆都是你認真記下來的。明年也一起加油吧！"
            income > 0 -> "今年花的比賺的多一點點，沒關係，記下來就看得清楚。明年我們一起慢慢存！"
            else -> "今年記了 $count 筆、$days 天，謝謝你一直陪我記帳。明年也一起好好記帳吧！"
        }
    }

    /** 結語時吉祥物開不開心 */
    val happy: Boolean get() = saved > 0 || income == 0L
}

/** 這筆記錄怎麼稱呼：有備註用備註第一行，沒有用店家，再沒有用分類 */
private fun AppData.yrCall(t: Txn): String =
    t.note.trim().lines().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }?.take(12)
        ?: t.shop.trim().takeIf { it.isNotEmpty() }?.take(12)
        ?: t.categoryId?.let { catMap[it]?.name } ?: "未分類"

/** 某一年的年度回顧（目前帳本）；這一年沒有任何記錄回傳 null */
fun AppData.yearReview(year: Int, today: LocalDate = LocalDate.now()): YearReview? {
    val book = bookTxns.filter { !it.adjust }
    val scope = book.filter { it.date.year == year }
    if (scope.isEmpty()) return null

    // 有記帳的日子、最長連續
    val dayList = scope.map { it.day }.distinct().sorted()
    var streak = 1
    var run = 1
    for (i in 1 until dayList.size) {
        run = if (dayList[i] == dayList[i - 1] + 1) run + 1 else 1
        if (run > streak) streak = run
    }

    val income = scope.incomeSum()
    val expense = scope.expenseSum()

    // 今年還沒過完：只算到今天，跟去年同一段日子比
    val partial = year == today.year
    val start = LocalDate.of(year, 1, 1)
    val elapsed = if (partial) today.dayOfYear else Year.of(year).length()
    val prevStart = start.minusYears(1).toEpochDay()
    val prevEnd = if (partial) minOf(today.minusYears(1).toEpochDay(), start.toEpochDay() - 1) else start.toEpochDay() - 1
    val prevAll = book.filter { it.date.year == year - 1 }
    val prevExpense = if (prevAll.isEmpty()) null else prevAll.filter { it.day in prevStart..prevEnd }.expenseSum()

    // 支出（含退款扣回）照大分類加起來
    val spends = scope.filter { it.countsAsExpense }
    val catSum = LinkedHashMap<Long, Long>()
    for (t in spends) {
        val top = statCat(t)?.let { catMap[it] }?.let { topOf(it).id } ?: -1L
        catSum[top] = (catSum[top] ?: 0L) + t.spent
    }
    val topCats = catSum.entries.filter { it.value > 0L }.sortedByDescending { it.value }.take(3).map { (id, v) ->
        val c = catMap[id]
        YrCat(id, c?.name ?: "未分類", c?.emoji ?: "img:cat_box", c?.color ?: 0, v)
    }

    // 最常去的店：只算有填店名的支出；同一組分期算去一次
    val shopTxns = scope.filter { it.type == TxType.EXPENSE && it.shop.isNotBlank() }
    val shops = shopTxns.groupBy { it.shop.trim().lowercase() }.map { (_, ts) ->
        val name = ts.groupingBy { it.shop.trim() }.eachCount().maxByOrNull { it.value }!!.key
        val visits = ts.map { t -> t.instGroup?.let { "g$it" } ?: "t${t.id}" }.distinct().size
        YrShop(name, visits, ts.sumOf { it.spent })
    }.sortedWith(compareByDescending<YrShop> { it.count }.thenByDescending { it.total }).take(2)

    // 沒有店名：換成最常記的分類（小分類）
    val often = if (shops.isNotEmpty()) null else scope.filter { it.type == TxType.EXPENSE && it.categoryId != null }
        .groupBy { it.categoryId!! }.maxWithOrNull(compareBy<Map.Entry<Long, List<Txn>>> { it.value.size }.thenBy { e -> e.value.sumOf { it.spent } })
        ?.let { (cid, ts) ->
            val c = catMap[cid]
            YrOften(c?.name ?: "未分類", c?.emoji ?: "img:cat_box", (c?.let { topOf(it) } ?: c)?.color ?: 0, ts.size, ts.sumOf { it.spent })
        }

    // 每個月花多少：最省的只看已經過完、有記錄的月份
    val byMonth = scope.groupBy { it.date.monthValue }
    fun monthOf(m: Int): YrMonth {
        val ts = byMonth[m].orEmpty()
        val sum = ts.sumOf { it.spent }
        val big = ts.filter { it.type == TxType.EXPENSE }.maxByOrNull { it.spent }
        val note = if (big != null && sum > 0 && big.spent * 10 >= sum * 3) yrCall(big) else ""
        return YrMonth(m, sum, note)
    }
    val months = byMonth.keys.sorted().map { monthOf(it) }
    val priciest = months.filter { it.spent > 0 }.maxByOrNull { it.spent }
    // 只有收入、沒有支出的月份不算「最省」（不然會寫「只花了 $0」）
    val spentMonths = spends.map { it.date.monthValue }.toSet()
    val done = months.filter { it.month in spentMonths && !(partial && it.month >= today.monthValue) }
    val cheapest = done.minByOrNull { it.spent }?.takeIf { done.size >= 2 && it.month != priciest?.month }

    val big = scope.filter { it.type == TxType.EXPENSE && it.spent > 0 }.maxWithOrNull(compareBy<Txn> { it.spent }.thenBy { -it.day })
    val biggest = big?.let { YrBig(it.day, yrCall(it), it.spent) }

    // 存錢目標（不分帳本）：這一年有存進去或拿出來的
    val yStart = start.toEpochDay()
    val yEnd = LocalDate.of(year, 12, 31).toEpochDay()
    val goalList = goals.mapNotNull { g ->
        val inYear = g.moves.filter { it.day in yStart..yEnd }
        if (inYear.isEmpty()) return@mapNotNull null
        // 照日期累加，第一次存滿那天落在這一年就算這一年達成
        var acc = 0L
        var reachedDay: Long? = null
        for (m in g.moves.sortedWith(compareBy({ it.day }, { it.id }))) {
            acc += m.amount
            if (reachedDay == null && g.target > 0 && acc >= g.target) reachedDay = m.day
        }
        val atEnd = g.moves.filter { it.day <= yEnd }.sumOf { it.amount }
        YrGoal(
            g.name, g.emoji, g.color, inYear.sumOf { it.amount },
            reachedDay != null && reachedDay in yStart..yEnd,
            if (g.target <= 0) 0f else (atEnd.toFloat() / g.target).coerceIn(0f, 1f),
        )
    }.sortedWith(compareByDescending<YrGoal> { it.reachedInYear }.thenByDescending { it.savedInYear })

    return YearReview(
        year = year, count = scope.size, days = dayList.size, streak = streak,
        income = income, expense = expense, prevExpense = prevExpense, partial = partial,
        perDay = expense / elapsed.coerceAtLeast(1),
        topCats = topCats, shops = shops, often = often,
        cheapest = cheapest, priciest = priciest, biggest = biggest, goals = goalList,
    )
}

/**
 * 首頁冒泡泡看哪一年：12/15～12/31 看今年、1 月看去年，其他時候不冒（null）。
 */
fun reviewBubbleYear(today: LocalDate): Int? = when {
    today.monthValue == 12 && today.dayOfMonth >= 15 -> today.year
    today.monthValue == 1 -> today.year - 1
    else -> null
}

/** 首頁要不要冒泡泡：在期間內、這一年還沒點過或關掉、這一年有記錄 */
fun AppData.reviewBubble(today: LocalDate = LocalDate.now()): Int? {
    val y = reviewBubbleYear(today) ?: return null
    if (prefs.reviewSeen >= y) return null
    return y.takeIf { bookTxns.any { !it.adjust && it.date.year == y } }
}
