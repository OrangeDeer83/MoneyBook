package tw.moneybook.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.GOAL_DEFAULT_ICON
import tw.moneybook.app.Goal
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.formatMoney
import tw.moneybook.app.goalAccountOk
import tw.moneybook.app.goalFree
import tw.moneybook.app.perMonth
import tw.moneybook.app.sortedForList
import tw.moneybook.app.statusText
import java.time.LocalDate

/*
 * 存錢目標的畫面（使用者 12/12，草圖 ci-out/goal_plan.png、ci-out/goal_account.png）：
 * 我的 → 存錢目標（清單）→ 點一個目標（圓環進度、存進去／拿出來、紀錄）→ 新增／修改。
 * 存進去的錢還留在帳戶裡，只是標記（見 Goal.kt）。
 */

/** 目標的圖示：粉彩底色的圓角方塊＋圖示 */
@Composable
fun GoalIcon(g: Goal, size: Dp = 44.dp) = GoalIconOf(g.emoji, g.color, size)

@Composable
private fun GoalIconOf(emoji: String, color: Int, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size * 0.36f))
            .background(catColor(color).copy(alpha = if (LocalCute.current.dark) 0.30f else 0.32f)),
        contentAlignment = Alignment.Center,
    ) { IconGlyph(emoji, (size.value * 0.5f).sp) }
}

/** 進度條 */
@Composable
private fun GoalBar(frac: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(LocalCute.current.soft)) {
        if (frac > 0f) Box(Modifier.fillMaxWidth(frac.coerceAtLeast(0.04f)).height(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
    }
}

/** 進度的顏色：達成了用主色，其他用目標自己的顏色 */
@Composable
private fun goalColor(g: Goal): Color = if (g.reached) MaterialTheme.colorScheme.primary else catColor(g.color)

@Composable
fun GoalsScreen(vm: MoneyViewModel, onOpen: (Long?) -> Unit, onBack: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val today = LocalDate.now().toEpochDay()
    val list = d.goals.sortedForList()
    val active = list.filter { !it.archived }
    val archived = list.filter { it.archived }
    var showArchived by remember { mutableStateOf(false) }
    SubPage("存錢目標", onBack) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active.isEmpty()) {
                item {
                    EmptyHint(
                        d.prefs.mascot,
                        "還沒有存錢目標\n例如「日本旅遊 $60,000」，按「存進去」選從哪個帳戶存；錢還留在帳戶裡，只是先標記起來",
                    )
                }
            }
            items(active, key = { it.id }) { g -> GoalCard(g, today) { onOpen(g.id) } }
            item { OutlinedButton(onClick = { onOpen(null) }, modifier = Modifier.fillMaxWidth()) { Text("＋ 新增目標") } }
            if (archived.isNotEmpty()) {
                item {
                    SoftButton(
                        if (showArchived) "收起已封存的目標" else "已封存的目標（${archived.size}）",
                        { showArchived = !showArchived }, Modifier.fillMaxWidth(),
                    )
                }
                if (showArchived) items(archived, key = { it.id }) { g -> GoalCard(g, today) { onOpen(g.id) } }
            }
            item {
                Text(
                    "存進去的錢還在原本的帳戶裡，帳戶頁會寫「其中存錢目標」佔了多少；封存的目標不再佔帳戶的錢。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
        }
    }
}

@Composable
private fun GoalCard(g: Goal, today: Long, onClick: () -> Unit) {
    val cute = LocalCute.current
    val col = goalColor(g)
    CuteCard(Modifier.fillMaxWidth(), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            GoalIcon(g)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.name + if (g.archived) "（已封存）" else "", style = MaterialTheme.typography.titleMedium, color = if (g.archived) cute.sub else cute.ink)
                Text("${formatMoney(g.saved)} / ${formatMoney(g.target)}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            }
            Text("${(g.frac * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = if (g.reached) col else cute.ink)
        }
        Spacer(Modifier.height(10.dp))
        GoalBar(g.frac, col)
        Spacer(Modifier.height(6.dp))
        Text(g.statusText(today), style = MaterialTheme.typography.bodySmall, color = if (g.reached) col else cute.sub)
    }
}

