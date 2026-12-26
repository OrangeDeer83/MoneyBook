package tw.moneybook.app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import tw.moneybook.app.AppData
import tw.moneybook.app.budgetSpent
import tw.moneybook.app.isOutOfBudget
import tw.moneybook.app.CardPages
import tw.moneybook.app.CardLayout
import tw.moneybook.app.splitColumns
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.TxType
import tw.moneybook.app.Txn
import tw.moneybook.app.expenseSum
import tw.moneybook.app.formatMoney
import tw.moneybook.app.inMonth
import tw.moneybook.app.inYear
import tw.moneybook.app.incomeSum
import tw.moneybook.app.statAmount
import tw.moneybook.app.statCat
import tw.moneybook.app.trendMonthsOf
import java.time.YearMonth
import java.time.LocalDate

/** 圓餅圖的一塊 */
private data class Slice(
    val key: String,
    val label: String,
    val emoji: String,
    val color: Color,
    val amount: Long,
    val count: Int,
    val pred: (Txn) -> Boolean,
    val children: List<Slice>,
)

/** 圓餅圖依排名上色：暖色到冷色的漸層，相鄰顏色不會撞在一起 */
private val ChartSeq = listOf(
    Color(0xFFF2994A), Color(0xFFF5B42E), Color(0xFFF2CC2C), Color(0xFFC3CF45), Color(0xFF8FCB5A),
    Color(0xFF5CC98E), Color(0xFF45BFB0), Color(0xFF4FA7D9), Color(0xFF8C8FE0), Color(0xFFC28FD9),
)

private fun seqColor(i: Int): Color = ChartSeq[i % ChartSeq.size]

private fun recolor(list: List<Slice>): List<Slice> =
    list.sortedByDescending { it.amount }.mapIndexed { i, sl ->
        val c = seqColor(i)
        sl.copy(color = c, children = sl.children.map { ch -> ch.copy(color = c) })
    }

/** 依分類分組：退款算在原本那筆的分類（statCat），扣完沒有花的分類不列 */
private fun byCategory(d: AppData, list: List<Txn>, amt: (Txn) -> Long): List<Slice> {
    val groups = list.groupBy { t -> d.statCat(t)?.let { d.catMap[it] }?.let { d.topOf(it).id } ?: -1L }
    return groups.map { (topId, ts) ->
        val top = d.catMap[topId]
        val kidIds = d.childrenOf(topId).map { it.id }.toSet()
        val subs = ts.groupBy { d.statCat(it) ?: -1L }
            .filter { (cid, _) -> cid != topId }
            .map { (cid, sts) ->
                val c = d.catMap[cid]
                Slice("c$cid", c?.name ?: "未分類", c?.emoji ?: "img:cat_box", Color.Gray, sts.sumOf { amt(it) }, sts.size,
                    { t -> d.statCat(t) == cid }, emptyList())
            }
            .filter { it.amount > 0L }
        val directList = ts.filter { d.statCat(it) == topId }
        val directSum = directList.sumOf { amt(it) }
        val children = if (subs.isEmpty()) emptyList() else {
            val all = subs.toMutableList()
            if (directList.isNotEmpty() && directSum > 0L) {
                all.add(Slice("d$topId", "未細分", top?.emoji ?: "img:cat_box", Color.Gray, directSum, directList.size,
                    { t -> d.statCat(t) == topId }, emptyList()))
            }
            all.sortedByDescending { it.amount }
        }
        val pred: (Txn) -> Boolean = if (topId == -1L) ({ t -> d.statCat(t).let { it == null || d.catMap[it] == null } })
        else ({ t -> d.statCat(t).let { it == topId || (it != null && it in kidIds) } })
        Slice("t$topId", top?.name ?: "未分類", top?.emoji ?: "img:cat_box", Color.Gray, ts.sumOf { amt(it) }, ts.size, pred, children)
    }.filter { it.amount > 0L }
}

private fun byTag(list: List<Txn>, amt: (Txn) -> Long): List<Slice> {
    val m = LinkedHashMap<String, Long>()
    val n = HashMap<String, Int>()
    for (t in list) {
        val keys = if (t.tags.isEmpty()) listOf("") else t.tags
        keys.forEach { tag ->
            m[tag] = (m[tag] ?: 0L) + amt(t)
            n[tag] = (n[tag] ?: 0) + 1
        }
    }
    return m.entries.map { e ->
        val tag = e.key
        Slice(
            "g$tag", if (tag.isEmpty()) "未加標籤" else "#$tag", "img:stat_tag", Color.Gray, e.value, n[tag] ?: 0,
            if (tag.isEmpty()) ({ t -> t.tags.isEmpty() }) else ({ t -> tag in t.tags }),
            emptyList(),
        )
    }
}

