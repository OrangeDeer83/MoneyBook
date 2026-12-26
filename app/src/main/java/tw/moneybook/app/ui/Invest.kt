package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import tw.moneybook.app.Currencies
import tw.moneybook.app.avgCost
import tw.moneybook.app.formatFx
import tw.moneybook.app.rateOf
import tw.moneybook.app.rateText
import kotlin.math.roundToLong
import tw.moneybook.app.Account
import tw.moneybook.app.AccountType
import tw.moneybook.app.isForeign
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Markets
import tw.moneybook.app.Position
import tw.moneybook.app.Trade
import tw.moneybook.app.formatMoney
import tw.moneybook.app.portfolio
import tw.moneybook.app.priceText
import tw.moneybook.app.qtyText
import tw.moneybook.app.tradeAmount
import tw.moneybook.app.fmt
import tw.moneybook.app.dividendSum
import tw.moneybook.app.flowIn
import tw.moneybook.app.hasCash
import tw.moneybook.app.ownCash
import tw.moneybook.app.tradeCashDelta
import tw.moneybook.app.twdValue
import java.time.LocalDate

/** 損益文字：+1,234（+5.6%） */
internal fun gainText(gain: Long, pct: Double?): String {
    val sign = if (gain > 0) "+" else if (gain < 0) "−" else ""
    val money = formatMoney(kotlin.math.abs(gain)).replace("-", "")
    val p = if (pct != null) "（$sign${String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(pct) * 100)}%）" else ""
    return "$sign$money$p"
}

/** 持股總覽：市值、未實現損益，下面一行小字是成本與已實現損益；cash 是帳戶裡的現金（沒放現金是 null，不顯示）；extra 接在卡片最下面（投資帳戶頁放買進、賣出等按鈕） */
@Composable
internal fun PortfolioSummary(pf: tw.moneybook.app.Portfolio, cash: String? = null, cashNegative: Boolean = false, extra: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit = {}) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text("持股市值", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Text(formatMoney(pf.value), style = MaterialTheme.typography.headlineSmall)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("未實現損益", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Text(
                    gainText(pf.gain, if (pf.cost > 0L) pf.gain.toDouble() / pf.cost else null),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (pf.gain >= 0L) cute.income else cute.expense,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Box(Modifier.fillMaxWidth().height(1.dp).background(cute.soft))
        Spacer(Modifier.height(6.dp))
        // 成本與已實現損益：次要資訊，一行小字
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("成本", style = MaterialTheme.typography.labelMedium, color = cute.sub)
            Spacer(Modifier.width(6.dp))
            Text(formatMoney(pf.cost), style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.weight(1f))
            Text("已實現損益", style = MaterialTheme.typography.labelMedium, color = cute.sub)
            Spacer(Modifier.width(6.dp))
            Text(
                gainText(pf.realized, null), style = MaterialTheme.typography.bodyMedium,
                color = if (pf.realized >= 0L) cute.income else cute.expense,
            )
        }
        if (pf.dividend > 0L) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("已領股利", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Spacer(Modifier.weight(1f))
                Text(gainText(pf.dividend, null), style = MaterialTheme.typography.bodyMedium, color = cute.income)
            }
        }
        if (cash != null) {
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(1.dp).background(cute.soft))
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("現金", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.width(8.dp))
                Text(
                    cash, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                    color = if (cashNegative) cute.expense else cute.ink, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f),
                )
            }
        }
        extra()
    }
}

/** 持股的「已領股利 NT$3,570・含股利 +15.5%」 */
@Composable
private fun DividendLine(p: Position) {
    val pct = p.totalPct * 100
    Text(
        "已領股利 ${formatMoney(p.dividend)}" +
            if (p.cost > 0L) "・含股利 ${if (pct >= 0.0) "+" else "−"}${String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(pct))}%" else "",
        style = MaterialTheme.typography.bodySmall, color = LocalCute.current.income,
    )
}

/** 一筆買賣記錄（投資帳戶頁、持股頁共用）：往左滑刪除，點了修改 */
@Composable
private fun TradeRow(vm: MoneyViewModel, t: Trade, onClick: () -> Unit) {
    val cute = LocalCute.current
    SwipeRow(onDelete = { vm.deleteTrade(t.id) }) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card)
                .clickable { onClick() }
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (t.buy) "買" else "賣", style = MaterialTheme.typography.labelMedium,
                color = if (t.buy) cute.expense else cute.income,
                modifier = Modifier.clip(CircleShape).background((if (t.buy) cute.expense else cute.income).copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (t.name.isNotBlank()) "${t.name} ${t.symbol}" else t.symbol, style = MaterialTheme.typography.bodyLarge, maxLines = 1)
                Text("${qtyText(t.qty)} 股 @ ${unitPrice(t.price, t.currency)}", style = MaterialTheme.typography.bodySmall, color = cute.sub, maxLines = 1)
                // 日期、匯率、手續費放第二行小字
                Text(
                    dayLabel(t.day) +
                        (if (t.currency.isNotEmpty() && t.rate > 0.0) "・匯率 ${rateText(t.rate)}" else "") +
                        if (t.fee > 0) "・手續費 ${formatMoney(t.fee)}" else "",
                    style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1,
                )
            }
            Text(formatMoney(tradeAmount(t.qty, t.price * (if (t.currency.isNotEmpty() && t.rate > 0.0) t.rate else 1.0))), fontWeight = FontWeight.SemiBold)
        }
    }
}

