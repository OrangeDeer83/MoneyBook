@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package tw.moneybook.app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.filled.Add
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Star
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.Account
import tw.moneybook.app.AccountType
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.ReimbPay
import tw.moneybook.app.autoValued
import tw.moneybook.app.countsIn
import tw.moneybook.app.flowFor
import tw.moneybook.app.hasCash
import tw.moneybook.app.worthOf
import tw.moneybook.app.Currencies
import tw.moneybook.app.cur
import tw.moneybook.app.fmt
import tw.moneybook.app.fxPlain
import tw.moneybook.app.isForeign
import tw.moneybook.app.parseFx
import tw.moneybook.app.rateOf
import tw.moneybook.app.twdValue
import tw.moneybook.app.avgCost
import tw.moneybook.app.rateText
import tw.moneybook.app.TxType
import tw.moneybook.app.Txn
import tw.moneybook.app.accountMonthFor
import tw.moneybook.app.cardBillSpending
import tw.moneybook.app.autoBillMonth
import tw.moneybook.app.billRange
import tw.moneybook.app.billMovable
import tw.moneybook.app.fxPendingList
import tw.moneybook.app.preauthWaiting
import tw.moneybook.app.cardBillSpendingAfter
import tw.moneybook.app.cardCycle
import tw.moneybook.app.cardSpending
import tw.moneybook.app.formatMoney
import tw.moneybook.app.goalHeldLine
import tw.moneybook.app.inMonth
import tw.moneybook.app.limitInfo
import tw.moneybook.app.transfersIn
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 帳戶圖示：文字徽章或表情符號 */
@Composable
fun AccountIcon(a: Account, size: Dp = 40.dp) {
    // 自己的圖片：填滿整個圓角方形
    if (a.badge.isBlank() && UserPics.isPic(a.emoji)) {
        PicIcon(a.emoji, size, 0.32f)
        return
    }
    if (a.badge.isNotBlank()) {
        // 有雙色漸層就用漸層（左上到右下），沒有就用單色
        val grad = a.badgeFrom != 0L && a.badgeTo != 0L
        val c1 = if (grad) Color(a.badgeFrom.toInt()) else badgeColor(a.badgeColor)
        val c2 = if (grad) Color(a.badgeTo.toInt()) else c1
        val fg = if (androidx.compose.ui.graphics.lerp(c1, c2, 0.5f).luminance() > 0.55f) Color(0xFF2B2B2B) else Color.White
        val text = a.badge.trim().take(4)
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.32f))
                .background(if (grad) Brush.linearGradient(listOf(c1, c2)) else SolidColor(c1)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text,
                color = fg,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * when (text.length) { 1 -> 0.46f; 2 -> 0.34f; 3 -> 0.27f; else -> 0.24f }).sp,
                maxLines = 1,
            )
        }
    } else {
        Box(
            Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(LocalCute.current.soft),
            contentAlignment = Alignment.Center,
        ) { IconGlyph(a.emoji, (size.value * 0.5f).sp) }
    }
}

/** 用在按鈕文字上的帳戶名稱 */
fun accLabel(a: Account): String = if (a.badge.isNotBlank()) a.name else iconLabel(a.emoji, a.name)

private fun daysLeft(to: LocalDate): String {
    val n = ChronoUnit.DAYS.between(LocalDate.now(), to)
    return when {
        n == 0L -> "今天"
        n > 0 -> "還有 $n 天"
        else -> "已過 ${-n} 天"
    }
}