/** 依期間篩選：0 月, 1 年, 2 區間, 其他 = 全部 */
fun periodFilter(list: List<Txn>, mode: Int, vm: MoneyViewModel): List<Txn> = when (mode) {
    0 -> list.inMonth(vm.month)
    1 -> list.inYear(vm.statYear)
    2 -> list.filter { it.day in vm.rangeStart..vm.rangeEnd }
    else -> list
}

/** 期間切換列：月、年或區間 */
@Composable
fun PeriodBar(vm: MoneyViewModel, mode: Int, pick: androidx.compose.runtime.MutableIntState? = null) {
    when (mode) {
        0 -> MonthSwitcher(vm.month, { vm.month = it })
        1 -> YearSwitcher(vm.statYear, { vm.statYear = it })
        2 -> RangeBar(vm, pick)
        else -> {}
    }
}

/**
 * 區間：開始、結束日期和幾個常用的區間。
 * host：正在選哪一個日期（1 起, 2 迄）由外面記著，選日期的視窗也由外面畫（RangeDialogs）；統計頁直拿、橫拿是不同的清單，
 * 放在這裡面轉方向就不見了（使用者 12/25，見 KeepDialog.kt）
 */
@Composable
fun RangeBar(vm: MoneyViewModel, host: androidx.compose.runtime.MutableIntState? = null) {
    val own = remember { mutableIntStateOf(0) }
    val st = host ?: own
    var pick by st
    val today = LocalDate.now()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CuteChip(shortDate(vm.rangeStart), false, { pick = 1 }, icon = "vec:calendar")
            Text("～", color = LocalCute.current.sub)
            CuteChip(shortDate(vm.rangeEnd), false, { pick = 2 }, icon = "vec:calendar")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val t = today.toEpochDay()
            CuteChip("近 7 天", false, { vm.setRange(t - 6, t) })
            CuteChip("近 30 天", false, { vm.setRange(t - 29, t) })
            CuteChip("近 3 個月", false, { vm.setRange(today.minusMonths(3).plusDays(1).toEpochDay(), t) })
            CuteChip("本月", false, { vm.setRange(today.withDayOfMonth(1).toEpochDay(), t) })
            CuteChip("今年", false, { vm.setRange(today.withDayOfYear(1).toEpochDay(), t) })
        }
    }
    if (host == null) RangeDialogs(vm, own)
}

