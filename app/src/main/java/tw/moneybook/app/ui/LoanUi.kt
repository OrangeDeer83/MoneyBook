package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import tw.moneybook.app.Account
import tw.moneybook.app.AccountType
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Sub
import tw.moneybook.app.formatMoney
import tw.moneybook.app.loanInfo
import tw.moneybook.app.loanPlanOf
import tw.moneybook.app.loanRateText
import tw.moneybook.app.loanSplit
import tw.moneybook.app.loanTotal
import tw.moneybook.app.parseLoanRate
import tw.moneybook.app.periodText
import tw.moneybook.app.interestCatId
import tw.moneybook.app.isForeign
import tw.moneybook.app.LOAN_EQ_PAY
import tw.moneybook.app.LOAN_EQ_PRIN
import tw.moneybook.app.LoanRow
import tw.moneybook.app.loanMethodText
import tw.moneybook.app.loanOweAcc
import tw.moneybook.app.loanPmt
import tw.moneybook.app.loanSchedule
import tw.moneybook.app.pay
import tw.moneybook.app.loanInterestOut
import tw.moneybook.app.loanBudgetOf
import tw.moneybook.app.categoryOutOfBudget

/*
 * 貸款每月還款的畫面（使用者 12/8，草圖 ci-out/loan_inst.png ②④；資料和計算見 Loan.kt）
 */

/** 「2030 年 11 月」 */
private fun ymText(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.year} 年 ${it.monthValue} 月" }

