package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.font.FontWeight
import tw.moneybook.app.InstWarn
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Txn
import tw.moneybook.app.formatMoney
import tw.moneybook.app.instDefaultStart
import tw.moneybook.app.instFrom
import tw.moneybook.app.instGroupTxns
import tw.moneybook.app.instLogMd
import tw.moneybook.app.instLogsOf
import tw.moneybook.app.instStarts
import tw.moneybook.app.instText

/*
 * 分期整組處理的視窗（使用者 12/12，草圖 ci-out/inst_regroup.png ①、ci-out/inst_manage.png ①③④）
 */

/** 這組分期記了第幾期到第幾期：「第 6～12 期」 */
private fun rangeText(list: List<Txn>): String {
    val a = list.minOf { it.instIndex }
    val b = list.maxOf { maxOf(it.instIndex, it.instTo) }
    return if (a == b) "第 $a 期" else "第 $a～$b 期"
}

private fun md(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.monthValue}/${it.dayOfMonth}" }

/**
 * 整組重新編輯按儲存時：有期數跟別期不一樣就逐期列出來（使用者 12/12，草圖 ci-out/inst_regroup_warn.png）。
 * 只提醒、不擋：取消＝回到畫面什麼都不動，仍要儲存＝照樣整組重新拆（可以復原）
 */