@Composable
private fun RangeDialogs(vm: MoneyViewModel, st: androidx.compose.runtime.MutableIntState) {
    var pick by st
    if (pick == 1) CuteDatePickerDialog(vm.rangeStart, { vm.setRange(it, vm.rangeEnd); pick = 0 }, { pick = 0 }, "開始日期")
    if (pick == 2) CuteDatePickerDialog(vm.rangeEnd, { vm.setRange(vm.rangeStart, it); pick = 0 }, { pick = 0 }, "結束日期")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StatsScreen(vm: MoneyViewModel, onSearch: () -> Unit, onDrill: () -> Unit, onLayout: (String) -> Unit, onAsset: () -> Unit, onDay: (Long) -> Unit, onReview: (Int) -> Unit = {}) {
    val d = vm.data
    val mode = vm.statMode
    var trendN by vm::statTrendN
    val now = YearMonth.now()
    val trendMonths = remember(d, trendN, vm.month, vm.statTrendFrom, vm.statTrendTo) {
        trendMonthsOf(trendN, vm.month, d.bookTxns.minOfOrNull { it.day }?.let { YearMonth.from(LocalDate.ofEpochDay(it)) } ?: now, now, vm.statTrendFrom, vm.statTrendTo)
    }
    val cute = LocalCute.current
    val book = d.bookTxns
    // 月、年、區間共用一份排版，趨勢另一份；橫拿（寬版）是兩欄，排版跟直拿分開存（使用者 12/13）
    val wide = isWide()
    val portrait = if (mode == 3) CardPages.TREND else CardPages.PERIOD
    val page = if (wide) CardPages.landOf(portrait) ?: portrait else portrait
    val layout = vm.cardLayout(page)
    val menu = CardMenu(onHide = { vm.hideCard(page, it) }, onLayout = { onLayout(page.key) })

    // 選日期、自訂期間、切換分類的視窗放在這一層：直拿、橫拿是不同的清單，放在卡片裡轉方向就不見了（使用者 12/25）
    val rangePick = remember(mode) { mutableIntStateOf(0) }
    val monthPick = remember(mode) { mutableStateOf(false) }
    val catPick = remember(mode) { mutableStateOf(false) }
    val setTrendRange = { a: YearMonth, b: YearMonth -> vm.statTrendFrom = a; vm.statTrendTo = b; trendN = -1 }

    // 最上面這幾列固定不動（標題、搜尋、期間），下面才是可以調整排版的卡片
    val header: LazyListScope.() -> Unit = {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("統計", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
                PillSegment(listOf("月", "年", "區間", "趨勢"), mode, { vm.statMode = it })
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(cute.card).clickable(onClick = onSearch)
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalContentColor provides cute.sub) { IconGlyph("vec:search", 18.sp) }
                Spacer(Modifier.width(8.dp))
                Text("搜尋記錄：備註、分類、標籤、金額…", color = cute.sub, style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (mode == 3) {
            item {
                // 自訂那顆寫期間時比較長，放不下就換到下一行
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    CuteChip("近 6 個月", trendN == 6, { trendN = 6 })
                    CuteChip("近 12 個月", trendN == 12, { trendN = 12 })
                    CuteChip("全部", trendN == 0, { trendN = 0 })
                    CustomMonthChip(trendN < 0, vm.statTrendFrom, vm.statTrendTo, trendMonths, monthPick, setTrendRange)
                }
            }
        } else {
            item { PeriodBar(vm, mode, rangePick) }
            // 年度回顧的入口（使用者 12/12）：跟著上面選的年份，可以看以前每一年
            if (mode == 1) item(key = "yearReview") { YearReviewEntry(vm, vm.statYear, onReview) }
        }
    }

    // 照排版放卡片（l 是整頁或其中一欄）
    val trend = if (mode == 3) TrendData(book, trendMonths, trendN) else null
    val scope = if (mode == 3) emptyList() else periodFilter(book, mode, vm)
    // 預算內／外：有分類預設不算預算、或有一筆標了預算外才出現
    val usesOut = d.categories.any { it.budgetMode == 1 } || book.any { it.budgetOut == 1 }
    fun LazyListScope.cards(l: CardLayout, narrow: Boolean, cols: Int, emptyText: String = "所有卡片都隱藏了・調整排版 ›") {
        if (trend != null) {
            val t = trend
            cardRows(l, narrow, { true }, { onLayout(page.key) }, cols = cols, emptyText = emptyText) { id, half ->
                when (id) {
                    "asset" -> AssetShortcutCard(vm, half, menu, onAsset)
                    "saved" -> SavedCard(t, half, menu)
                    "savings" -> SavingsCard(t, menu)
                    "bars" -> TrendBarsCard(t, menu)
                    "months" -> MonthsCard(t, menu)
                    "catTrend" -> CatTrendCard(vm, t.months, menu, catPick)
                }
            }
        } else {
            cardRows(l, narrow, { id -> (id != "yearBars" || mode == 1) && (id != "tips" || mode != 1) && (id != "inout" || usesOut) && (id != "heat" || mode == 0) }, { onLayout(page.key) }, cols = cols, emptyText = emptyText) { id, half ->
                when (id) {
                    "tips" -> TipsCard(vm, mode, menu)
                    "sum" -> SumCard(vm, mode, scope, half, menu)
                    "inout" -> InOutCard(vm, mode, scope, half, onDrill, menu)
                    "weekday" -> WeekdayCard(vm, mode, scope, half, menu)
                    "hours" -> HoursCard(scope, half, menu)
                    "heat" -> HeatCard(vm.month, scope, onDay, menu)
                    "cat" -> CategoryCard(vm, mode, scope, onDrill, menu)
                    "yearBars" -> YearBarsCard(scope, vm.statYear, menu)
                }
            }
        }
    }

    if (mode == 2) RangeDialogs(vm, rangePick)
    if (mode == 3) {
        CustomMonthDialog(monthPick, vm.statTrendFrom, vm.statTrendTo, trendMonths, setTrendRange)
        CatTrendPick(vm, trendMonths, catPick)
    }

    // 長按圖表看數字：資訊框留著，點其他地方才收起來
    ChartPickArea(Modifier.fillMaxSize()) {
        if (!wide) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                val narrow = isNarrow(maxWidth)
                LazyColumn(
                    state = vm.statListState,
                    modifier = Modifier.fillMaxHeight().widthIn(max = CardMaxWidth).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = tabBottom(false)),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    header()
                    cards(layout, narrow, 1)
                }
            }
        } else {
            // 兩個直的併在一起，各自上下捲：靠導覽列那一欄放標題、期間；記一筆打開時另一欄往下沉、記一筆在那個位置浮上來
            val (mainL, otherL) = layout.splitColumns()
            StatColumns(
                railRight = LocalRailRight.current,
                main = {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val narrow = isNarrow(maxWidth)
                        LazyColumn(
                            state = vm.statListState, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 8.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            header()
                            // 這一欄空的、另一欄有卡片：不用跳「都隱藏了」
                            if (mainL.rows.isNotEmpty() || otherL.rows.isEmpty()) cards(mainL, narrow, 1)
                        }
                    }
                },
                other = {
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val narrow = isNarrow(maxWidth)
                        LazyColumn(
                            state = vm.statListState2, modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 8.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (otherL.rows.isNotEmpty() || mainL.rows.isNotEmpty()) cards(otherL, narrow, 1, "這一欄沒有卡片・調整排版 ›")
                        }
                    }
                },
            )
        }
    }
}