/** 貸款帳戶頁的「每月還款」卡片：設定好了寫摘要，沒設定是一顆「設定每月還款」 */
@Composable
fun LoanPlanCard(vm: MoneyViewModel, a: Account, onOpen: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val s = d.loanPlanOf(a.id)
    if (s == null) {
        CuteCard(Modifier.fillMaxWidth()) {
            Text("每月還款", style = MaterialTheme.typography.titleSmall)
            Text(
                "設定好以後，到了還款日首頁會提醒，按「記」就記成「還本金（轉帳到${a.name}）」和「利息（支出）」兩筆。",
                style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 2.dp, bottom = 10.dp),
            )
            Button(colors = fillButtonColors(), onClick = onOpen, modifier = Modifier.fillMaxWidth()) { Text("設定每月還款") }
        }
        return
    }
    val today = LocalDate.now().toEpochDay()
    val info = remember(d, s) { d.loanInfo(s, today) }
    val pay = s.accountId?.let { d.accMap[it] }
    CuteCard(Modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("每月還款", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            Text("改設定 ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(6.dp))
        val dom = s.days.firstOrNull() ?: LocalDate.ofEpochDay(s.start).dayOfMonth
        val per = if (s.loanMethod == LOAN_EQ_PRIN) "" else " ${formatMoney(s.amount)}"
        Text("每月 ${if (dom >= Sub.MONTH_END) "月底" else "$dom 號"}從${pay?.name ?: "（帳戶不見了）"}扣$per（${loanMethodText(s.loanMethod)}）", style = MaterialTheme.typography.bodyMedium)
        if (info.next == null) {
            Text("${s.loanTotal} 期都繳完了", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        } else {
            Text("已繳 ${info.paid} 期，還剩 ${info.left} 期", style = MaterialTheme.typography.bodyMedium)
            info.lastDay?.let { Text("預計 ${ymText(it)}還完", style = MaterialTheme.typography.bodyMedium) }
            info.split?.let { sp ->
                Text(
                    "下一期 ${shortDay(info.next, today)}：" + if (sp.interest > 0L) "本金 ${formatMoney(sp.principal)}＋利息 ${formatMoney(sp.interest)}" else "還本金 ${formatMoney(sp.principal)}",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 2.dp),
                )
            }
            val rows = remember(d, s) { d.loanSchedule(s) }
            LoanScheduleBox(rows, "acc")
        }
    }
}

/** 設定／修改貸款每月還款（accId：貸款帳戶） */
@Composable
fun LoanPlanScreen(vm: MoneyViewModel, accId: Long, onClose: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val loan = d.accMap[accId]
    if (loan == null) {
        SubPage("每月還款", onClose) { EmptyHint(d.prefs.mascot, "找不到這個帳戶") }
        return
    }
    val today = LocalDate.now().toEpochDay()
    val orig = remember { d.loanPlanOf(accId) }
    val info = remember { orig?.let { d.loanInfo(it, today) } }
    // 扣款帳戶：不能是貸款、投資帳戶（信用卡也不太會，但不擋）
    val accs = d.visibleAccounts.filter { it.type != AccountType.LOAN && it.type != AccountType.INVEST && !it.isForeign || it.id == orig?.accountId }
    var payAcc by rememberSaveable { mutableStateOf(orig?.accountId ?: accs.firstOrNull { it.type == AccountType.BANK }?.id ?: d.defaultAccount(accs)) }
    var method by rememberSaveable { mutableStateOf(orig?.loanMethod ?: LOAN_EQ_PAY) }
    // 利息照實際天數算：新設定預設照天數（使用者 12/12 選），舊設定維持原本的
    var byDays by rememberSaveable { mutableStateOf(orig?.loanDays ?: true) }
    var amountText by rememberSaveable { mutableStateOf(orig?.amount?.toString() ?: "") }
    // 每期還多少：新設定時 App 照還欠的、利率、還剩幾期算好填進去；自己改過就不再蓋掉（使用者 12/9）
    var amtAuto by rememberSaveable { mutableStateOf(orig == null) }
    var totalText by rememberSaveable { mutableStateOf(orig?.loanTotal?.toString() ?: "") }
    var paidText by rememberSaveable { mutableStateOf(info?.paid?.toString() ?: "") }
    var next by rememberSaveable { mutableStateOf(info?.next ?: orig?.start) }
    var rateText by rememberSaveable { mutableStateOf(orig?.loanRate?.takeIf { it > 0 }?.let { loanRateText(it) } ?: "") }
    var catId by rememberSaveable { mutableStateOf(orig?.categoryId ?: d.interestCatId()) }
    // 利息算不算預算（使用者 12/17，草圖 ci-out/loan_budget.png ①）：新設定預設跟著利息分類（一般是算預算）
    var budOut by rememberSaveable { mutableStateOf(orig?.let { d.loanInterestOut(it) } ?: d.categoryOutOfBudget(d.interestCatId())) }
    var dialog by remember { mutableStateOf("") }

    val pay = payAcc?.let { d.accMap[it] }
    val amount = amountText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val total = totalText.toIntOrNull() ?: 0
    val paid = paidText.toIntOrNull() ?: 0
    val rate = parseLoanRate(rateText)
    val owe0 = d.loanOweAcc(loan.id, next ?: today)
    val pmt = if (total > paid) loanPmt(owe0, rate ?: 0, total - paid) else 0L
    LaunchedEffect(pmt, amtAuto, method) { if (amtAuto && method == LOAN_EQ_PAY && pmt > 0L) amountText = pmt.toString() }

    val tries = rememberNeedTries()
    val need = firstNeed(
        if (pay == null) Need("acc", "請選擇從哪個帳戶扣") else null,
        if (method == LOAN_EQ_PRIN && owe0 <= 0L) Need("method", "本金平均攤還要先到帳戶頁按「更新餘額」填目前還欠多少") else null,
        if (method == LOAN_EQ_PAY && amount <= 0L) Need("amount", "請輸入每期還多少") else null,
        if (total <= 0) Need("total", "請輸入總共幾期") else null,
        if (paid >= total && total > 0) Need("paid", "已經繳的期數要比總期數少") else null,
        if (next == null) Need("next", "請選下一期哪天扣") else null,
        if (rate == null) Need("rate", "看不懂年利率，例如填 3.5") else null,
    )
    val nv = NeedView(need, tries.count)

    fun draft(): Sub? {
        val n = next ?: return null
        val dom = LocalDate.ofEpochDay(n).dayOfMonth
        val s = Sub(
            id = orig?.id ?: 0L, bookId = orig?.bookId ?: d.currentBook.id, name = "${loan.name}還款", amount = if (method == LOAN_EQ_PRIN) 0L else amount,
            categoryId = catId, accountId = payAcc, freq = Sub.FREQ_MONTH, every = 1, days = listOf(dom), start = n,
            endMode = Sub.END_COUNT, endCount = (total - paid).coerceAtLeast(1), doneUntil = n - 1,
            icon = loan.emoji, loanAcc = loan.id, loanPaid = paid.coerceAtLeast(0), loanRate = rate ?: 0, loanMethod = method, loanDays = byDays,
            loanBudget = d.loanBudgetOf(catId, budOut),
            paused = false,
        )
        // 本金平均攤還每期金額會變：存下一期的金額（清單、每月固定支出用的大概金額）
        return if (method == LOAN_EQ_PRIN) s.copy(amount = d.loanSplit(s, n).pay) else s
    }

    SubPage(
        if (orig == null) "${loan.name}・每月還款" else "${loan.name}・修改每月還款", onClose,
        actions = if (orig != null) ({ IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Filled.Delete, contentDescription = "刪除", tint = cute.expense) } }) else null,
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            LField("從哪個帳戶扣") {
                PickerButton(pay?.let { accLabel(it) } ?: "選擇帳戶", { dialog = "acc" }, Modifier.needFrame(nv, "acc", RoundedCornerShape(14.dp)).needInView(nv, "acc"))
                nv.Message("acc")
            }
            LField("還款方式") {
                ChipRow(Modifier.needFrame(nv, "method", RoundedCornerShape(14.dp)).needInView(nv, "method")) {
                    for (m in listOf(LOAN_EQ_PAY, LOAN_EQ_PRIN)) CuteChip(loanMethodText(m), method == m, { method = m })
                }
                Text(
                    if (method == LOAN_EQ_PRIN) "每期本金一樣，利息越來越少，每期要繳的也越來越少" else "每期金額一樣，前面利息多、後面本金多（信貸大多是這種）",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                nv.Message("method")
            }
            LField("總共幾期／已經繳了幾期") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        totalText, { totalText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("總共幾期") }, singleLine = true,
                        isError = nv.on("total"), supportingText = nv.supporting("total"), shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f).needInView(nv, "total"),
                    )
                    OutlinedTextField(
                        paidText, { paidText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("已經繳了幾期") }, singleLine = true,
                        isError = nv.on("paid"), supportingText = nv.supporting("paid"), shape = RoundedCornerShape(14.dp),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), modifier = Modifier.weight(1f).needInView(nv, "paid"),
                    )
                }
            }
            LField("下一期哪天扣（之後每個月同一天）") {
                PickerButton(next?.let { dayLabel(it) } ?: "選擇日期", { dialog = "next" }, Modifier.needFrame(nv, "next", RoundedCornerShape(14.dp)).needInView(nv, "next"))
                nv.Message("next")
                if (next != null && next!! < today) {
                    Text("今天以前的不會提醒，要補記的請自己記。", style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 4.dp))
                }
            }
            LField("年利率（%）") {
                OutlinedTextField(
                    rateText, { rateText = it.filter { c -> c.isDigit() || c == '.' }.take(7) }, placeholder = { Text("例如 3.5") }, singleLine = true,
                    suffix = { Text("%") }, isError = nv.on("rate"), supportingText = nv.supporting("rate"), shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().needInView(nv, "rate").semantics { contentDescription = "年利率" },
                )
                Text(
                    "沒填就整筆都當還本金。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
            // 利息怎麼算（使用者 12/12，草圖 ci-out/loan_days.png ①）
            LField("利息怎麼算") {
                ChipRow {
                    CuteChip("照實際天數", byDays, { byDays = true })
                    CuteChip("每個月一樣", !byDays, { byDays = false })
                }
                Text(
                    if (byDays) "還欠的本金 × 年利率 × 這期天數 ÷ 365，其餘算還本金。上次扣款到這次有幾天就算幾天，30 天和 31 天的月份利息會差一點（大部分銀行這樣算）"
                    else "還欠的本金 × 年利率 ÷ 12，其餘算還本金。每個月天數不同也算一樣",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            LField("利息算不算預算") {
                ChipRow {
                    CuteChip("算預算", !budOut, { budOut = false })
                    CuteChip("不算預算（預算外）", budOut, { budOut = true }, color = cute.out, onColor = cute.onOut)
                }
                Text(
                    if (budOut) "每期記下來的利息會標成預算外，不會吃掉每個月的預算；統計、支出總額照樣會算。本金是轉帳，本來就不算預算"
                    else "每期記下來的利息算進每個月的預算。本金是轉帳，本來就不算預算",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
                if (orig != null && budOut != d.loanInterestOut(orig)) Text(
                    "只改之後記的；以前記的利息要改，請自己進那筆記錄按「預算外」。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                )
            }
            if (method == LOAN_EQ_PAY) LField("每期還多少（本金＋利息）") {
                AmountField(amountText, { amountText = it; amtAuto = false }, "0", "每期還多少", Modifier.fillMaxWidth().needInView(nv, "amount"), error = nv.on("amount"), maxDigits = 9)
                nv.Message("amount")
                if (pmt > 0L && owe0 > 0L) {
                    Text(
                        "照還欠的 ${formatMoney(owe0)}、年利率、還剩 ${total - paid} 期算是 ${formatMoney(pmt)}，跟帳單不一樣可以改",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                    )
                    if (amount != pmt) Text(
                        "改回 ${formatMoney(pmt)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 4.dp, top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable { amountText = pmt.toString(); amtAuto = true }.padding(4.dp),
                    )
                }
            }
            LField("利息記在哪個分類") {
                val c = catId?.let { d.catMap[it] }
                PickerButton(c?.let { cc -> d.topOf(cc).let { p -> if (p.id != cc.id) "${p.name} › ${cc.name}" else cc.name } } ?: "利息（存的時候自動新增）", { dialog = "cat" })
            }
            // 試算：下一期怎麼拆、什麼時候還完
            val dr = if (need == null) draft() else null
            if (dr != null) {
                val sp = d.loanSplit(dr, dr.start)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cute.soft).padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        "下一期 ${shortDay(dr.start, today)}（${sp.periodText()}）：" +
                            if (sp.interest > 0L) "本金 ${formatMoney(sp.principal)}＋利息 ${formatMoney(sp.interest)}" + (if (sp.days > 0) "（${sp.days} 天）" else "") else "還本金 ${formatMoney(sp.principal)}",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val last = LocalDate.ofEpochDay(dr.start).plusMonths((total - paid - 1).toLong()).toEpochDay()
                    Text("還剩 ${total - paid} 期，預計 ${ymText(last)}還完", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    val rows = remember(d, dr) { d.loanSchedule(dr) }
                    if (sp.owe <= 0L) {
                        Text(
                            "${loan.name}現在的欠款是 \$0：先到帳戶頁按「更新餘額」填目前還欠多少（先按 −），利息才算得出來，不然整筆都當還本金。",
                            style = MaterialTheme.typography.bodySmall, color = cute.expense,
                        )
                    } else if (sp.interest > 0L) {
                        Text("之後總共還要付利息 ${formatMoney(rows.sumOf { it.split.interest })}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        Text("照${loan.name}現在還欠的 ${formatMoney(sp.owe)} 算；之後每期照那時候還欠的重算。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                    if (sp.owe > 0L) LoanScheduleBox(rows, "plan")
                }
            }
            Text("到了還款日首頁會提醒，也會列在「我的 → 訂閱／固定扣款」。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            Button(colors = fillButtonColors(), onClick = {
                if (need != null) { tries.count++; return@Button }
                draft()?.let { vm.saveLoan(it) }
                onClose()
            }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("儲存") }
            Spacer(Modifier.height(24.dp))
        }
    }

    when (dialog) {
        "acc" -> AccountPickDialog(vm, accs, payAcc, { a -> payAcc = a.id; dialog = "" }, { dialog = "" }, title = "從哪個帳戶扣")
        "next" -> CuteDatePickerDialog(next ?: today, { next = it; dialog = "" }, { dialog = "" }, title = "下一期哪天扣")
        "cat" -> SubCatPickDialog(d, catId, { catId = it; dialog = "" }, { dialog = "" })
        "delete" -> if (orig != null) ConfirmDialog(
            title = "刪除每月還款？",
            text = "不會再提醒，已經記好的記錄不會刪掉。",
            confirm = "刪除",
            onConfirm = { dialog = ""; vm.deleteSubWithUndo(orig.id); onClose() },
            onDismiss = { dialog = "" },
        )
    }
}

/** 欄位：上面小標題、下面內容 */
@Composable
private fun LField(label: String, content: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalCute.current.sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        content()
    }
}

/**
 * 「每期明細」：平常收起來，按了才在原地展開，列出還沒記的每一期（使用者 12/9 選展開式，草圖 ci-out/loan_expand.png）。
 * key 分開記住設定頁和帳戶頁各自有沒有展開。
 * 日期在前、期數在後，日期寫「1/17」，年份換了插一行「2027 年」（使用者 12/12 選，草圖 ci-out/loan_sched_date.png 丁）。
 */
@Composable
private fun LoanScheduleBox(rows: List<LoanRow>, key: String) {
    if (rows.isEmpty()) return
    val cute = LocalCute.current
    var open by rememberSaveable(key) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).clickable { open = !open }
            .semantics { contentDescription = "每期明細" }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("每期明細", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
        Icon(if (open) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
    }
    if (!open) return
    val w = listOf(0.8f, 0.5f, 1f, 0.9f, 1f, 1.3f)
    @Composable
    fun line(cells: List<String>, head: Boolean, mark: Boolean) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp))
                .background(if (mark) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else androidx.compose.ui.graphics.Color.Transparent)
                .padding(horizontal = 4.dp, vertical = 3.dp),
        ) {
            cells.forEachIndexed { i, c ->
                Text(
                    c, style = MaterialTheme.typography.labelMedium, color = if (head) cute.sub else MaterialTheme.colorScheme.onSurface,
                    textAlign = if (i == 0) TextAlign.Start else TextAlign.End, maxLines = 1, modifier = Modifier.weight(w[i]),
                )
            }
        }
    }
    fun n(v: Long) = "%,d".format(v)
    line(listOf("日期", "期數", "本金", "利息", "合計", "還欠"), head = true, mark = false)
    var year = -1
    rows.forEachIndexed { i, r ->
        val sp = r.split
        val dt = LocalDate.ofEpochDay(r.day)
        if (dt.year != year) {
            year = dt.year
            Text("$year 年", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
        }
        line(
            listOf("${dt.monthValue}/${dt.dayOfMonth}", "${sp.index}", n(sp.principal), n(sp.interest), n(sp.pay), n((sp.owe - sp.principal).coerceAtLeast(0L))),
            head = false, mark = i == 0,
        )
    }
    Text("（反白的是下一期；之後每期照那時候還欠的重算，實際以記下來的為準）", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(top = 4.dp))
}