@Composable
fun InstRegroupWarnDialog(warns: List<InstWarn>, onDismiss: () -> Unit, onSave: () -> Unit) {
    val red = LocalCute.current.expense
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("這組有幾期跟別期不一樣") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("存了會整組照這裡重新拆，下面這些會變回跟其他期一樣：", style = MaterialTheme.typography.bodyMedium)
                for (w in warns) {
                    val c = if (w.red) red else MaterialTheme.colorScheme.onSurface
                    Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.padding(top = 7.dp, end = 8.dp).clip(RoundedCornerShape(50)).background(c).padding(3.dp))
                        Text(w.head + "  ", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = c)
                        Text(w.text, style = MaterialTheme.typography.bodyMedium, color = if (w.red) red else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Text("存了還是可以按「復原」。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = { TextButton(onClick = onSave) { Text("仍要儲存") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 刪分期的某一期：只刪這期／整組刪除（都可以復原）。左滑刪除（MoneyApp）、修改頁的垃圾桶都用這個。
 * onDone：刪了以後（修改頁要關掉）
 */
@Composable
fun InstDeleteDialog(vm: MoneyViewModel, t: Txn, onDismiss: () -> Unit, onDone: () -> Unit = {}) {
    val group = vm.data.instGroupTxns(t.instGroup ?: -1L)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("刪除分期記錄") },
        text = {
            Text(
                if (group.size > 1) "這筆是${t.instText()}（整組記了${rangeText(group)}，共 ${group.size} 筆），要只刪這一期，還是整組一起刪？"
                else "這筆是${t.instText()}，要刪掉嗎？"
            )
        },
        confirmButton = {
            Row {
                TextButton(onClick = { onDismiss(); vm.deleteWithUndo(t.id, askInst = false); onDone() }) { Text(if (group.size > 1) "只刪這期" else "刪除") }
                if (group.size > 1) TextButton(onClick = { onDismiss(); vm.deleteInstGroup(t.id); onDone() }) {
                    Text("整組刪除", color = LocalCute.current.expense)
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 修改頁點「分期 7/12 ›」：整組重新編輯／剩下的期數（草圖 ci-out/inst_manage.png ①） */
@Composable
fun InstGroupDialog(vm: MoneyViewModel, t: Txn, onReedit: () -> Unit, onRemain: () -> Unit, onDismiss: () -> Unit, onLog: () -> Unit = {}) {
    val cute = LocalCute.current
    val group = vm.data.instGroupTxns(t.instGroup ?: -1L)
    if (group.isEmpty()) { LaunchedEffect(Unit) { onDismiss() }; return }
    val today = LocalDate.now().toEpochDay()
    val name = t.categoryId?.let { vm.data.catMap[it]?.name } ?: t.note.ifBlank { "分期" }
    val past = group.filter { it.day <= today }
    val future = group.filter { it.day > today }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$name・分 ${t.instTotal} 期（記了${rangeText(group)}）") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    listOfNotNull(
                        past.takeIf { it.isNotEmpty() }?.let { "已經過了${rangeText(it)}" },
                        future.takeIf { it.isNotEmpty() }?.let { "還沒到${rangeText(it)}" },
                    ).joinToString("，"),
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
                @Composable
                fun option(title: String, sub: String, onClick: () -> Unit) {
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cute.soft).clickable(onClick = onClick)
                            .semantics { contentDescription = title }.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text("$title  ›", style = MaterialTheme.typography.titleSmall)
                        Text(sub, style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                }
                option("整組重新編輯", "記錯了：總額、期數、已繳幾期、日期、分類、備註、店家", onReedit)
                option("剩下的期數", "提前結清，或退貨／取消不用再付", onRemain)
                // 最近分期紀錄（使用者 12/12，草圖 ci-out/inst_history.png ①）：點哪一期都有
                val logs = vm.data.instLogsOf(t.instGroup ?: -1L)
                option(
                    "這組的紀錄（${logs.size}）",
                    "最近 30 天這組改過什麼，可以改回去" + (logs.lastOrNull()?.let { "。最近一次：${instLogMd(it.at)} ${it.title}" } ?: ""),
                    onLog,
                )
                Text("平常在修改頁改東西，還是只改這一期", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/**
 * 剩下的期數（草圖 ci-out/inst_manage.png ③④）：從第幾期開始（預設還沒到的第一期）、
 * 一次付清（記一筆，金額預設剩下的加起來、日期預設今天）或不用付了（直接刪掉）
 */
@Composable
fun InstRemainDialog(vm: MoneyViewModel, t: Txn, onDismiss: () -> Unit, onDone: () -> Unit) {
    val cute = LocalCute.current
    val today = LocalDate.now().toEpochDay()
    val group = remember { vm.data.instGroupTxns(t.instGroup ?: -1L) }
    val starts = remember { instStarts(group) }
    if (starts.isEmpty()) { LaunchedEffect(Unit) { onDismiss() }; return }
    var from by remember { mutableIntStateOf(instDefaultStart(group, today)?.instIndex ?: starts.last().instIndex) }
    var payoff by remember { mutableStateOf(true) }
    var pickFrom by remember { mutableStateOf(false) }
    var pickDay by remember { mutableStateOf(false) }
    var day by remember { mutableLongStateOf(today) }
    val gone = instFrom(group, from)
    val goneSum = gone.sumOf { it.amount }
    val last = t.instTotal
    var amtText by remember(from) { mutableStateOf(goneSum.toString()) }
    val amount = amtText.filter { it.isDigit() }.toLongOrNull() ?: 0L
    val startTxn = starts.firstOrNull { it.instIndex == from }
    val tries = rememberNeedTries()
    val need = firstNeed(if (payoff && amount <= 0L) Need("amt", "請輸入結清金額") else null)
    val nv = NeedView(need, tries.count)
    val range = if (from >= last) "第 $last 期" else "第 $from～$last 期"
    fun startLabel(s: Txn): String {
        val n = instFrom(group, s.instIndex)
        return "第 ${s.instIndex} 期（${md(s.day)}）起，共 ${n.size} 筆 ${formatMoney(n.sumOf { it.amount })}"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("剩下的期數") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("從哪一期開始", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                Box {
                    PickerButton(startTxn?.let { startLabel(it) } ?: "第 $from 期", { pickFrom = true }, Modifier.semantics { contentDescription = "從哪一期開始" })
                    DropdownMenu(pickFrom, { pickFrom = false }) {
                        starts.forEach { s -> DropdownMenuItem(text = { Text(startLabel(s)) }, onClick = { from = s.instIndex; pickFrom = false }) }
                    }
                }
                Text("預設是還沒到的第一期，可以改", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                @Composable
                fun radio(label: String, on: Boolean, onClick: () -> Unit) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(on, onClick)
                        Text(label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                radio("一次付清（提前結清）", payoff) { payoff = true }
                radio("不用付了（退貨、取消）", !payoff) { payoff = false }
                if (payoff) {
                    Text("結清金額", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    AmountField(amtText, { amtText = it }, "0", "結清金額", Modifier.fillMaxWidth(), error = nv.on("amt"), maxDigits = 9)
                    nv.Message("amt")
                    Text("照剩下 ${gone.size} 筆加起來，銀行有收手續費或少收利息可以改", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    Text("哪天付", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    PickerButton(dayLabel(day), { pickDay = true }, Modifier.semantics { contentDescription = "哪天付" })
                    Text(
                        "${range}刪掉，改記一筆 ${formatMoney(amount)}「提前結清（$range）」，分類、帳戶照原本的",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    )
                } else {
                    Text(
                        "${range}直接刪掉" + (group.filter { it.instIndex < from }.takeIf { it.isNotEmpty() }?.let { "，${rangeText(it)}保留" } ?: "") +
                            "。銀行有退前面的錢，另外記退款",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (need != null) { tries.count++; return@TextButton }
                onDismiss(); vm.instRemain(t.id, from, payoff, amount, day); onDone()
            }) {
                if (payoff) Text("結清") else Text("刪掉", color = cute.expense)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    if (pickDay) CuteDatePickerDialog(day, { day = it; pickDay = false }, { pickDay = false }, title = "哪天付")
}