/** 收支卡片：收入、支出、結餘（半排時上下排），下面一行平均每天支出與筆數；區間多一行日期 */
@Composable
private fun SumCard(vm: MoneyViewModel, mode: Int, scope: List<Txn>, half: Boolean, menu: CardMenu) {
    val cute = LocalCute.current
    val inc = scope.incomeSum()
    val exp = scope.expenseSum()
    val today = LocalDate.now()
    // 平均每天：這個月（今年）只算到今天，其他用整個月（整年）、區間的天數
    val days = when (mode) {
        1 -> if (vm.statYear == today.year) today.dayOfYear else java.time.Year.of(vm.statYear).length()
        2 -> (vm.rangeEnd - vm.rangeStart + 1).toInt()
        else -> if (vm.month == YearMonth.from(today)) today.dayOfMonth else vm.month.lengthOfMonth()
    }.coerceAtLeast(1)
    val items = listOf(
        Triple(if (mode == 1) "全年收入" else "收入", formatMoney(inc), cute.income),
        Triple(if (mode == 1) "全年支出" else "支出", formatMoney(exp), cute.expense),
        Triple("結餘", formatMoney(inc - exp), cute.ink),
    )
    CuteCard(cardMod(half)) {
        CardTitle("收支", "sum", menu)
        if (mode == 2) {
            Text("${shortDate(vm.rangeStart)} ～ ${shortDate(vm.rangeEnd)}・共 $days 天", style = MaterialTheme.typography.labelLarge, color = cute.sub)
        }
        Spacer(Modifier.height(6.dp))
        if (half) {
            items.forEach { (l, v, c) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l, style = MaterialTheme.typography.labelMedium, color = cute.sub, modifier = Modifier.weight(1f))
                    Text(v, style = MaterialTheme.typography.titleSmall, color = c, maxLines = 1)
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items.forEach { (l, v, c) ->
                    Column(Modifier.weight(1f)) {
                        Text(l, style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        Text(v, style = MaterialTheme.typography.titleMedium, color = c)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("平均每天支出 ${formatMoney(exp / days)}・共 ${scope.size} 筆記錄", style = MaterialTheme.typography.bodySmall, color = cute.sub)
    }
}

/**
 * 預算內／外：一條分成兩段的條（預算內用支出的顏色、預算外用預算外的顏色），下面兩個金額和比例；
 * 點預算外看那些記錄；整排時多列預算外最多的 3 個大分類
 */
@Composable
private fun InOutCard(vm: MoneyViewModel, mode: Int, scope: List<Txn>, half: Boolean, onDrill: () -> Unit, menu: CardMenu) {
    val d = vm.data
    val cute = LocalCute.current
    val total = scope.expenseSum()
    val inB = d.budgetSpent(scope)
    val outB = total - inB
    val inColor = cute.expFill
    val openOut = {
        vm.drill = tw.moneybook.app.Drill("預算外", mode, { t -> t.spent > 0 && d.isOutOfBudget(t) }, { t -> t.spent })
        onDrill()
    }
    CuteCard(cardMod(half)) {
        CardTitle("預算內／外", "inout", menu)
        Spacer(Modifier.height(6.dp))
        if (total <= 0L) {
            Text("這段期間沒有支出", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            return@CuteCard
        }
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).background(cute.soft)) {
            if (inB > 0) Box(Modifier.weight(inB.toFloat()).fillMaxHeight().background(inColor))
            if (outB > 0) Box(Modifier.weight(outB.toFloat()).fillMaxHeight().background(cute.out))
        }
        Spacer(Modifier.height(8.dp))
        @Composable
        fun line(color: Color, label: String, v: Long, onClick: (() -> Unit)?) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.labelMedium, color = cute.sub, modifier = Modifier.weight(1f), maxLines = 1)
                Text(
                    "${formatMoney(v)}・${Math.round(v * 100.0 / total)}%" + if (onClick != null) " ›" else "",
                    style = MaterialTheme.typography.titleSmall, color = color, maxLines = 1,
                )
            }
        }
        line(cute.expense, "預算內", inB, null)
        line(cute.out.asText(), "預算外", outB, if (outB > 0) openOut else null)
        if (outB > 0) Text("點預算外看是哪幾筆", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(top = 2.dp))
        if (!half && outB > 0) {
            // 預算外最多的幾個大分類
            val tops = scope.filter { it.spent > 0 && d.isOutOfBudget(it) }
                .groupBy { t -> t.categoryId?.let { d.catMap[it] }?.let { d.topOf(it) } }
                .map { (c, ts) -> c to ts.sumOf { it.spent } }.sortedByDescending { it.second }.take(3)
            Spacer(Modifier.height(4.dp))
            Text("預算外主要是", style = MaterialTheme.typography.labelSmall, color = cute.sub)
            tops.forEach { (c, v) ->
                Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    CatBubble(c?.emoji ?: "img:cat_box", c?.color ?: 8, 24.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(c?.name ?: "未分類", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1)
                    Text(formatMoney(v), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

/** 分類卡片：支出／收入、依分類／標籤、報銷的切換都在這張裡面，下面是圓環圖和清單 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryCard(vm: MoneyViewModel, mode: Int, scope: List<Txn>, onDrill: () -> Unit, menu: CardMenu) {
    val d = vm.data
    val cute = LocalCute.current
    // 這些狀態存在 ViewModel：點進明細再返回時才能還原
    var kind by vm::statKind // 0 支出, 1 收入
    var group by vm::statGroup // 0 分類, 1 標籤
    var gross by vm::statGross // true = 支出含報銷的部分
    var expandedSet by vm::statExpanded
    var selected by vm::statSelected
    val type = if (kind == 0) TxType.EXPENSE else TxType.INCOME
    val amt: (Txn) -> Long = { t -> if (t.adjust) 0L else if (gross && t.type == TxType.EXPENSE) t.paid else t.statAmount }
    // 支出含退款（負的，從原本那筆的分類扣回）；收入不算「不算收入」的
    val typeOk: (Txn) -> Boolean = { t -> if (type == TxType.EXPENSE) (t.type == TxType.EXPENSE && amt(t) > 0) || t.isRefund else t.countsAsIncome && amt(t) > 0 }
    val list = scope.filter(typeOk)
    val transferFees = if (type == TxType.EXPENSE) scope.filter { it.type == TxType.TRANSFER }.sumOf { it.fee } else 0L
    val reimbGain = if (type == TxType.INCOME) scope.sumOf { it.reimbGain } else 0L
    val total = list.sumOf { amt(it) } + transferFees + reimbGain

    CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(start = 14.dp, end = 10.dp, top = 12.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PillSegment(listOf("支出", "收入"), kind, { kind = it })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CuteChip("依分類", group == 0, { group = 0 })
                    CuteChip("依標籤", group == 1, { group = 1 })
                }
            }
            Spacer(Modifier.width(4.dp))
            CardMore("cat", menu)
        }
        if (type == TxType.EXPENSE && scope.any { it.type == TxType.EXPENSE && it.reimb != 0 }) {
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("報銷：", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                CuteChip("只算自己負擔", !gross, { gross = false })
                CuteChip("含報銷全額", gross, { gross = true })
            }
        }

        if (total <= 0L) {
            EmptyHint(d.prefs.mascot, "這段期間沒有${if (kind == 0) "支出" else "收入"}記錄")
            return@CuteCard
        }
        val base = if (group == 0) byCategory(d, list, amt) else byTag(list, amt)
        val extra = ArrayList<Slice>()
        if (transferFees > 0) {
            val n = scope.count { it.type == TxType.TRANSFER && it.fee > 0 }
            extra.add(Slice("fee", "轉帳手續費", "img:stat_atm", Color.Gray, transferFees, n, { t -> t.type == TxType.TRANSFER && t.fee > 0 }, emptyList()))
        }
        if (reimbGain > 0) {
            val n = scope.count { it.reimbGain > 0 }
            extra.add(Slice("gain", "報銷回饋", "img:stat_cashback", Color.Gray, reimbGain, n, { t -> t.reimbGain > 0 }, emptyList()))
        }
        val slices = recolor(base + extra)
        val sel = slices.getOrNull(selected)
        Spacer(Modifier.height(12.dp))
        LabeledDonut(
            labels = slices.map { it.label },
            colors = slices.map { it.color },
            values = slices.map { it.amount },
            selected = selected,
            onSelect = { selected = if (it == selected) -1 else it },
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (sel != null) {
                    Text(iconLabel(sel.emoji, sel.label), style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    Text(formatMoney(sel.amount), style = MaterialTheme.typography.titleMedium, color = sel.color)
                    Text(
                        String.format("%.1f%%・%d 筆", sel.amount * 100.0 / total, sel.count),
                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                    )
                } else {
                    Text(if (kind == 0) "總支出" else "總收入", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    Text(formatMoney(total), style = MaterialTheme.typography.titleLarge)
                    Text(
                        if (group == 1) "標籤可重複計算" else "點圓餅看細節",
                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        val onOpen: (Slice) -> Unit = { sl ->
            val base2: (Txn) -> Boolean = if (sl.key == "fee" || sl.key == "gain") sl.pred else ({ t: Txn -> typeOk(t) && sl.pred(t) })
            val useAmt: (Txn) -> Long = when (sl.key) {
                "fee" -> ({ t: Txn -> t.fee })
                "gain" -> ({ t: Txn -> t.reimbGain })
                else -> amt
            }
            // 支出分類（大分類或子分類）點進去，上面多一張近 12 個月走勢；未細分、未分類、標籤、手續費沒有
            val catId = if (type != TxType.EXPENSE || group != 0) null else when (sl.key.firstOrNull()) {
                't', 'c' -> sl.key.drop(1).toLongOrNull()?.takeIf { d.catMap.containsKey(it) }
                else -> null
            }
            vm.drill = tw.moneybook.app.Drill(iconLabel(sl.emoji, sl.label), mode, base2, useAmt, catId)
            onDrill()
        }
        slices.forEach { s ->
            val open = s.key in expandedSet
            SliceRow(s, total, big = true, open = open, onOpen = { onOpen(s) },
                onToggle = if (s.children.isNotEmpty()) ({ expandedSet = if (open) expandedSet - s.key else expandedSet + s.key }) else null)
            if (open) {
                s.children.forEach { c ->
                    Box(Modifier.padding(start = 30.dp)) {
                        SliceRow(c, s.amount, big = false, open = false, onOpen = { onOpen(c) }, onToggle = null)
                    }
                }
            }
        }
    }
}

/** 每月收支（只有年）：12 個月的收入、支出長條 */
@Composable
private fun YearBarsCard(scope: List<Txn>, year: Int, menu: CardMenu) {
    val cute = LocalCute.current
    val exp = scope.expenseSum()
    val months = (1..12).map { YearMonth.of(year, it) }
    val incs = months.map { m -> scope.inMonth(m).incomeSum() }
    val exps = months.map { m -> scope.inMonth(m).expenseSum() }
    val now = YearMonth.now()
    CuteCard(Modifier.fillMaxWidth()) {
        CardTitle("每月收支", "yearBars", menu)
        Spacer(Modifier.height(10.dp))
        PairBars(
            labels = (1..12).map { "$it" },
            a = incs,
            b = exps,
            colorA = cute.incFill,
            colorB = cute.expFill,
            highlight = if (now.year == year) now.monthValue - 1 else -1,
            titles = (1..12).map { "$year 年 $it 月" },
            key = "yearBars",
        )
        Spacer(Modifier.height(6.dp))
        Legend()
        val activeMonths = exps.count { it > 0 }
        if (activeMonths > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "平均每月支出 ${formatMoney(exp / activeMonths)}・最高是 ${exps.indexOf(exps.max()) + 1} 月",
                style = MaterialTheme.typography.bodySmall,
                color = cute.sub,
            )
        }
    }
}

/** 統計列表的一列：點名稱看這一類的所有記錄；右邊的箭頭展開子分類 */
@Composable
private fun SliceRow(s: Slice, total: Long, big: Boolean, open: Boolean, onOpen: () -> Unit, onToggle: (() -> Unit)?) {
    val cute = LocalCute.current
    val pct = if (total > 0) s.amount * 100.0 / total else 0.0
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.width(4.dp))
        CatBubble(s.emoji, 0, if (big) 38.dp else 30.dp)
        Spacer(Modifier.width(10.dp))
        Column(
            Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).clickable(onClick = onOpen).padding(vertical = 4.dp, horizontal = 2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (big) iconLabel(s.emoji, s.label) else s.label,
                    style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
                Spacer(Modifier.width(6.dp))
                Text(String.format("%.1f%%", pct), style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Text("  ›", color = cute.sub, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        formatMoney(s.amount),
                        fontWeight = if (big) FontWeight.SemiBold else FontWeight.Normal,
                        style = if (big) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
                    )
                    Text("${s.count} 筆", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                }
            }
            Spacer(Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth(0.72f)) {
                RatioBar((s.amount.toFloat() / total.toFloat().coerceAtLeast(1f)), s.color, thick = big)
            }
        }
        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
            if (onToggle != null) {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onToggle),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(if (open) AppIcons.ChevronUp else AppIcons.ChevronDown, contentDescription = if (open) "收合" else "展開子分類", tint = cute.sub)
                }
            }
        }
    }
}