/** 單一帳戶的明細 */
@Composable
fun AccountDetailScreen(
    vm: MoneyViewModel,
    accountId: Long,
    onEdit: (Long) -> Unit,
    /** 在這個帳戶記一筆（帳戶自動帶入） */
    onAdd: (Long) -> Unit = {},
    onPayCard: (Long, Long?) -> Unit,
    /** 買賣外幣：帳戶 id、true = 買進（台幣轉進來）、false = 賣出（轉回台幣） */
    onFxTrade: (Long, Boolean) -> Unit = { _, _ -> },
    /** 開「待請款外幣」清單 */
    onFxPending: () -> Unit = {},
    /** 投資帳戶點一檔持股：帳戶 id、代號 */
    onHolding: (Long, String) -> Unit = { _, _ -> },
    /** 貸款帳戶：打開每月還款設定 */
    onLoanPlan: (Long) -> Unit = {},
    onBack: () -> Unit,
) {
    val d = vm.data
    val cute = LocalCute.current
    val a = d.accMap[accountId]
    if (a == null) {
        SubPage("帳戶", onBack) { EmptyHint(d.prefs.mascot, "找不到這個帳戶") }
        return
    }
    var editing by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf(false) }
    var rateDialog by remember { mutableStateOf(false) }
    // 信用卡多選：勾幾筆一次改入帳月份
    var selecting by remember { mutableStateOf(false) }
    val picked = remember { androidx.compose.runtime.mutableStateListOf<Long>() }
    var billPick by remember { mutableStateOf(false) }
    var fetchAsk by remember { mutableStateOf(false) }
    // 點進某一筆再返回，要留在原本看的月份（切換月份時記在 vm）
    // （有設結帳日的信用卡是「一期一期」看帳單：預設是現在這一期）
    val stmtDay = if (a.type == AccountType.CARD && a.statementDay in 1..31) a.statementDay else 0
    var month by remember(accountId) {
        mutableStateOf(vm.accMonths[accountId] ?: if (stmtDay > 0) autoBillMonth(stmtDay, LocalDate.now()) else vm.month)
    }
    LaunchedEffect(month) { vm.accMonths[accountId] = month }
    val balance = remember(d) { d.balances()[a.id] ?: 0L }
    // 投資帳戶：總值自動算（持股市值，有放現金的再加現金），見 InvestCash.kt
    val auto = d.autoValued(a)
    // 這個帳戶相關的記錄（所有帳本）；有放現金的投資帳戶只列現金的進出（從別的帳戶付款的買賣在上面的買賣記錄）
    val related = d.txns.filter { it.accountId == a.id || it.toAccountId == a.id || it.items.any { i -> i.pays.any { pay -> pay.accountId == a.id } } }
    val all = if (a.hasCash) related.filter { d.countsIn(it, a) } else related
    // 信用卡指定入帳到下個月的，在下個月的明細顯示（見 accountMonthFor）
    val monthList = all.filter { it.accountMonthFor(a) == month }
    // 這個帳戶這個月收到的報銷款（每一筆收款各算一筆）
    // （idx：這一筆記錄所有報銷收款的編號，要和 runningBalances 的 key 對得上）
    val reimbIn = reimbRecvsOf(d.txns, d.settles.map { it.id }.toSet())
        .filter { it.pay.accountId == a.id }
        .filter {
            val rd = LocalDate.ofEpochDay(it.pay.day)
            (if (stmtDay > 0) autoBillMonth(stmtDay, rd) else java.time.YearMonth.from(rd)) == month
        }
    // 分帳結清進出這個帳戶的錢（所有帳本）
    val settleIn = d.settleLines().filter { it.move.accountId == a.id }.filter {
        val rd = LocalDate.ofEpochDay(it.s.day)
        (if (stmtDay > 0) autoBillMonth(stmtDay, rd) else java.time.YearMonth.from(rd)) == month
    }
    // 每一筆做完之後的餘額
    val running = remember(d, a.id) { d.runningBalances(a.id) }

    fun flow(t: Txn): Long = t.flowFor(a)
    val flows = monthList.filter { it.accountId == a.id || it.toAccountId == a.id }.map { flow(it) } + reimbIn.map { it.signedFlow(a) } +
        settleIn.map { if (it.move.receive) it.move.amount else -it.move.amount }
    val inflow = flows.filter { it > 0 }.sum()
    val outflow = -flows.filter { it < 0 }.sum()

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // 前面固定的項目：帳戶卡、（信用卡帳單／投資）、月份列、報銷入帳
    // 報銷收款和一般記錄合在一起照日期時間排（收款只顯示，不能點）
    val dayGroups = ledgerEntries(monthList.filter { it.accountId == a.id || it.toAccountId == a.id }, reimbIn, settleIn).groupBy { it.day }
    val listBase = 2 + (if (a.type == AccountType.CARD) 1 else 0) + (if (a.type == AccountType.INVEST) 1 else 0) + (if (a.type == AccountType.LOAN) 1 else 0)
    val accHl = CenterOnSaved(vm, listState, listBase + 1, month, switchTo = { t ->
        // 記在別的月份：切到那個月（信用卡指定了入帳月份就是入帳的那個月）
        val m = t.accountMonthFor(a)
        (m != month).also { if (it) month = m }
    }) { txnItemIndex(dayGroups, listBase, it) }

    val canSelect = a.type == AccountType.CARD && a.statementDay in 1..31
    androidx.activity.compose.BackHandler(enabled = selecting) { selecting = false; picked.clear() }
    LaunchedEffect(month) { picked.clear() }
    SubPage(a.name, onBack, actions = if (canSelect && !selecting) ({
        CuteChip("多選", false, { selecting = true })
        Spacer(Modifier.width(8.dp))
    }) else null) {
      Box(Modifier.fillMaxSize()) {
        // 底下多留空間，最後一筆不會被右下角的 + 蓋住
        LazyColumn(state = listState, contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 96.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AccountIcon(a, 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            val worth = if (auto) d.worthOf(a, balance) ?: 0L else balance
                            Text(if (auto) "帳戶總值" else a.type.label, style = MaterialTheme.typography.labelMedium, color = cute.sub)
                            Text(
                                if (auto) formatMoney(worth) else a.fmt(balance),
                                style = MaterialTheme.typography.headlineMedium,
                                color = if (worth < 0) cute.expense else cute.ink,
                            )
                            if (auto) Text(
                                if (a.hasCash) "自動算：持股市值＋現金" else "自動算：持股市值",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub,
                            )
                        }
                        SoftIconButton("vec:pencil", "編輯", { editing = true })
                    }
                    // 存錢目標標記了這個帳戶的錢（使用者 12/12）：其中多少、可以自由用多少
                    d.goalHeldLine(a.id, balance)?.let { gl ->
                        Spacer(Modifier.height(4.dp))
                        Text(gl.text, style = MaterialTheme.typography.bodySmall, color = if (gl.over) cute.expense else cute.income)
                    }
                    // 自動算的投資帳戶不用更新餘額（現金在下面的「更新現金」改）
                    if (!auto) {
                        Spacer(Modifier.height(10.dp))
                        SoftButton("更新餘額", { adjusting = true }, Modifier.fillMaxWidth())
                    }
                    // 這個帳戶有外幣刷卡還沒請款：提醒（點進去看清單、填實際金額）
                    val fxHere = d.fxPendingList().filter { it.accountId == a.id }
                    if (fxHere.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.accent2.copy(alpha = 0.35f))
                                .clickable(onClick = onFxPending).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "${fxHere.size} 筆外幣還沒請款（預估約 ${formatMoney(fxHere.sumOf { it.amount })}）  ›",
                                style = MaterialTheme.typography.labelLarge, color = cute.ink,
                            )
                        }
                    }
                    // 預先授權記成預估、還沒請款的（銀行請款沒發通知時，在這裡看得到；點下面明細標「預估」的那筆改金額）
                    val preHere = d.preauthWaiting(a.id)
                    if (preHere.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.accent2.copy(alpha = 0.35f))
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(
                                "${preHere.size} 筆試刷／預先授權還沒請款（預估 ${formatMoney(preHere.sumOf { it.amount })}）",
                                style = MaterialTheme.typography.labelLarge, color = cute.ink,
                            )
                            Text(
                                preHere.take(3).joinToString("、") { "${it.date.monthValue}/${it.date.dayOfMonth} ${it.note.lineSequence().firstOrNull()?.ifBlank { null } ?: "預估"}" } +
                                    "・請款後點下面明細標「預估」的那筆改金額",
                                style = MaterialTheme.typography.labelSmall, color = cute.sub,
                            )
                        }
                    }
                    // 投資帳戶裡放外幣現金：平常不顯示匯率，還沒有匯率（現金算不進總值）才出現
                    if (a.isForeign && (!a.hasCash || d.rateOf(a.currency) == null)) {
                        val rate = d.rateOf(a.currency)
                        val manual = d.rates.any { it.code == a.currency }
                        val twdv = d.twdValue(a, balance)
                        val avg = d.avgCost(a)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            if (twdv != null) "約當 ${formatMoney(twdv)}" else if (a.hasCash) "還沒有 ${a.currency} 的匯率，現金沒有算進總值" else "還沒有匯率，無法換算成台幣",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (rate != null) "目前匯率 ${rateText(rate)}（${if (manual) "手動設定" else "最近一次買賣"}）" else "目前匯率：未設定",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.weight(1f),
                            )
                            SoftButton("設定匯率", { rateDialog = true }, compact = true)
                            Spacer(Modifier.width(6.dp))
                            SoftButton(
                                if (vm.ratesFetching) "更新中…" else "上網更新",
                                {
                                    when {
                                        vm.ratesFetching -> {}
                                        d.prefs.priceFetch -> vm.refreshRates()
                                        else -> fetchAsk = true
                                    }
                                },
                                compact = true,
                            )
                        }
                        if (!a.hasCash) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            androidx.compose.material3.Button(onClick = { onFxTrade(a.id, true) }) { Text("買進 ${a.currency}") }
                            androidx.compose.material3.OutlinedButton(onClick = { onFxTrade(a.id, false) }) { Text("賣出 ${a.currency}") }
                        }
                        if (avg != null) {
                            Text(
                                "平均買進成本 ${rateText(avg)}" +
                                    if (rate != null && kotlin.math.abs(rate - avg) > 1e-6) "（目前比成本${if (rate > avg) "高" else "低"} ${rateText(kotlin.math.abs(rate - avg))}）" else "",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub,
                            )
                        }
                    }
                    val limitInfo = remember(d, a) { d.limitInfo(a) }
                    if (limitInfo != null) {
                        Spacer(Modifier.height(10.dp))
                        val frac = limitInfo.used.toFloat() / limitInfo.limit.toFloat()
                        RatioBar(frac, budgetColor(frac))
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "已用 ${formatMoney(limitInfo.used)}・可用 ${formatMoney(limitInfo.available)}・額度 ${formatMoney(limitInfo.limit)}",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        // 共用額度時，額度和已用金額是這幾張卡一起算
                        if (limitInfo.shared) {
                            Text(
                                "和 ${limitInfo.members.joinToString("、") { it.name }} 共用額度",
                                style = MaterialTheme.typography.bodySmall, color = cute.sub,
                            )
                        }
                    }
                }
            }
            if (a.type == AccountType.CARD) {
                item { CardBillCard(vm, a, onPayCard) }
            }
            if (a.type == AccountType.INVEST) {
                item { InvestSection(vm, a, onDeposit = { onFxTrade(a.id, true) }, onAdjustCash = { adjusting = true }) { onHolding(a.id, it) } }
            }
            // 貸款：每月還款（使用者 12/8，草圖 ci-out/loan_inst.png ④）
            if (a.type == AccountType.LOAN) {
                item { LoanPlanCard(vm, a) { onLoanPlan(a.id) } }
            }
            item {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (stmtDay > 0) {
                        val (rs, re) = billRange(stmtDay, month)
                        MonthSwitcher(
                            month, { month = it },
                            label = "${month.year} 年 ${month.monthValue} 月帳單",
                            sub = "${rs.monthValue}/${rs.dayOfMonth}～${re.monthValue}/${re.dayOfMonth}",
                            home = autoBillMonth(stmtDay, LocalDate.now()),
                        )
                    } else {
                        MonthSwitcher(month, { month = it })
                    }
                    Spacer(Modifier.weight(1f))
                    Column(horizontalAlignment = Alignment.End) {
                        Text("流入 ${a.fmt(inflow)}", color = cute.income, style = MaterialTheme.typography.labelLarge)
                        Text("流出 ${a.fmt(outflow)}", color = cute.expense, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            if (selecting) {
                item {
                    val movable = monthList.filter { it.billMovable(a) }
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft).padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("已選 ${picked.size} 筆", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { picked.clear(); picked.addAll(movable.map { it.id }) }) { Text("全選") }
                        TextButton(onClick = { selecting = false; picked.clear() }) { Text("取消") }
                    }
                }
            }
            if (monthList.isEmpty() && reimbIn.isEmpty() && settleIn.isEmpty()) {
                item { EmptyHint(d.prefs.mascot, "這個月這個帳戶沒有記錄") }
            }
            dayGroups.forEach { (day, list) ->
                item(key = "d$day") { DayHeader(day, list.mapNotNull { it.txn }) }
                items(list, key = { it.key }) { e ->
                    val t = e.txn
                    if (t != null && selecting) {
                        // 多選：點一筆＝勾／取消（不會跳去修改）；不能改入帳月份的（繳卡費、餘額調整）沒有勾選框
                        val ok = t.billMovable(a)
                        val toggle = { if (t.id in picked) picked.remove(t.id) else picked.add(t.id) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (ok) androidx.compose.material3.Checkbox(t.id in picked, { toggle() }) else Spacer(Modifier.width(48.dp))
                            Box(Modifier.weight(1f)) { TxnRow(d, t, signedFor = a.id, balance = running["t${t.id}"]) { if (ok) toggle() } }
                        }
                    } else if (t != null) {
                        SwipeRow(onDelete = { vm.deleteWithUndo(t.id) }) { TxnRow(d, t, signedFor = a.id, balance = running["t${t.id}"], highlight = t.id == accHl) { onEdit(t.id) } }
                    } else if (e.settle != null) {
                        val b = running[e.settle.runKey]
                        SettleLineRow(d, e.settle, showAcc = false, balance = b?.let { "餘額 ${a.fmt(it)}" }, balanceNegative = (b ?: 0L) < 0, tappable = !selecting)
                    } else {
                        // 這一次最後一筆做完之後的餘額＝這一次之後的餘額
                        val b = running[e.recv!!.runKey]
                        ReimbRecvRow(d, e.recvs, showAcc = false, amount = a.fmt(e.recvs.sumOf { it.pay.flowFor(a) }), balance = b?.let { "餘額 ${a.fmt(it)}" }, balanceNegative = (b ?: 0L) < 0, tappable = !selecting)
                    }
                }
            }
        }
        // 多選時下面是「改入帳月份」，不是記一筆
        if (selecting && picked.isNotEmpty()) {
            androidx.compose.material3.Button(
                onClick = { billPick = true },
                modifier = Modifier.align(Alignment.BottomCenter).padding(16.dp).fillMaxWidth().height(52.dp),
            ) { Text("改入帳月份（${picked.size} 筆）", style = MaterialTheme.typography.titleSmall) }
        }
        // 右下角：在這個帳戶記一筆（帳戶自動帶入）。橫拿時導覽列已經有 ＋（也會帶這個帳戶），不重複放（使用者 12/24）
        if (!selecting && !isWide()) Box(
            Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp)
                .size(58.dp)
                .shadow(8.dp, RoundedCornerShape(20.dp), clip = false)
                .clip(RoundedCornerShape(20.dp))
                .background(LocalCute.current.btn)
                .clickable(role = androidx.compose.ui.semantics.Role.Button) { onAdd(a.id) }
                .semantics { contentDescription = "記一筆" },
            contentAlignment = Alignment.Center,
        ) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.Add,
                contentDescription = null,
                tint = LocalCute.current.onBtn,
                modifier = Modifier.size(32.dp),
            )
        }
      }
    }
    if (billPick) {
        AlertDialog(
            onDismissRequest = { billPick = false },
            title = { Text("${picked.size} 筆改到哪一期帳單") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("只能往後挪（刷卡和實際入帳跨期時用）", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    val opts: List<Pair<java.time.YearMonth?, String>> = listOf(1L, 2L).map { k -> month.plusMonths(k) to "${month.plusMonths(k).year} 年 ${month.plusMonths(k).monthValue} 月帳單" } +
                        listOf(null to "依消費日期自動")
                    opts.forEach { (m, label) ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft)
                                .clickable {
                                    vm.setBillMonths(a.id, picked.toSet(), m)
                                    picked.clear()
                                    billPick = false
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                m?.let { val (rs, re) = billRange(a.statementDay, it); "${rs.monthValue}/${rs.dayOfMonth}～${re.monthValue}/${re.dayOfMonth}" } ?: "各自回到原本那一期",
                                style = MaterialTheme.typography.labelSmall, color = cute.sub,
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { billPick = false }) { Text("取消") } },
        )
    }
    if (adjusting) {
        AdjustBalanceDialog(
            vm = vm,
            acc = a,
            isCard = a.type == AccountType.CARD || a.type == AccountType.LOAN,
            onDismiss = { adjusting = false },
        )
    }
    if (rateDialog) {
        RateDialog(
            code = a.currency, current = d.rateOf(a.currency), manual = d.rates.any { it.code == a.currency },
            fetchOn = d.prefs.priceFetch, onFetchOn = { vm.setPriceFetch(it) },
            onSave = { vm.setRate(a.currency, it); rateDialog = false },
            onDismiss = { rateDialog = false },
        )
    }
    if (fetchAsk) {
        NetConsentDialog(
            "上網更新匯率？", "開啟並更新",
            onConfirm = { vm.setPriceFetch(true); fetchAsk = false; vm.refreshRates() },
            onDismiss = { fetchAsk = false },
        )
    }
    if (editing) {
        AccountDialog(
            acc = a,
            cards = d.accounts.filter { it.type == AccountType.CARD },
            onSave = { na -> vm.saveAccount(a.id, na); editing = false },
            onShares = { vm.setSharedLimits(it) },
            onDelete = { vm.deleteAccount(a.id); editing = false; onBack() },
            onDismiss = { editing = false },
            vm = vm,
        )
    }
}