/** 點進一個目標：圓環進度、還差多少、存進去／拿出來、每個帳戶存了多少、紀錄 */
@Composable
fun GoalScreen(vm: MoneyViewModel, id: Long, onEdit: (Long) -> Unit, onBack: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val g = d.goals.firstOrNull { it.id == id }
    if (g == null) {
        SubPage("存錢目標", onBack) { EmptyHint(d.prefs.mascot, "找不到這個目標") }
        return
    }
    val today = LocalDate.now().toEpochDay()
    var dialog by remember { mutableStateOf("") }
    var moveAsk by remember { mutableStateOf<tw.moneybook.app.GoalMove?>(null) }
    val col = goalColor(g)
    SubPage(g.name, onBack, actions = {
        CuteChip("修改", false, { onEdit(g.id) }, icon = "vec:pencil")
        Spacer(Modifier.width(8.dp))
    }) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        val track = cute.soft
                        Canvas(Modifier.size(180.dp).semantics { contentDescription = "進度 ${(g.frac * 100).toInt()}%" }) {
                            val w = 18.dp.toPx()
                            val s = Size(size.width - w, size.height - w)
                            val o = Offset(w / 2, w / 2)
                            drawArc(track, 0f, 360f, false, o, s, style = Stroke(w))
                            if (g.frac > 0f) drawArc(col, -90f, 360f * g.frac, false, o, s, style = Stroke(w, cap = StrokeCap.Round))
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(formatMoney(g.saved), style = MaterialTheme.typography.headlineSmall)
                            Text("目標 ${formatMoney(g.target)}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (d.prefs.mascot != "none") {
                            Mascot(d.prefs.mascot, if (g.reached) Mood.HAPPY else if (g.deadline != null && g.deadline < today) Mood.WORRIED else Mood.NORMAL, Modifier.size(44.dp), animate = false)
                            Spacer(Modifier.width(10.dp))
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (g.reached) "達成了！一共存了 ${formatMoney(g.saved)}"
                                else "還差 ${formatMoney(g.left)}" + (g.deadline?.let { "・期限 ${ymdText(it)}" } ?: ""),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            val pm = g.perMonth(today)
                            Text(
                                when {
                                    g.reached -> "可以封存，帳戶就不再標記這筆錢"
                                    g.deadline == null -> "沒有期限，慢慢來"
                                    (g.deadline ?: 0L) < today -> "已經過了期限，可以改期限或繼續存"
                                    else -> "每月存 ${formatMoney(pm ?: 0L)} 就來得及"
                                },
                                style = MaterialTheme.typography.bodySmall, color = if (g.reached) col else cute.sub,
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(colors = fillButtonColors(), onClick = { dialog = "save" }, modifier = Modifier.weight(1f).height(48.dp)) { Text("存進去") }
                    SoftButton("拿出來", { dialog = if (g.saved > 0L) "take" else "nothing" }, Modifier.weight(1f).height(48.dp))
                }
            }
            val by = g.byAccount()
            if (by.isNotEmpty()) {
                item { SectionTitle("存在哪些帳戶") }
                item {
                    CuteCard(Modifier.fillMaxWidth()) {
                        by.entries.sortedByDescending { it.value }.forEach { (aid, v) ->
                            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                val a = d.accMap[aid]
                                if (a != null) AccountIcon(a, 28.dp)
                                Spacer(Modifier.width(10.dp))
                                Text(a?.name ?: "（已刪除的帳戶）", modifier = Modifier.weight(1f))
                                Text(formatMoney(v), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
            if (g.moves.isNotEmpty()) {
                item { SectionTitle("紀錄") }
                items(g.moves.sortedWith(compareByDescending<tw.moneybook.app.GoalMove> { it.day }.thenByDescending { it.id }), key = { it.id }) { m ->
                    val a = d.accMap[m.accountId]
                    CuteCard(Modifier.fillMaxWidth(), onClick = { moveAsk = m }, padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    (if (m.amount > 0) "從 " else "拿出來（") + (a?.name ?: "已刪除的帳戶") + (if (m.amount > 0) "" else "）"),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(dayLabel(m.day), style = MaterialTheme.typography.bodySmall, color = cute.sub)
                            }
                            Text(
                                (if (m.amount > 0) "+" else "-") + formatMoney(kotlin.math.abs(m.amount)),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (m.amount > 0) cute.income else cute.expense,
                            )
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                    SoftButton(if (g.archived) "拿回來（取消封存）" else "封存", { if (g.archived) vm.goalArchive(g.id, false) else dialog = "archive" }, Modifier.weight(1f))
                    SoftButton("刪除目標", { dialog = "delete" }, Modifier.weight(1f), danger = true)
                }
            }
        }
    }
    when (dialog) {
        "save" -> GoalMoveDialog(vm, g, take = false) { dialog = "" }
        "take" -> GoalMoveDialog(vm, g, take = true) { dialog = "" }
        "nothing" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("還沒有存錢") },
            text = { Text("這個目標還沒有存進去的錢，先按「存進去」。") },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("知道了") } },
        )
        "archive" -> ConfirmDialog(
            "封存「${g.name}」？",
            "封存後帳戶不再標記這個目標的 ${formatMoney(g.saved)}（例如旅行去完了、錢花掉了）。紀錄會留著，之後可以拿回來。",
            "封存",
            onConfirm = { dialog = ""; vm.goalArchive(g.id, true); onBack() },
            onDismiss = { dialog = "" },
        )
        "delete" -> ConfirmDialog(
            "刪除「${g.name}」？",
            "目標和它的紀錄都會刪掉，帳戶不再標記這筆錢（帳戶的錢不會變）。",
            "刪除",
            onConfirm = { dialog = ""; vm.goalDelete(g.id); onBack() },
            onDismiss = { dialog = "" },
        )
    }
    moveAsk?.let { m ->
        ConfirmDialog(
            "刪除這筆紀錄？",
            "${dayLabel(m.day)} ${if (m.amount > 0) "存進去" else "拿出來"} ${formatMoney(kotlin.math.abs(m.amount))}（${d.accMap[m.accountId]?.name ?: "已刪除的帳戶"}）",
            "刪除",
            onConfirm = { moveAsk = null; vm.goalMoveDelete(g.id, m.id) },
            onDismiss = { moveAsk = null },
        )
    }
}