@Composable
private fun Legend() {
    val cute = LocalCute.current
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(cute.incFill))
            Text(" 收入", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(cute.expFill))
            Text(" 支出", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        }
    }
}

/** 趨勢頁的資料：這幾個月每個月的收入、支出、結餘與累積；preset＝6、12 是「近 N 個月」，0 全部、-1 自訂 */
private class TrendData(book: List<Txn>, val months: List<YearMonth>, preset: Int) {
    val end: YearMonth = months.last()
    val n: Int = months.size
    /** 句子開頭：「近 6 個月」，全部、自訂寫「這 14 個月」 */
    val lead: String = if (preset > 0) "近 $n 個月" else "這 $n 個月"
    val incs: List<Long> = months.map { book.inMonth(it).incomeSum() }
    val exps: List<Long> = months.map { book.inMonth(it).expenseSum() }
    val nets: List<Long> = months.indices.map { incs[it] - exps[it] }
    val cumulative: List<Long> = nets.runningReduce { acc, v -> acc + v }
    val labels: List<String> = trendLabels(months)
    // 長按圖表時資訊框的標題
    val titles: List<String> = months.map { "${it.year} 年 ${it.monthValue} 月" }
}

/** 總資產捷徑：現在的總資產、比上個月，點了進總資產頁 */
@Composable
private fun AssetShortcutCard(vm: MoneyViewModel, half: Boolean, menu: CardMenu, onAsset: () -> Unit) {
    val cute = LocalCute.current
    val d = vm.data
    val s = androidx.compose.runtime.remember(d) { d.assetSummary() }
    CuteCard(cardMod(half), onClick = onAsset) {
        CardTitle("總資產", "asset", menu)
        Text(formatMoney(s.now), style = MaterialTheme.typography.titleLarge, color = if (s.now < 0) cute.expense else cute.ink)
        s.vsLastMonth?.let { v ->
            Text("比上個月 ${signedMoney(v)}", style = MaterialTheme.typography.bodySmall, color = if (v >= 0) cute.income else cute.expense)
        }
        Spacer(Modifier.height(4.dp))
        Text("看變化 ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.End))
    }
}

/** 這個月存下（預設隱藏）：這個月的結餘、近 n 個月一共存下多少 */
@Composable
private fun SavedCard(t: TrendData, half: Boolean, menu: CardMenu) {
    val cute = LocalCute.current
    val net = t.nets.last()
    val saved = t.cumulative.last()
    CuteCard(cardMod(half)) {
        CardTitle(if (t.end == YearMonth.now()) "這個月存下" else "${t.end.monthValue} 月存下", "saved", menu)
        Text(
            if (net >= 0) formatMoney(net) else "多花了 ${formatMoney(-net)}",
            style = MaterialTheme.typography.titleLarge, color = if (net >= 0) cute.income else cute.expense,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            if (saved >= 0) "${t.lead}一共 ${formatMoney(saved)}" else "${t.lead}多花了 ${formatMoney(-saved)}",
            style = MaterialTheme.typography.bodySmall, color = cute.sub,
        )
    }
}

@Composable
private fun SavingsCard(t: TrendData, menu: CardMenu) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth()) {
        CardTitle("存錢趨勢", "savings", menu, icon = "img:ui_savings")
        val saved = t.cumulative.last()
        Text(
            if (saved >= 0) "${t.lead}一共存下 ${formatMoney(saved)}" else "${t.lead}一共多花了 ${formatMoney(-saved)}",
            style = MaterialTheme.typography.bodyMedium,
            color = if (saved >= 0) cute.income else cute.expense,
        )
        Spacer(Modifier.height(12.dp))
        SavingsLine(t.labels, t.cumulative, t.nets, titles = t.titles, incs = t.incs, exps = t.exps)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 14.dp, height = 4.dp).clip(CircleShape).background(cute.fill))
                Text(" 累積存款", style = MaterialTheme.typography.labelMedium, color = cute.sub)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(width = 14.dp, height = 4.dp).clip(CircleShape).background(cute.accent2))
                Text(" 每月結餘", style = MaterialTheme.typography.labelMedium, color = cute.sub)
            }
        }
        val best = t.nets.indices.maxByOrNull { t.nets[it] }
        if (best != null && t.nets[best] > 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                "存最多的是 ${t.months[best].monthValue} 月，存了 ${formatMoney(t.nets[best])}",
                style = MaterialTheme.typography.bodySmall, color = cute.sub,
            )
        }
    }
}