/** 投資帳戶的持股區：總覽、投資成效、持股列表（點了打開持股頁）、買進／賣出／記股利、買賣與股利記錄；有放現金的帳戶多了現金、存入現金、更新現金 */
@Composable
fun InvestSection(vm: MoneyViewModel, a: Account, onDeposit: () -> Unit = {}, onAdjustCash: () -> Unit = {}, onHolding: (String) -> Unit = {}) {
    val d = vm.data
    val cute = LocalCute.current
    val pf = remember(d) { d.portfolio(a.id) }
    val balance = remember(d) { d.balances()[a.id] ?: 0L }
    val trades = remember(d) { d.trades.filter { it.accountId == a.id }.sortedWith(compareByDescending<Trade> { it.day }.thenByDescending { it.id }) }
    val divs = remember(d) { d.dividends.filter { it.accountId == a.id } }
    val rows = remember(trades, divs) { holdingRows(trades, divs) }
    // 對話框：trade＝買進／賣出（tradeBuy 決定預設），price＝改現價
    var dialog by remember { mutableStateOf("") }
    var tradeBuy by remember { mutableStateOf(true) }
    var tradeSymbol by remember { mutableStateOf("") }
    // 點買賣記錄修改的那一筆
    var editTrade by remember { mutableStateOf<Trade?>(null) }
    var editDiv by remember { mutableStateOf<tw.moneybook.app.Dividend?>(null) }
    // 從連動的轉帳「前往修改」過來：打開那一筆買賣的修改視窗
    LaunchedEffect(vm.openTradeEdit, trades) {
        val id = vm.openTradeEdit ?: return@LaunchedEffect
        val t = trades.firstOrNull { it.id == id } ?: return@LaunchedEffect
        vm.openTradeEdit = null
        editTrade = t
        dialog = "tradeEdit"
    }
    // 從股利的那筆收入「前往修改」過來
    LaunchedEffect(vm.openDivEdit, divs) {
        val id = vm.openDivEdit ?: return@LaunchedEffect
        val v = divs.firstOrNull { it.id == id } ?: return@LaunchedEffect
        vm.openDivEdit = null
        editDiv = v
        dialog = "divEdit"
    }

    // 已同意上網抓價、而且這個帳戶有持股 3 天以上沒更新，打開這一頁時自動抓一次這個帳戶的（每個月就會有幾次價格當代表）
    // 天數跟同意視窗的說明共用 PRICE_STALE_DAYS
    LaunchedEffect(a.id) {
        val today = LocalDate.now().toEpochDay()
        if (d.prefs.priceFetch && vm.autoFetched.add(a.id) && pf.positions.any { today - it.priceDay >= tw.moneybook.app.PRICE_STALE_DAYS }) vm.refreshPrices(silent = true, accountId = a.id)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val cashTwd = if (a.hasCash && a.isForeign) d.twdValue(a, balance) else null
        PortfolioSummary(
            pf,
            cash = if (a.hasCash) a.fmt(balance) + (cashTwd?.let { "（約 ${formatMoney(it)}）" } ?: "") else null,
            cashNegative = balance < 0L,
        ) {
            Spacer(Modifier.height(8.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CuteChip("買進", false, { tradeBuy = true; tradeSymbol = ""; dialog = "trade" })
                CuteChip("賣出", false, { tradeBuy = false; tradeSymbol = pf.positions.firstOrNull()?.symbol ?: ""; dialog = "trade" })
                if (trades.isNotEmpty()) CuteChip("記股利", false, { dialog = "div" })
                if (pf.positions.isNotEmpty()) {
                    CuteChip(
                        if (vm.fetching) "抓價中…" else "抓最新價格", false,
                        {
                            when {
                                vm.fetching -> {}
                                d.prefs.priceFetch -> { vm.refreshPrices(accountId = a.id) }
                                else -> { dialog = "fetchAsk" }
                            }
                        },
                    )
                }
                if (a.hasCash) {
                    CuteChip("存入現金", false, onDeposit)
                    CuteChip("更新現金", false, onAdjustCash)
                }
                // 還沒有持股時，下面有大一點的「已經有股票了？」卡片，這裡不重複放
                if (pf.positions.isNotEmpty()) CuteChip("快速加入庫存", false, { dialog = "quick" })
            }
        }

        // 投資成效折線（有買賣記錄才有）
        if (trades.isNotEmpty()) InvestTrendCard(vm, "acc:${a.id}", "投資成效", setOf(a.id), hideShort = true)

        if (pf.positions.isEmpty()) {
            Text("還沒有持股，按「買進」記錄第一筆。", style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(horizontal = 4.dp))
            // 初次使用：已經持有的股票一次填進來，不用一筆一筆記買進
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.soft).clickable { dialog = "quick" }.padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text("已經有股票了？", style = MaterialTheme.typography.titleMedium)
                Text("一次把現有的持股加進來（不用一筆一筆記買進）", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                Text("快速加入庫存", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
        val today = LocalDate.now().toEpochDay()
        pf.positions.forEach { p ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card)
                    .clickable { onHolding(p.symbol) }.padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                // 第一行：名稱、市場標籤，右邊是台幣市值
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // 左邊（名稱＋標籤）吃掉剩下的寬度，市值固定貼右邊
                    Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (p.name.isNotBlank()) "${p.name} ${p.symbol}" else p.symbol,
                            style = MaterialTheme.typography.bodyLarge, maxLines = 1, modifier = Modifier.weight(1f, fill = false),
                        )
                        if (p.market.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                Markets.label(p.market), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clip(CircleShape).background(cute.soft).padding(horizontal = 6.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(formatMoney(p.value), fontWeight = FontWeight.SemiBold)
                }
                // 第二行：損益緊貼在市值下面（價格日期不是今天才標在左邊）
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (p.priceDay != today) {
                        Text("價格 ${LocalDate.ofEpochDay(p.priceDay).let { "${it.monthValue}/${it.dayOfMonth}" }}", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        gainText(p.gain, if (p.cost > 0L) p.gainPct else null),
                        style = MaterialTheme.typography.labelMedium,
                        color = if (p.gain >= 0L) cute.income else cute.expense,
                    )
                }
                // 第三行：股數、均價 → 現價（整排寬度，不會換行）
                Text(
                    "${qtyText(p.qty)} 股・均價 ${unitPrice(p.avgPrice, p.currency)} → 現價 ${unitPrice(p.price, p.currency)}",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
                if (p.dividend > 0L) DividendLine(p)
                if (p.symbol in vm.priceFailed) {
                    Text("抓不到價格，目前用的是舊價格；請確認市場與代號，或點這一列手動輸入", style = MaterialTheme.typography.labelSmall, color = cute.expense)
                }
            }
        }
        // 外幣單價的說明只寫一次
        val fxCodes = pf.positions.map { it.currency }.filter { it.isNotEmpty() }.distinct()
        if (fxCodes.isNotEmpty()) {
            Text(
                "單價是 ${fxCodes.joinToString("、")}；市值、成本、損益用目前匯率換成台幣（" +
                    fxCodes.joinToString("、") { c -> "$c ${rateText(pf.positions.first { it.currency == c }.rate)}" } + "）。",
                style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (pf.positions.isNotEmpty() && d.prefs.priceFetch) {
            Text(
                "價格來自 Yahoo Finance，只會送出代號。點這裡關閉網路抓價。",
                style = MaterialTheme.typography.labelSmall, color = cute.sub,
                modifier = Modifier.clickable { vm.setPriceFetch(false); vm.toast("已關閉網路抓價") }.padding(horizontal = 4.dp, vertical = 4.dp),
            )
        }

        if (rows.isNotEmpty()) {
            Text("買賣與股利記錄", style = MaterialTheme.typography.labelLarge, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            rows.take(30).forEach { r ->
                r.trade?.let { t -> TradeRow(vm, t) { editTrade = t; dialog = "tradeEdit" } }
                r.div?.let { v -> DividendRow(vm, v) { editDiv = v; dialog = "divEdit" } }
            }
            if (rows.size > 30) Text("只顯示最近 30 筆", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp))
        }
    }

    FetchReportDialog(vm)

    when (dialog) {
        "trade" -> TradeDialog(
            vm = vm, a = a, held = pf.positions, initialBuy = tradeBuy, initialSymbol = tradeSymbol,
            onDismiss = { dialog = "" },
        )
        "quick" -> QuickHoldingsDialog(vm = vm, a = a, onClose = { dialog = "" })
        "div" -> DividendDialog(vm, a, "", onDismiss = { dialog = "" })
        "divEdit" -> editDiv?.let { v -> DividendDialog(vm, a, v.symbol, v, onDismiss = { dialog = "" }) }
        "tradeEdit" -> editTrade?.let { t ->
            TradeDialog(
                vm = vm, a = a, held = pf.positions, initialBuy = t.buy, initialSymbol = t.symbol, edit = t,
                onDismiss = { dialog = "" },
            )
        }
        "fetchAsk" -> NetConsentDialog(
            "上網抓最新價格？", "開啟並抓價",
            onConfirm = { vm.setPriceFetch(true); dialog = ""; vm.refreshPrices(accountId = a.id) },
            onDismiss = { dialog = "" },
            lead = "按「開啟並抓價」會先抓這個帳戶持股的價格（只送出這個帳戶持股的代號）。",
        )
    }
}

/**
 * 抓價結果（投資帳戶頁和帳戶總覽的「更新全部價格」共用）：有問題的用警示色放最上面、一定全部列出
 * （紅：沒抓到；橘：和上次的價格差超過 30%，見 FetchResult.bigMove）；其他成功的只列市值最大的 3 檔，點「全部列出」才展開。
 */
@Composable
fun FetchReportDialog(vm: MoneyViewModel) {
    val cute = LocalCute.current
    vm.fetchReport?.let { rep ->
        val failed = rep.filter { !it.ok }
        val jumps = rep.filter { it.bigMove }
        val fine = rep.filter { it.ok && !it.bigMove }.sortedByDescending { it.value }
        var showAll by remember(rep) { mutableStateOf(false) }
        fun label(r: tw.moneybook.app.FetchResult) = if (r.name.isNotBlank()) "${r.name} ${r.symbol}" else r.symbol
        AlertDialog(
            onDismissRequest = { vm.fetchReport = null },
            title = { Text("抓價結果") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (failed.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cute.expense.copy(alpha = 0.12f)).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("沒抓到 ${failed.size} 檔", style = MaterialTheme.typography.titleSmall, color = cute.expense)
                            // 原因：大家都一樣（例如網路不通、Yahoo 擋了）就寫在最上面一次；不一樣的寫在各檔下面
                            val reasons = failed.map { it.reason }.distinct()
                            val common = reasons.singleOrNull()?.takeIf { it.isNotBlank() }
                            if (common != null) Text("原因：$common", style = MaterialTheme.typography.bodyMedium, color = cute.ink)
                            failed.forEach { r ->
                                Text(label(r) + if (r.market.isNotBlank()) "（${Markets.label(r.market)}）" else "", style = MaterialTheme.typography.bodyMedium, color = cute.expense)
                                if (common == null && r.reason.isNotBlank()) Text(r.reason, style = MaterialTheme.typography.bodySmall, color = cute.sub)
                            }
                            Text(
                                "請確認市場和代號對不對（例如韓股要選「韓股」、日股代號不用加 .T），或點持股那一列手動輸入現價。也可能是網路不通。",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub,
                            )
                        }
                    }
                    if (jumps.isNotEmpty()) {
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cute.accent2.copy(alpha = 0.3f)).padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("價格變動很大 ${jumps.size} 檔（請確認）", style = MaterialTheme.typography.titleSmall, color = cute.ink)
                            jumps.forEach { r ->
                                val pct = Math.round((r.price!! / r.prev!! - 1.0) * 100.0)
                                val day = LocalDate.ofEpochDay(r.prevDay)
                                Text(label(r), style = MaterialTheme.typography.bodyMedium, color = cute.ink)
                                Text(
                                    "上次 ${day.monthValue}/${day.dayOfMonth} ${unitPrice(r.prev, r.currency)} → ${unitPrice(r.price, r.currency)}（${if (pct > 0) "+" else ""}$pct%）",
                                    style = MaterialTheme.typography.bodySmall, color = cute.ink,
                                )
                            }
                            Text(
                                "和上次的價格差超過 30%：可能選錯市場、或股票分割／合併。價格還是先套用了，不對的話點持股那一列改。",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub,
                            )
                        }
                    }
                    if (fine.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                if (failed.isEmpty() && jumps.isEmpty()) "${fine.size} 檔都更新了" else "其他 ${fine.size} 檔都更新了",
                                style = MaterialTheme.typography.titleSmall, color = cute.income,
                            )
                            if (fine.size > 3 && !showAll) Text("市值最大的幾檔：", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                            (if (showAll) fine else fine.take(3)).forEach { r ->
                                Row(Modifier.fillMaxWidth()) {
                                    Text(label(r), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                    Text(unitPrice(r.price ?: 0.0, r.currency), style = MaterialTheme.typography.bodyMedium, color = cute.sub)
                                }
                            }
                            if (fine.size > 3 && !showAll) {
                                SoftButton("還有 ${fine.size - 3} 檔　全部列出 ▾", { showAll = true }, compact = true)
                            }
                            Text("價格是各檔最後一筆成交價（休市時是上一個交易日的收盤價），已經套用到持股的現價。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { vm.fetchReport = null }) { Text("關閉") } },
        )
    }
}

/**
 * 一檔持股的頁面（投資帳戶頁點持股進來）：總覽（市值、股數、現價、均價、損益）、這一檔的投資成效、
 * 更新現價／編輯／買進／賣出／記股利，和這一檔的買賣與股利記錄。已經賣光的也能看（只剩記錄和折線）。
 */
@Composable
fun HoldingScreen(vm: MoneyViewModel, accountId: Long, symbol: String, onBack: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    // 編輯改了代號就跟著換
    var sym by rememberSaveable { mutableStateOf(symbol) }
    val a = d.accMap[accountId]
    if (a == null) {
        SubPage(symbol, onBack) { EmptyHint(d.prefs.mascot, "找不到這個帳戶") }
        return
    }
    val pf = remember(d) { d.portfolio(accountId) }
    val p = pf.positions.firstOrNull { it.symbol == sym }
    val trades = remember(d, sym) { d.trades.filter { it.accountId == accountId && it.symbol == sym }.sortedWith(compareByDescending<Trade> { it.day }.thenByDescending { it.id }) }
    val divs = remember(d, sym) { d.dividends.filter { it.accountId == accountId && it.symbol == sym } }
    val rows = remember(trades, divs) { holdingRows(trades, divs) }
    val name = p?.name ?: trades.firstOrNull()?.name ?: ""
    val pfDiv = remember(divs) { d.dividendSum(setOf(accountId), sym) }
    var dialog by remember { mutableStateOf("") }
    var tradeBuy by remember { mutableStateOf(true) }
    var editTrade by remember { mutableStateOf<Trade?>(null) }
    var editDiv by remember { mutableStateOf<tw.moneybook.app.Dividend?>(null) }
    SubPage(if (name.isNotBlank()) "$name $sym" else sym, onBack) {
        ChartPickArea(Modifier.fillMaxSize()) {
            androidx.compose.foundation.lazy.LazyColumn(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        if (p == null) {
                            Text("這一檔已經賣光了", style = MaterialTheme.typography.titleMedium)
                            Text("下面還留著買賣與股利記錄和以前的成效。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                            if (pfDiv > 0L) Text("已領股利 ${formatMoney(pfDiv)}", style = MaterialTheme.typography.bodySmall, color = cute.income)
                            Spacer(Modifier.height(8.dp))
                            ChipRow { CuteChip("記股利", false, { dialog = "div" }) }
                            return@CuteCard
                        }
                        Row(verticalAlignment = Alignment.Top) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("市值", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                                    if (p.market.isNotBlank()) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            Markets.label(p.market), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.clip(CircleShape).background(cute.soft).padding(horizontal = 6.dp, vertical = 1.dp),
                                        )
                                    }
                                }
                                Text(formatMoney(p.value), style = MaterialTheme.typography.headlineSmall)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("未實現損益", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                                Text(
                                    gainText(p.gain, if (p.cost > 0L) p.gainPct else null), style = MaterialTheme.typography.titleMedium,
                                    color = if (p.gain >= 0L) cute.income else cute.expense,
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(Modifier.fillMaxWidth().height(1.dp).background(cute.soft))
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${qtyText(p.qty)} 股・均價 ${unitPrice(p.avgPrice, p.currency)} → 現價 ${unitPrice(p.price, p.currency)}",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        Text(
                            "成本 ${formatMoney(p.cost)}・價格日期 ${LocalDate.ofEpochDay(p.priceDay).let { "${it.monthValue}/${it.dayOfMonth}" }}" +
                                if (p.currency.isNotEmpty()) "・匯率 ${rateText(p.rate)}" else "",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        if (p.dividend > 0L) DividendLine(p)
                        if (p.symbol in vm.priceFailed) {
                            Text("抓不到價格，目前用的是舊價格；請確認市場與代號，或按「更新現價」手動輸入", style = MaterialTheme.typography.labelSmall, color = cute.expense)
                        }
                        Spacer(Modifier.height(8.dp))
                        ChipRow {
                            CuteChip("更新現價", false, { dialog = "price" })
                            CuteChip("編輯", false, { dialog = "holding" })
                            CuteChip("買進", false, { tradeBuy = true; dialog = "trade" })
                            CuteChip("賣出", false, { tradeBuy = false; dialog = "trade" })
                            CuteChip("記股利", false, { dialog = "div" })
                        }
                    }
                }
                if (rows.isNotEmpty()) {
                    item { InvestTrendCard(vm, "holding:$accountId:$sym", "這一檔的成效", setOf(accountId), sym, hideShort = true) }
                    item { Text("這一檔的買賣與股利記錄", style = MaterialTheme.typography.labelLarge, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) }
                    items(rows.size, key = { rows[it].id }) { i ->
                        rows[i].trade?.let { t -> TradeRow(vm, t) { editTrade = t; dialog = "tradeEdit" } }
                        rows[i].div?.let { v -> DividendRow(vm, v) { editDiv = v; dialog = "divEdit" } }
                    }
                }
            }
        }
    }
    when (dialog) {
        "price" -> p?.let {
            PriceDialog(
                p = it,
                onConfirm = { price -> vm.setPrice(it.symbol, price, currency = it.currency); dialog = "" },
                onEdit = { dialog = "holding" },
                onDismiss = { dialog = "" },
            )
        }
        "holding" -> p?.let {
            EditHoldingDialog(
                p = it, others = pf.positions.filter { o -> o.symbol != it.symbol }, rateOf = { c -> d.rateOf(c) },
                onSave = { s, n, market, rate -> vm.editHolding(accountId, it.symbol, s, n, market, rate); sym = s.trim().uppercase().ifEmpty { sym }; dialog = "" },
                onDismiss = { dialog = "" },
            )
        }
        "trade" -> TradeDialog(vm = vm, a = a, held = pf.positions, initialBuy = tradeBuy, initialSymbol = sym, onDismiss = { dialog = "" })
        "div" -> DividendDialog(vm, a, sym, onDismiss = { dialog = "" })
        "divEdit" -> editDiv?.let { v -> DividendDialog(vm, a, v.symbol, v, onDismiss = { dialog = "" }) }
        "tradeEdit" -> editTrade?.let { t ->
            TradeDialog(vm = vm, a = a, held = pf.positions, initialBuy = t.buy, initialSymbol = t.symbol, edit = t, onDismiss = { dialog = "" })
        }
    }
}

/** 單價文字：外幣前面加幣別符號（US$500.00），台幣維持原樣（120.50） */
internal fun unitPrice(price: Double, currency: String): String =
    if (currency.isEmpty()) (if (tw.moneybook.app.Money.twd == "$") "" else tw.moneybook.app.Money.twd) + priceText(price)
    else Currencies.of(currency).symbol + priceText(price)

/** 手動改某檔的現價（記成今天的價格） */
@Composable
private fun PriceDialog(p: Position, onConfirm: (Double) -> Unit, onEdit: () -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(priceText(p.price).replace(",", "")) }
    val price = text.toDoubleOrNull()
    val tries = rememberNeedTries()
    val need = firstNeed(if (price == null || price <= 0.0) Need("price", "請輸入大於 0 的價格") else null)
    val nv = NeedView(need, tries.count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("更新現價") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (p.name.isNotBlank()) "${p.name} ${p.symbol}" else p.symbol, style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(
                    text, { text = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    label = { Text(if (p.currency.isNotEmpty()) "今天的價格（${p.currency}）" else "今天的價格") }, singleLine = true,
                    isError = nv.on("price"), supportingText = nv.supporting("price"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    visualTransformation = ThousandsVisual,
                    modifier = Modifier.fillMaxWidth(),
                )
                SoftButton("編輯", onEdit, Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton(onClick = { if (need != null || price == null) tries.count++ else onConfirm(price) }) { Text("更新") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 修改一檔持股的名稱、代號、市場（打錯了要改）：這個帳戶這檔的所有買賣一起改。
 * 市場可以換成不同幣別的（例如台股選成美股）：單價的數字不變、改用新幣別解讀，要填匯率重算台幣成本。
 */
@Composable
private fun EditHoldingDialog(
    p: Position, others: List<Position>, rateOf: (String) -> Double?,
    onSave: (symbol: String, name: String, market: String, rate: Double) -> Unit, onDismiss: () -> Unit,
) {
    val cute = LocalCute.current
    var symbol by remember { mutableStateOf(p.symbol) }
    var name by remember { mutableStateOf(p.name) }
    var market by remember { mutableStateOf(p.market) }
    val sym = symbol.trim().uppercase()
    val newCur = if (market.isBlank()) p.currency else Markets.currencyOf(market)
    val curChanged = newCur != p.currency
    var rateInput by remember { mutableStateOf("") }
    var rateTouched by remember { mutableStateOf(false) }
    // 換成外幣市場時，匯率預設用目前匯率（沒有就空著要自己填）
    LaunchedEffect(newCur) {
        if (!rateTouched) rateInput = if (curChanged && newCur.isNotEmpty()) rateOf(newCur)?.let { rateText(it) } ?: "" else ""
    }
    val rate = rateInput.toDoubleOrNull() ?: 0.0
    val merge = others.firstOrNull { it.symbol == sym }
    val tries = rememberNeedTries()
    val need = firstNeed(
        if (sym.isEmpty()) Need("symbol", "請輸入代號") else null,
        if (curChanged && newCur.isNotEmpty() && rate <= 0.0) Need("rate", "請輸入匯率（1 $newCur = 幾元台幣）") else null,
    )
    val nv = NeedView(need, tries.count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("修改持股") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("市場（決定怎麼抓價）", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Markets.all.forEach { (code, label) -> CuteChip(label, market == code, { market = code; rateTouched = false }) }
                }
                OutlinedTextField(
                    symbol, { symbol = it.filter { c -> c.isLetterOrDigit() || c == '.' || c == '-' }.take(12) },
                    label = { Text("代號") }, singleLine = true,
                    isError = nv.on("symbol"), supportingText = nv.supporting("symbol"),
                    modifier = Modifier.fillMaxWidth().needInView(nv, "symbol"),
                )
                OutlinedTextField(
                    name, { name = it.take(16) }, label = { Text("名稱（選填）") },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                if (curChanged && newCur.isNotEmpty()) {
                    OutlinedTextField(
                        rateInput, { rateInput = it.filter { c -> c.isDigit() || c == '.' }.take(10); rateTouched = true },
                        label = { Text("匯率（1 $newCur = 幾元台幣）") }, singleLine = true,
                        isError = nv.on("rate"), supportingText = nv.supporting("rate"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth().needInView(nv, "rate"),
                    )
                }
                if (curChanged) {
                    Text(
                        if (newCur.isEmpty()) "市場換成台股：原本的單價數字改當台幣，不再用匯率換算。已經記好的轉帳金額不會變。"
                        else "市場換成 $newCur 計價：原本的單價數字改當 $newCur，成本用上面的匯率換成台幣重算。已經記好的轉帳金額不會變。",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub,
                    )
                }
                Text(
                    if (merge != null) "這個帳戶已經有「${merge.symbol}」，改成同一個代號會把兩檔合併成一檔。"
                    else "這個帳戶這一檔的所有買賣記錄都會一起改；價格記錄跟著搬到新代號。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
        },
        confirmButton = { TextButton(onClick = { if (need != null) tries.count++ else onSave(sym, name, market, rate) }) { Text("儲存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 買進或賣出：可以同時記一筆從／到哪個帳戶的轉帳 */
@Composable
private fun TradeDialog(
    vm: MoneyViewModel,
    a: Account,
    held: List<Position>,
    initialBuy: Boolean,
    initialSymbol: String,
    /** 修改這一筆買賣：買賣方向、代號、名稱、市場鎖住，其餘預填 */
    edit: Trade? = null,
    onDismiss: () -> Unit,
) {
    val d = vm.data
    val cute = LocalCute.current
    // 修改時：連動的轉帳另一邊的帳戶（沒有連動就是 null＝不連動）
    val editLink = edit?.txnId?.let { tid -> d.txns.firstOrNull { it.id == tid } }
    // （用這個投資帳戶自己的現金時，連動的是這個帳戶的一筆餘額調整）
    val editCash = editLink?.let { l -> if (edit?.buy == true || l.adjust) l.accountId else l.toAccountId }
    val editCashFx = edit != null && edit.currency.isNotEmpty() && edit.rate > 0.0 && editCash?.let { d.accMap[it] }?.let { it.isForeign && it.currency == edit.currency } == true
    var buy by remember { mutableStateOf(initialBuy) }
    var symbol by remember { mutableStateOf(initialSymbol) }
    // 賣出時沿用持股的市場；新買進預設台股（帳戶裡放美金的預設美股）
    var market by remember { mutableStateOf(edit?.market?.ifBlank { null } ?: held.firstOrNull { it.symbol == initialSymbol }?.market?.ifBlank { null } ?: if (a.hasCash && a.currency == "USD") "US" else "TW") }
    var name by remember { mutableStateOf(edit?.name ?: held.firstOrNull { it.symbol == initialSymbol }?.name ?: "") }
    var qty by remember { mutableStateOf(edit?.let { java.math.BigDecimal.valueOf(it.qty).stripTrailingZeros().toPlainString() } ?: "") }
    var price by remember { mutableStateOf(edit?.let { java.math.BigDecimal.valueOf(it.price).stripTrailingZeros().toPlainString() } ?: "") }
    // 手續費：用外幣帳戶收付時是外幣（台幣手續費 ÷ 匯率），其他是台幣
    var fee by remember {
        mutableStateOf(
            when {
                edit == null || edit.fee <= 0L -> ""
                // 外幣手續費 = 連動轉帳的外幣金額 − 股數×單價（買進含手續費、賣出扣掉手續費），不用台幣反推才不會差一點點
                editCashFx && editLink != null -> {
                    val dec = Currencies.of(edit!!.currency).decimals
                    val native = Math.abs(editLink.fxAmount / Math.pow(10.0, dec.toDouble()) - edit.qty * edit.price)
                    java.math.BigDecimal.valueOf(native).setScale(dec, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
                }
                else -> edit!!.fee.toString()
            }
        )
    }
    var day by remember { mutableStateOf(edit?.day ?: LocalDate.now().toEpochDay()) }
    var datePick by remember { mutableStateOf(false) }
    var pickCash by remember { mutableStateOf(false) }
    // 單價用哪個幣別記：美股是美金、日股是日圓…，台股是台幣（空白）
    val cur = Markets.currencyOf(market)
    // 這個投資帳戶自己的現金能不能付（有放現金、而且是台幣或跟這檔同幣別）
    val ownOk = a.hasCash && (!a.isForeign || a.currency == cur)
    // 可以付款的帳戶：自己的現金、台幣帳戶，加上「幣別跟這檔一樣」的外幣帳戶（例如第一證券的美金）
    val cashAccs = (if (ownOk) listOf(a) else emptyList()) + d.visibleAccounts.filter { it.id != a.id && it.type != AccountType.INVEST && (!it.isForeign || (cur.isNotEmpty() && it.currency == cur)) }
    // null＝不連動，只記買賣
    // 預設扣款帳戶：能用自己的現金就用現金；不能就用投資帳戶設定的，沒設定就用常用帳戶（見 defaultPayAccount）
    fun defaultCash(): Long? = if (ownOk) a.id else d.defaultPayAccount(a, cashAccs)
    var cash by remember { mutableStateOf(if (edit != null) editCash else defaultCash()) }
    // 自己選過付款帳戶以後，換市場就不再改回預設
    var cashTouched by remember { mutableStateOf(edit != null) }
    // 換了市場，原本選的外幣帳戶幣別對不上就改回台幣帳戶
    LaunchedEffect(cur) {
        if (a.hasCash && !cashTouched) cash = defaultCash()
        val c = cash?.let { d.accMap[it] }
        if (c != null && c.isForeign && c.currency != cur) cash = cashAccs.firstOrNull { !it.isForeign }?.id
    }
    val cashAcc = cash?.let { d.accMap[it] }
    val cashFx = cur.isNotEmpty() && cashAcc != null && cashAcc.isForeign && cashAcc.currency == cur
    // 匯率：用外幣帳戶付款預設用那個帳戶的平均買進成本（換美金時實際花的台幣），複委託預設用目前匯率；可以自己改
    var rateInput by remember { mutableStateOf(if (edit != null && edit.rate > 0.0) rateText(edit.rate) else "") }
    var rateTouched by remember { mutableStateOf(edit != null && edit.rate > 0.0) }
    LaunchedEffect(cur, cash) {
        if (!rateTouched) {
            val r = if (cur.isEmpty()) null else (if (cashFx) d.avgCost(cashAcc!!) else null) ?: d.rateOf(cur)
            rateInput = r?.let { rateText(it) } ?: ""
        }
    }

    val sym = symbol.trim().uppercase()
    val q = qty.toDoubleOrNull() ?: 0.0
    val pr = price.toDoubleOrNull() ?: 0.0
    val rt = if (cur.isEmpty()) 1.0 else rateInput.toDoubleOrNull() ?: 0.0
    // 手續費：用外幣帳戶付款／收款時用外幣記，其他是台幣
    val feNative = if (cashFx) fee.toDoubleOrNull() ?: 0.0 else 0.0
    val fe = if (cashFx) 0L else fee.toLongOrNull() ?: 0L
    val feeTwdShown = if (cashFx) (feNative * rt).roundToLong() else fe
    // 修改時，先把這一筆原本的影響拿掉，剩下的才是「可以賣」或「後面賣出已經用掉」的股數
    val holdNow = held.firstOrNull { it.symbol == sym }?.qty ?: 0.0
    val holdQty = if (edit == null) holdNow else if (edit.buy) holdNow - edit.qty else holdNow + edit.qty
    val oversell = !buy && q > holdQty + 1e-9
    // 修改買進：後面已經賣掉的股數不能比新的股數多
    val tooFew = edit != null && buy && holdQty + q < -1e-9
    // 必填：照畫面由上到下，按「記錄」才亮紅框
    val tries = rememberNeedTries()
    val need = firstNeed(
        if (sym.isEmpty()) Need("symbol", if (buy) "請輸入代號" else "請選擇或輸入要賣出的代號") else null,
        if (q <= 0.0) Need("qty", "請輸入股數") else null,
        if (oversell) Need("qty", "超過持有的 ${qtyText(holdQty)} 股") else null,
        if (tooFew) Need("qty", "後面已經賣出 ${qtyText(-holdQty)} 股，至少要 ${qtyText(-holdQty)} 股") else null,
        if (pr <= 0.0) Need("price", if (cur.isNotEmpty()) "請輸入單價（$cur）" else "請輸入單價") else null,
        if (cur.isNotEmpty() && rt <= 0.0) Need("rate", "請輸入匯率（1 $cur = 幾元台幣）") else null,
    )
    val nv = NeedView(need, tries.count)
    val amountNative = q * pr
    val amount = tradeAmount(q, pr * rt)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text((if (edit != null) "修改" else "") + if (buy) "買進" else "賣出") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ChipRow {
                    // 修改時買賣方向鎖住：只顯示目前的方向
                    if (edit == null || buy) CuteChip("買進", buy, { if (edit == null) buy = true })
                    if (edit == null || !buy) CuteChip("賣出", !buy, { if (edit == null) buy = false })
                    CuteChip(dayLabel(day), false, { datePick = true }, icon = "vec:calendar")
                }
                if (edit != null) {
                    Text("買賣方向、市場、代號、名稱不能改：要改代號、名稱、市場請用持股的「編輯」，買錯方向請刪除重記。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                }
                if (!buy && held.isNotEmpty() && edit == null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        held.forEach { p ->
                            CuteChip(p.symbol, sym == p.symbol, { symbol = p.symbol; name = p.name; if (p.market.isNotBlank()) market = p.market })
                        }
                    }
                }
                Text("市場（決定怎麼抓價，選錯會抓不到）", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Markets.all.filter { edit == null || it.first == market }.forEach { (code, label) -> CuteChip(label, market == code, { if (edit == null) market = code }) }
                }
                OutlinedTextField(
                    symbol, { symbol = it.filter { c -> c.isLetterOrDigit() || c == '.' || c == '-' }.take(12) },
                    label = { Text("代號（${Markets.example(market)}）") }, singleLine = true, enabled = edit == null,
                    isError = nv.on("symbol"), supportingText = nv.supporting("symbol"),
                    modifier = Modifier.fillMaxWidth().needInView(nv, "symbol"),
                )
                OutlinedTextField(
                    name, { name = it.take(16) }, label = { Text("名稱（選填，自己看得懂就好，例如 元大50）") },
                    singleLine = true, enabled = edit == null, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        qty, { qty = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text("股數") }, singleLine = true,
                        isError = nv.on("qty") || oversell || tooFew,
                        supportingText = nv.supporting("qty") ?: if (oversell) ({ Text("超過持有的 ${qtyText(holdQty)} 股") }) else if (tooFew) ({ Text("後面已經賣出 ${qtyText(-holdQty)} 股，至少要 ${qtyText(-holdQty)} 股") }) else null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f).needInView(nv, "qty"),
                        visualTransformation = ThousandsVisual,
                    )
                    OutlinedTextField(
                        price, { price = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text(if (cur.isNotEmpty()) "單價（$cur）" else "單價") }, singleLine = true,
                        isError = nv.on("price"), supportingText = nv.supporting("price"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f).needInView(nv, "price"),
                        visualTransformation = ThousandsVisual,
                    )
                }
                if (cur.isNotEmpty()) {
                    OutlinedTextField(
                        rateInput, { rateInput = it.filter { c -> c.isDigit() || c == '.' }.take(10); rateTouched = true },
                        label = { Text("匯率（1 $cur = 幾元台幣）") }, singleLine = true,
                        isError = nv.on("rate"),
                        supportingText = nv.supporting("rate") ?: ({ Text(if (cashFx && cash == a.id) (if (d.avgCost(a) != null) "預設是存進來的平均匯率，可以自己改" else "預設是目前匯率，可以自己改") else if (cashFx) "預設是「${cashAcc?.name}」的平均買進成本，可以自己改" else "複委託：預設是目前匯率，可以改成券商實際換的匯率") }),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth().needInView(nv, "rate"),
                    )
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val what = if (buy) "手續費" else "手續費與證交稅"
                    Text(
                        what + "（選填" + (if (cashFx) "，$cur）" else if (cur.isNotEmpty()) "，台幣）" else "）"),
                        style = MaterialTheme.typography.labelMedium, color = cute.sub,
                    )
                    // 用外幣帳戶付款時手續費是外幣（可以有小數），其他是台幣
                    AmountField(
                        fee, { fee = it }, "0", what, Modifier.fillMaxWidth(),
                        prefix = if (cashFx) "" else tw.moneybook.app.Money.twd,
                        dec = if (cashFx) tw.moneybook.app.Currencies.of(cur).decimals else 0, maxDigits = if (cashFx) 8 else 9,
                    )
                }
                Text(if (buy) "從哪個帳戶付款" else "賣出的錢轉到哪個帳戶", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                PickerButton(
                    cashAcc?.let { if (it.id == a.id) "${it.name} 的現金" else it.name + if (it.isForeign) "（${it.currency}）" else "" } ?: "不連動（只記買賣，不動帳戶）",
                    { pickCash = true },
                )
                // 用帳戶裡的現金：買完（賣完）剩多少；不夠用紅字提醒，還是可以記（使用者 12/26）
                if (cash == a.id) {
                    val delta = if (q > 0.0 && pr > 0.0) a.tradeCashDelta(buy, q, pr, fe, cur, rt, feNative) else null
                    // 修改時，先把這一筆原本用掉的現金加回來
                    val base = (d.balances()[a.id] ?: 0L) - if (edit != null && editLink != null && edit.ownCash(editLink)) d.flowIn(editLink, a) else 0L
                    val left = base + (delta ?: 0L)
                    Text(
                        when {
                            delta == null -> "目前有 ${a.fmt(base)}"
                            buy && left < 0L -> "現金不夠，買完會變成 ${a.fmt(left)}（還是可以記，之後再補存入現金）"
                            buy -> "買完剩 ${a.fmt(left)}"
                            else -> "賣完有 ${a.fmt(left)}"
                        },
                        style = MaterialTheme.typography.bodySmall, color = if (buy && delta != null && left < 0L) cute.expense else cute.sub,
                    )
                }
                if (pickCash) {
                    AccountPickDialog(
                        vm = vm,
                        accounts = cashAccs,
                        selectedId = cash,
                        onPick = { c -> cash = c.id; cashTouched = true; rateTouched = false; pickCash = false },
                        onDismiss = { pickCash = false },
                        title = if (buy) "從哪個帳戶付款" else "賣出的錢轉到哪個帳戶",
                        noneLabel = "不連動（只記買賣，不動帳戶）",
                        noneSelected = cash == null,
                        onNone = { cash = null; cashTouched = true; rateTouched = false; pickCash = false },
                    )
                }
                Text(
                    when {
                        cur.isNotEmpty() && rt <= 0.0 -> "輸入匯率後會算出台幣金額"
                        q > 0.0 && pr > 0.0 && cur.isNotEmpty() ->
                            "金額 ${formatFx(Math.round(amountNative * Math.pow(10.0, Currencies.of(cur).decimals.toDouble())), cur)}（約 ${formatMoney(amount)}）" +
                                (if (feeTwdShown > 0) "＋手續費 ${formatMoney(feeTwdShown)}" else "") +
                                (when {
                                    cash == a.id -> "。會從帳戶裡的現金${if (buy) "扣掉" else "收進"}（含手續費），不算收入或支出。"
                                    cashFx -> "。會從「${cashAcc?.name}」${if (buy) "扣掉" else "收進"}美金（含手續費），不算收入或支出。"
                                    cash != null -> "。會同時記一筆台幣轉帳，不算收入或支出（手續費除外）。"
                                    else -> "。只記買賣，不動其他帳戶餘額。"
                                })
                        q > 0.0 && pr > 0.0 ->
                            "金額 ${formatMoney(amount)}" + (if (fe > 0) "＋手續費 ${formatMoney(fe)}" else "") +
                                (if (cash == a.id) "。會從帳戶裡的現金${if (buy) "扣掉" else "收進"}（含手續費），不算收入或支出。" else if (cash != null) "。會同時記一筆轉帳，不算收入或支出（手續費除外）。" else "。只記買賣，不動其他帳戶餘額。")
                        else -> "輸入股數和單價"
                    },
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (need != null) { tries.count++; return@TextButton }
                    if (edit != null) {
                        if (!vm.updateTrade(edit.id, day, q, pr, fe, cash, rt, feNative)) return@TextButton
                    } else {
                        vm.saveTrade(a.id, sym, name, day, buy, q, pr, fe, cash, market, cur, rt, feNative)
                    }
                    // 順便把這次的成交價當成現價，持股市值才不會是空的
                    vm.setPrice(sym, pr, day, cur)
                    onDismiss()
                },
            ) { Text(if (edit != null) "儲存" else "記錄") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    if (datePick) {
        CuteDatePickerDialog(initial = day, onPick = { day = it; datePick = false }, onDismiss = { datePick = false })
    }
}