private fun ymdText(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.year}/${it.monthValue}/${it.dayOfMonth}" }

/**
 * 存進去／拿出來：選帳戶、金額、日期。
 * 存進去最多存帳戶「可以自由用」的（餘額扣掉已經標記的）；拿出來最多拿那個帳戶存在這個目標的。
 */
@Composable
private fun GoalMoveDialog(vm: MoneyViewModel, g: Goal, take: Boolean, onDismiss: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val bal = remember(d) { d.balances() }
    val by = g.byAccount()
    val accs = if (take) d.accounts.filter { it.id in by } else d.visibleAccounts.filter { goalAccountOk(it) }
    var accId by remember { mutableStateOf(if (take) by.maxByOrNull { it.value }?.key else d.defaultAccount(accs)) }
    var amountText by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(LocalDate.now().toEpochDay()) }
    var pick by remember { mutableStateOf("") }
    val tries = rememberNeedTries()
    val acc = accId?.let { d.accMap[it] }
    val amount = amountText.toLongOrNull() ?: 0L
    val limit = when {
        acc == null -> 0L
        take -> g.savedIn(acc.id)
        else -> d.goalFree(acc.id, bal[acc.id] ?: 0L)
    }
    val need = firstNeed(
        if (acc == null) Need("acc", if (take) "選要從哪個帳戶拿出來" else "選從哪個帳戶存") else null,
        if (amount <= 0L) Need("amount", if (take) "填拿出來多少" else "填存進去多少") else null,
        if (acc != null && amount > limit) Need(
            "amount",
            if (take) "${acc.name}在這個目標只存了 ${formatMoney(limit)}"
            else "${acc.name}可以自由用的只剩 ${formatMoney(limit)}（其他的已經存給目標了）",
        ) else null,
    )
    val nv = NeedView(need, tries.count)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (take) "從「${g.name}」拿出來" else "存進「${g.name}」") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (take) "從哪個帳戶拿出來" else "從哪個帳戶存", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                PickerButton(acc?.let { accLabel(it) } ?: "選擇帳戶", { pick = "acc" }, Modifier.needFrame(nv, "acc", RoundedCornerShape(14.dp)))
                nv.Message("acc")
                if (acc != null) {
                    Text(
                        if (take) "這個帳戶在目標裡有 ${formatMoney(limit)}"
                        else "可以自由用 ${formatMoney(limit)}（餘額 ${formatMoney(bal[acc.id] ?: 0L)}）",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub,
                    )
                }
                Text(if (take) "拿出來多少" else "存進去多少", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                AmountField(amountText, { amountText = it.filter { c -> c.isDigit() }.take(9) }, "0", if (take) "拿出來多少" else "存進去多少", Modifier.fillMaxWidth(), error = nv.on("amount"))
                nv.Message("amount")
                if (!take && acc != null && g.left > 0L && limit > 0L) {
                    val fill = minOf(g.left, limit)
                    SoftButton("填剩下的 ${formatMoney(fill)}", { amountText = fill.toString() }, compact = true)
                }
                Text("日期", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                PickerButton(dayLabel(day), { pick = "day" })
                Text(
                    if (take) "拿出來只是取消標記，帳戶的錢不會變。" else "錢還留在帳戶裡，只是標記給這個目標；帳戶餘額、總資產不會變。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (need != null) tries.count++
                else {
                    if (take) vm.goalTake(g.id, acc!!.id, amount, day) else vm.goalSave(g.id, acc!!.id, amount, day)
                    onDismiss()
                }
            }) { Text(if (take) "拿出來" else "存進去") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
    when (pick) {
        "acc" -> AccountPickDialog(vm, accs, accId, { accId = it.id; pick = "" }, { pick = "" }, title = if (take) "從哪個帳戶拿出來" else "從哪個帳戶存")
        "day" -> CuteDatePickerDialog(day, { day = it; pick = "" }, { pick = "" })
    }
}

/** 新增／修改目標：名稱、圖示、顏色、目標金額、期限（可以不填） */
@Composable
fun GoalEditScreen(vm: MoneyViewModel, id: Long?, onSaved: (Long) -> Unit, onClose: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val orig = remember(id) { id?.let { i -> d.goals.firstOrNull { it.id == i } } }
    var name by remember { mutableStateOf(orig?.name ?: "") }
    var emoji by remember { mutableStateOf(orig?.emoji ?: GOAL_DEFAULT_ICON) }
    var color by remember { mutableStateOf(orig?.color ?: 2) }
    var targetText by remember { mutableStateOf(orig?.target?.takeIf { it > 0L }?.toString() ?: "") }
    var deadline by remember { mutableStateOf(orig?.deadline) }
    var dialog by remember { mutableStateOf("") }
    val tries = rememberNeedTries()
    val target = targetText.toLongOrNull() ?: 0L
    val need = firstNeed(
        if (name.isBlank()) Need("name", "請輸入名稱") else null,
        if (target <= 0L) Need("target", "填目標金額") else null,
    )
    val nv = NeedView(need, tries.count)
    val dirty = orig == null && (name.isNotBlank() || targetText.isNotEmpty()) ||
        orig != null && (name != orig.name || emoji != orig.emoji || color != orig.color || target != orig.target || deadline != orig.deadline)
    fun save() {
        if (need != null) { tries.count++; return }
        val gid = vm.saveGoal(id, name, emoji, color, target, deadline)
        if (id == null) onSaved(gid) else onClose()
    }
    androidx.activity.compose.BackHandler(enabled = dirty) { dialog = "unsaved" }
    SubPage(
        if (orig == null) "新增目標" else "修改目標", { if (dirty) dialog = "unsaved" else onClose() },
        actions = if (orig != null) ({ IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Filled.Delete, contentDescription = "刪除", tint = cute.expense) } }) else null,
    ) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GoalField("名稱") {
                Row {
                    Box(
                        Modifier.padding(top = 2.dp).clip(RoundedCornerShape(18.dp)).clickable { dialog = "icon" }
                            .semantics { contentDescription = "換圖示" },
                    ) { GoalIconOf(emoji, color, 52.dp) }
                    Spacer(Modifier.width(10.dp))
                    OutlinedTextField(
                        name, { name = it.take(20) }, placeholder = { Text("例如 日本旅遊、緊急預備金") }, singleLine = true,
                        isError = nv.on("name"), supportingText = nv.supporting("name"), shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f).needInView(nv, "name"),
                    )
                }
            }
            GoalField("顏色") { ColorDots(CatColors, color) { color = it } }
            GoalField("目標金額") {
                AmountField(targetText, { targetText = it.filter { c -> c.isDigit() }.take(10) }, "0", "目標金額", Modifier.fillMaxWidth().needInView(nv, "target"), error = nv.on("target"), maxDigits = 10)
                nv.Message("target")
            }
            GoalField("期限（可以不填）") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PickerButton(deadline?.let { ymdText(it) } ?: "沒有期限", { dialog = "deadline" }, Modifier.weight(1f))
                    if (deadline != null) SoftButton("不設期限", { deadline = null }, compact = true)
                }
                val today = LocalDate.now().toEpochDay()
                val preview = deadline?.let { dl -> Goal(0, "", target = target, deadline = dl, moves = orig?.moves ?: emptyList()).perMonth(today) }
                Text(
                    if (preview != null) "每月要存 ${formatMoney(preview)} 才來得及" else "有期限的話，會算每個月要存多少",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            Text(
                "存好之後，在目標頁按「存進去」選從哪個帳戶存；錢還留在帳戶裡，只是先標記起來。",
                style = MaterialTheme.typography.bodySmall, color = cute.sub, textAlign = TextAlign.Start,
            )
            Button(colors = fillButtonColors(), onClick = { save() }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("儲存") }
            Spacer(Modifier.height(24.dp))
        }
    }
    ItemIconPicker(vm, emoji, GOAL_DEFAULT_ICON, dialog == "icon", { if (dialog == "icon") dialog = "" }) { emoji = it }
    when (dialog) {
        "deadline" -> CuteDatePickerDialog(deadline ?: LocalDate.now().plusMonths(6).toEpochDay(), { deadline = it; dialog = "" }, { dialog = "" }, title = "期限")
        "unsaved" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("還沒儲存") },
            text = { Text("你有還沒儲存的修改，要離開嗎？") },
            confirmButton = { TextButton(onClick = { dialog = ""; onClose() }) { Text("不儲存") } },
            dismissButton = { TextButton(onClick = { dialog = "" }) { Text("繼續編輯") } },
        )
        "delete" -> if (orig != null) ConfirmDialog(
            "刪除「${orig.name}」？",
            "目標和它的紀錄都會刪掉，帳戶不再標記這筆錢（帳戶的錢不會變）。",
            "刪除",
            onConfirm = { dialog = ""; vm.goalDelete(orig.id); onClose() },
            onDismiss = { dialog = "" },
        )
    }
}

@Composable
private fun GoalField(label: String, content: @Composable () -> Unit) {
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalCute.current.sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
        content()
    }
}