@Composable
private fun TrendBarsCard(t: TrendData, menu: CardMenu) {
    val cute = LocalCute.current
    val n = t.n
    CuteCard(Modifier.fillMaxWidth()) {
        CardTitle("${t.lead}收支", "bars", menu)
        Text("${t.months.first().year}/${t.months.first().monthValue} ～ ${t.end.year}/${t.end.monthValue}", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        Spacer(Modifier.height(12.dp))
        PairBars(t.labels, t.incs, t.exps, cute.incFill, cute.expFill, highlight = n - 1, titles = t.titles, key = "trendBars")
        Spacer(Modifier.height(6.dp))
        Legend()
        val exps = t.exps
        val active = exps.count { it > 0 }
        if (active > 0) {
            Spacer(Modifier.height(8.dp))
            val avg = exps.sum() / active
            Text("平均每月支出 ${formatMoney(avg)}", style = MaterialTheme.typography.bodyMedium)
            val last = exps[n - 1]
            val prev = if (n >= 2) exps[n - 2] else 0L
            if (prev > 0) {
                val diff = last - prev
                // 自訂期間不一定到這個月：寫成「2 月比 1 月」
                val head = if (t.end == YearMonth.now()) "這個月比上個月" else "${t.end.monthValue} 月比 ${t.end.minusMonths(1).monthValue} 月"
                Text(
                    if (diff <= 0) "${head}少花 ${formatMoney(-diff)}，很棒喔！" else "${head}多花 ${formatMoney(diff)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (diff <= 0) cute.income else cute.expense,
                )
            }
        }
    }
}

/** 每月明細：新到舊，每個月一列（收、支、結餘），放在同一張卡片裡 */
@Composable
private fun MonthsCard(t: TrendData, menu: CardMenu) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth()) {
        CardTitle("每月明細", "months", menu)
        t.months.indices.reversed().forEach { i ->
            val m = t.months[i]
            val net = t.nets[i]
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${m.year}/${m.monthValue}", modifier = Modifier.width(70.dp), style = MaterialTheme.typography.labelLarge)
                Column(Modifier.weight(1f)) {
                    Text("收 ${formatMoney(t.incs[i])}", color = cute.income, style = MaterialTheme.typography.bodySmall)
                    Text("支 ${formatMoney(t.exps[i])}", color = cute.expense, style = MaterialTheme.typography.bodySmall)
                }
                Text(formatMoney(net), fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End)
            }
            if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(cute.soft))
        }
    }
}