/** 設定外幣的目前匯率：1 單位外幣 = 多少台幣；清除就改用最近一次買賣的匯率 */
@Composable
private fun RateDialog(
    code: String, current: Double?, manual: Boolean,
    fetchOn: Boolean, onFetchOn: (Boolean) -> Unit,
    onSave: (Double?) -> Unit, onDismiss: () -> Unit,
) {
    val cute = LocalCute.current
    var text by remember { mutableStateOf(current?.let { rateText(it) } ?: "") }
    val value = text.toDoubleOrNull()?.takeIf { it > 0.0 }
    val tries = rememberNeedTries()
    val need = firstNeed(if (value == null) Need("rate", "請輸入匯率（要大於 0）") else null)
    val nv = NeedView(need, tries.count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("設定 $code 匯率") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    text, { s -> text = s.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    label = { Text("1 $code = 幾元台幣") }, prefix = { Text(tw.moneybook.app.Money.twd) }, singleLine = true,
                    isError = nv.on("rate"), supportingText = nv.supporting("rate"),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "匯率用來把外幣餘額換成約當台幣；每次買賣外幣時，成交的匯率會另外記在那一筆。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
                if (manual) {
                    SoftButton("清除手動匯率（改用最近一次買賣的匯率）", { onSave(null) }, Modifier.fillMaxWidth())
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("允許上網更新匯率與股價", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    androidx.compose.material3.Switch(checked = fetchOn, onCheckedChange = onFetchOn)
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (need != null) tries.count++ else onSave(value) }) { Text("儲存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 更新餘額：用 App 的計算機鍵盤輸入帳戶那個時間點實際的餘額（第一個按 − 就是負數，信用卡、貸款的欠款），
 * 日期、時間預設現在，可以改成以前（補記）；和那個時間點記錄的餘額的差額記成一筆「餘額調整」。
 */
@Composable
private fun AdjustBalanceDialog(vm: MoneyViewModel, acc: Account, isCard: Boolean, onDismiss: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val nowTime = java.time.LocalTime.now()
    val today = LocalDate.now().toEpochDay()
    var expr by remember { mutableStateOf("") }
    var day by remember { androidx.compose.runtime.mutableLongStateOf(today) }
    var time by remember { androidx.compose.runtime.mutableIntStateOf(nowTime.hour * 60 + nowTime.minute) }
    var pick by remember { mutableStateOf("") }
    val dec = if (acc.isForeign) acc.cur.decimals else 0
    val target = tw.moneybook.app.Calc.evalSigned(expr, dec)
    val current = remember(d, day, time) { d.balanceAt(acc.id, day, time) }
    val tries = rememberNeedTries()
    val divZero = tw.moneybook.app.Calc.divZero(expr)
    val need = firstNeed(if (target == null && !divZero) Need("target", "請輸入帳戶那時候實際的餘額") else null)
    val nv = NeedView(need, tries.count)
    fun money(v: Long) = acc.fmt(v)
    val sym = if (acc.isForeign) acc.cur.symbol.trim() else tw.moneybook.app.Money.twd
    val shown = when {
        expr.isEmpty() -> sym + "0"
        expr.startsWith("-") -> "-" + sym + tw.moneybook.app.Calc.pretty(expr.drop(1))
        else -> sym + tw.moneybook.app.Calc.pretty(expr)
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            // 橫拿時高度不夠：可以捲
            Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(cute.card)
                .verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text("更新${if (acc.hasCash) "現金" else "餘額"}・${acc.name}", style = MaterialTheme.typography.titleLarge, maxLines = 1)
            Text("${if (day == today) "目前" else "那時候"}記錄的${if (acc.hasCash) "現金" else "餘額"}：${money(current)}", color = cute.sub, style = MaterialTheme.typography.bodyMedium)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                    .then(if (nv.on("target")) Modifier.border(2.dp, MaterialTheme.colorScheme.error, RoundedCornerShape(14.dp)) else Modifier)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text(if (acc.hasCash) "實際的現金" else "實際的餘額", style = MaterialTheme.typography.labelMedium, color = cute.sub, modifier = Modifier.fillMaxWidth())
                Text(
                    shown, style = MaterialTheme.typography.headlineMedium, maxLines = 1,
                    color = if ((target ?: 0L) < 0L || expr == "-") cute.expense else cute.ink,
                )
                if (divZero) {
                    Text("不能除以 0", style = MaterialTheme.typography.bodyMedium, color = cute.expense)
                } else if (target != null && tw.moneybook.app.Calc.pending(expr, dec)) {
                    Text("＝ ${money(target)}", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
                }
            }
            nv.Message("target")
            val diff = target?.let { it - current }
            Text(
                when {
                    diff == null -> if (isCard) "信用卡或貸款的欠款：先按 − 再輸入金額" else "輸入帳戶那時候實際的金額（欠款先按 −）"
                    diff == 0L -> "和記錄的一樣，不用調整"
                    diff > 0 -> "會補記 +${money(diff)}，不算收入"
                    else -> "會補記 -${money(-diff)}，不算支出"
                },
                color = cute.sub, style = MaterialTheme.typography.bodySmall,
            )
            ChipRow {
                CuteChip(dayLabel(day), false, { pick = "date" }, icon = "vec:calendar")
                CuteChip(tw.moneybook.app.formatTime(time), false, { pick = "time" }, icon = "vec:clock")
            }
            Spacer(Modifier.height(4.dp))
            Keypad(
                onKey = { k -> expr = tw.moneybook.app.Calc.pressSigned(expr, k, dec) },
                doneLabel = "更新", doneEnabled = true,
                onDone = {
                    when {
                        divZero -> {}                         // 上面已經顯示「不能除以 0」
                        target == null -> tries.count++
                        target == current -> onDismiss()      // 和記錄的一樣，不用調整
                        else -> { vm.adjustBalance(acc.id, target, day, time); onDismiss() }
                    }
                },
            )
            TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End)) { Text("取消") }
        }
    }
    when (pick) {
        "date" -> CuteDatePickerDialog(day, { day = it; pick = "" }, { pick = "" }, "日期")
        "time" -> TimePickerDialog(time, { time = it; pick = "" }, { pick = "" })
    }
}

@Composable
private fun CardBillCard(vm: MoneyViewModel, a: Account, onPayCard: (Long, Long?) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val today = LocalDate.now()
    val cyc = cardCycle(a, today)
    val balance = remember(d) { d.balances()[a.id] ?: 0L }
    CuteCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconGlyph("img:acc_card", 22.sp)
            Spacer(Modifier.width(6.dp))
            Text("信用卡帳單", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(6.dp))
        var remain = 0L
        if (cyc == null) {
            Text("在「編輯」裡設定結帳日和繳款日，就能看到每期帳單和繳款倒數。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
        } else {
            // 每一筆算在哪一期帳單看「入帳月份」：沒手動指定就依結帳日，指定了就照指定的（只能往後挪）。
            // 帳單用結帳日所在的月份稱呼（9/9 結帳的是 9 月帳單），本期累積是上期之後所有期的合計
            val lastMonth = java.time.YearMonth.from(cyc.lastStatement)
            val lastBill = d.cardBillSpending(a, lastMonth).coerceAtLeast(0L)
            val paid = d.transfersIn(a.id, cyc.lastStatement.plusDays(1), today)
            val current = d.cardBillSpendingAfter(a, lastMonth)
            remain = (lastBill - paid).coerceAtLeast(0L)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("上期帳單", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    Text(formatMoney(lastBill), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${lastMonth.monthValue} 月帳單・結帳 ${cyc.lastStatement.monthValue}/${cyc.lastStatement.dayOfMonth}",
                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text("本期累積", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    Text(formatMoney(current.coerceAtLeast(0L)), style = MaterialTheme.typography.titleMedium)
                    Text(
                        "下次結帳 ${cyc.nextStatement.monthValue}/${cyc.nextStatement.dayOfMonth}（${daysLeft(cyc.nextStatement)}）",
                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                    )
                }
            }
            val due = cyc.lastDue
            if (due != null && lastBill > 0) {
                Spacer(Modifier.height(10.dp))
                val warn = remain > 0 && ChronoUnit.DAYS.between(today, due) in 0..3
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                        .background(if (warn) cute.expense.copy(alpha = 0.12f) else cute.soft.copy(alpha = 0.6f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (remain == 0L) {
                            CompositionLocalProvider(LocalContentColor provides cute.income) { IconGlyph("vec:check", 16.sp) }
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(
                            if (remain == 0L) "上期已繳清" else "繳款日 ${due.monthValue}/${due.dayOfMonth}（${daysLeft(due)}）",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (warn) cute.expense else cute.ink,
                        )
                    }
                    Text(
                        "已繳 ${formatMoney(paid)}" + if (remain > 0) "・還要繳 ${formatMoney(remain)}" else "",
                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                    )
                }
            }
        }
        if (balance > 0) {
            Spacer(Modifier.height(8.dp))
            Text(
                "目前溢繳 ${formatMoney(balance)}，之後的刷卡會先從這筆扣。",
                style = MaterialTheme.typography.labelMedium, color = cute.income,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (remain > 0) {
                androidx.compose.material3.Button(onClick = { onPayCard(a.id, remain) }) { Text("繳清上期 ${formatMoney(remain)}") }
            }
            androidx.compose.material3.OutlinedButton(onClick = { onPayCard(a.id, null) }) { Text("繳卡費（自訂金額）") }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            "繳卡費會記成一筆「從銀行轉到這張卡」的轉帳，可以多繳（溢繳）。",
            style = MaterialTheme.typography.labelSmall, color = cute.sub,
        )
    }
}

/**
 * 預算越接近上限，顏色從主題色漸漸變成警告色、再變成紅色。
 * 條用原本的顏色；text = true 是百分比的字，用調深的版本（淺色模式對比 4.5）。
 */
@Composable
fun budgetColor(frac: Float, text: Boolean = false): Color {
    val cute = LocalCute.current
    val primary = if (text) MaterialTheme.colorScheme.primary else cute.fill
    val warn = if (text) cute.accent2.asText() else cute.accent2
    val red = if (text) cute.expense else cute.expFill
    val f = frac.coerceIn(0f, 1.2f)
    return when {
        f <= 0.4f -> primary
        f <= 0.75f -> androidx.compose.ui.graphics.lerp(primary, warn, (f - 0.4f) / 0.35f)
        f <= 1f -> androidx.compose.ui.graphics.lerp(warn, red, (f - 0.75f) / 0.25f)
        else -> red
    }
}

/** 帳戶選擇列（圖示 + 名字 + 餘額），給對話框使用 */
@Composable
fun AccountLine(a: Account, balance: Long, on: Boolean, onFavorite: ((Account) -> Unit)? = null, onClick: () -> Unit) {
    val cute = LocalCute.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AccountIcon(a, 32.dp)
        Spacer(Modifier.width(10.dp))
        Text((if (a.favorite && onFavorite == null) "★ " else "") + a.name, modifier = Modifier.weight(1f))
        Text(a.fmt(balance), color = cute.sub, style = MaterialTheme.typography.labelLarge)
        if (onFavorite != null) FavoriteStar(a.favorite) { onFavorite(a) }
    }
}

/** 常用帳戶的星號：實心＝已設為常用，空心＝還不是，點一下就切換 */
@Composable
fun FavoriteStar(on: Boolean, onClick: () -> Unit) {
    val cute = LocalCute.current
    androidx.compose.material3.IconButton(
        onClick = onClick,
        modifier = Modifier.size(36.dp).semantics { contentDescription = if (on) "取消常用帳戶" else "設為常用帳戶" },
    ) {
        if (on) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Filled.Star, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp),
            )
        } else {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides cute.sub.copy(alpha = 0.75f)) {
                IconGlyph("vec:star", 22.sp)
            }
        }
    }
}

/** 顏色圓點列 */
/** 一排銀行／行動支付預設徽章（可左右滑），點一個就回報 */
@Composable
fun PresetRow(presets: List<tw.moneybook.app.BadgePreset>, onPick: (tw.moneybook.app.BadgePreset) -> Unit) {
    val cute = LocalCute.current
    Row(
        Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        presets.forEach { p ->
            Column(
                Modifier.width(64.dp).clip(RoundedCornerShape(12.dp)).clickable { onPick(p) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                AccountIcon(Account(0L, p.name, "", AccountType.BANK, 0L, 0, badge = p.badge, badgeFrom = p.from, badgeTo = p.to), 40.dp)
                // 名稱有空格的（LINE Bank、Apple Pay…）會換成兩行，不能只留第一個字；固定兩行高讓每一格一樣高
                Text(p.name, style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 2, minLines = 2, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
}

@Composable
fun ColorDots(colors: List<Color>, selected: Int, onPick: (Int) -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        colors.forEachIndexed { i, c ->
            Box(
                Modifier.size(30.dp).clip(CircleShape).background(c)
                    .then(if (i == selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { onPick(i) }
            )
        }
    }
}
