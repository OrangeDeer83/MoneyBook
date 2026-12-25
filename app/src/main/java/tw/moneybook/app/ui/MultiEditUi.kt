package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.TxType
import tw.moneybook.app.canChangeAccount
import tw.moneybook.app.canChangeShop
import tw.moneybook.app.multiAccounts
import tw.moneybook.app.pickKind
import tw.moneybook.app.pickSuggestions
import tw.moneybook.app.pickedTags
import tw.moneybook.app.shopSuggestions
import tw.moneybook.app.skippedNote
import tw.moneybook.app.withAccount
import tw.moneybook.app.withDay
import tw.moneybook.app.withTagAdded
import tw.moneybook.app.withTagRemoved

/*
 * 多筆一起改的畫面（使用者 12/25，草圖 ci-out/multi_edit.png）：
 * 搜尋右上「多選」或長按一筆、明細長按一筆開始；上面 PickBar（已選幾筆、全選、取消），每一筆前面有勾選框（PickRow），
 * 下面 PickActions：改分類、改帳戶、改日期、更多…（改標籤、改店家、移到別本帳本、刪除），改完都可以復原。
 */

/** 多選時最上面：已選幾筆、全選、取消 */
@Composable
fun PickBar(count: Int, onAll: () -> Unit, onCancel: () -> Unit, modifier: Modifier = Modifier) {
    val cute = LocalCute.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cute.soft).padding(start = 16.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("已選 $count 筆", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = onAll) { Text("全選") }
        TextButton(onClick = onCancel) { Text("取消") }
    }
}

/** 多選時的一筆：前面一個勾選框；content 裡那一列點下去也要呼叫 toggle */
@Composable
fun PickRow(on: Boolean, toggle: () -> Unit, content: @Composable () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(on, { toggle() })
        Box(Modifier.weight(1f)) { content() }
    }
}

/**
 * 多選時下面一排按鈕和各個視窗。ids 是選到的記錄；改好（或刪好、移走）呼叫 onDone 結束多選。
 * navPad：直拿的明細是放在原本導覽列的位置，要自己留系統導覽列的空間。
 * host：開著哪個視窗由外面記著、視窗也由外面畫（PickDialogs）；明細直拿、橫拿這一排在不同位置，轉方向視窗才不會不見（使用者 12/25）
 */
@Composable
fun PickActions(vm: MoneyViewModel, ids: Set<Long>, onDone: () -> Unit, modifier: Modifier = Modifier, navPad: Boolean = false, host: PickState? = null) {
    val own = remember { PickState() }
    val st = host ?: own
    val d = vm.data
    val cute = LocalCute.current
    val list = d.txns.filter { it.id in ids }
    val n = list.size
    // 不能改時的紅字（選的東西換了就收起來）
    var err by st::err
    var dialog by st::dialog
    LaunchedEffect(ids) { if (st.errFor != ids) { st.errFor = ids; err = null } }
    fun need(): Boolean {
        if (n == 0) { err = "還沒有選，點一筆勾起來"; return false }
        return true
    }
    Column(
        modifier.fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), clip = false)
            .background(cute.card, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .then(if (navPad) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 14.dp, vertical = 10.dp),
    ) {
        err?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = cute.expense, modifier = Modifier.padding(start = 4.dp, bottom = 6.dp)) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            // 四個一樣淺色、一樣寬，字都寫「改…」（使用者 12/25，草圖 ci-out/pick_bar.png ②）
            SoftButton("改分類", {
                if (need()) { if (pickKind(list) == null) err = "選的有支出也有收入（或轉帳），請只選一種再改分類" else dialog = "cat" }
            }, Modifier.weight(1f), compact = true)
            // 改帳戶放外面、改標籤收進更多（使用者 12/25，草圖 ci-out/pick_bar2.png 丙）
            SoftButton("改帳戶", {
                if (need()) { if (list.none { it.canChangeAccount(d) }) err = "選的都是轉帳、分期、外幣或欠款，不能一起改帳戶" else dialog = "acc" }
            }, Modifier.weight(1f), compact = true)
            SoftButton("改日期", { if (need()) dialog = "day" }, Modifier.weight(1f), compact = true)
            SoftButton("更多…", { if (need()) dialog = "more" }, Modifier.weight(1f), compact = true)
        }
    }
    if (host == null) PickDialogs(vm, ids, own, onDone)
}

/** 多選那一排按鈕的狀態：不能改時的紅字、開著哪個視窗 */
@androidx.compose.runtime.Stable
class PickState {
    var err by mutableStateOf<String?>(null)
    var dialog by mutableStateOf("")
    /** 紅字是選了哪些時寫的（選的東西換了才收起來，轉方向不收） */
    var errFor: Set<Long>? = null
}

/** 多選的各個視窗 */
@Composable
fun PickDialogs(vm: MoneyViewModel, ids: Set<Long>, st: PickState, onDone: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val list = d.txns.filter { it.id in ids }
    val n = list.size
    var err by st::err
    var dialog by st::dialog
    fun close() { dialog = "" }
    fun done() { dialog = ""; onDone() }
    when (dialog) {
        "cat" -> {
            val kind = pickKind(list) ?: TxType.EXPENSE
            val same = list.map { it.categoryId }.distinct().singleOrNull()
            SubCatPickDialog(d, same, { id ->
                val name = d.catMap[id]?.name ?: ""
                if (vm.editMany(ids, "分類一樣，不用改", { k -> "已把 $k 筆改成「$name」" }) { it.copy(categoryId = id) } > 0) done() else close()
            }, { close() }, kind = kind, title = "$n 筆改成哪個分類")
        }
        "tag" -> TagDialog(vm, ids, { close() }) { done() }
        "day" -> {
            val same = list.map { it.day }.distinct().singleOrNull() ?: LocalDate.now().toEpochDay()
            CuteDatePickerDialog(same, { day ->
                val dd = LocalDate.ofEpochDay(day)
                if (vm.editMany(ids, "日期一樣，不用改", { k -> "已把 $k 筆移到 ${dd.monthValue}/${dd.dayOfMonth}" }) { it.withDay(day) } > 0) done() else close()
            }, { close() }, title = "$n 筆改到哪一天")
        }
        "more" -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("更多（選了 $n 筆）") },
            text = {
                Column {
                    @Composable
                    fun item(label: String, sub: String, danger: Boolean = false, onClick: () -> Unit) {
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 10.dp)) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, color = if (danger) cute.expense else MaterialTheme.colorScheme.onSurface)
                            if (sub.isNotEmpty()) Text(sub, style = MaterialTheme.typography.labelSmall, color = cute.sub)
                        }
                    }
                    item("改標籤", "加上或拿掉一個標籤") { dialog = "tag" }
                    item("改店家", "整個換掉") {
                        if (list.none { it.canChangeShop() }) { err = "選的都是轉帳，沒有店家"; close() } else dialog = "shop"
                    }
                    item("移到別本帳本", "") {
                        if (d.books.size < 2) { err = "只有一本帳本，先到「我的 → 帳本管理」新增"; close() } else dialog = "book"
                    }
                    item("刪除", "可以復原", danger = true) { dialog = "del" }
                }
            },
            confirmButton = { TextButton(onClick = { close() }) { Text("關閉") } },
        )
        "acc" -> {
            val ok = list.filter { it.canChangeAccount(d) }
            val skip = n - ok.size
            val same = ok.map { it.accountId }.distinct().singleOrNull()
            AccountPickDialog(vm, d.multiAccounts(), same, { a ->
                val r = vm.editMany(ok.map { it.id }.toSet(), "帳戶一樣，不用改", { k -> "已把 $k 筆改到「${a.name}」" + skippedNote(skip, "是轉帳、分期、外幣或欠款") }) { it.withAccount(a.id) }
                if (r > 0) done() else close()
            }, { close() }, title = "${ok.size} 筆改到哪個帳戶")
        }
        "shop" -> {
            val ok = list.filter { it.canChangeShop() }
            ShopDialog(vm, ok.size, { close() }) { s ->
                val r = vm.editMany(ok.map { it.id }.toSet(), "店家一樣，不用改", { k -> "已把 $k 筆的店家改成「$s」" + skippedNote(n - ok.size, "是轉帳") }) { it.copy(shop = s) }
                if (r > 0) done() else close()
            }
        }
        "book" -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("$n 筆移到哪一本帳本") },
            text = {
                Column {
                    d.books.filter { it.id != d.currentBook.id }.forEach { b ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                                if (vm.editMany(ids, "已經在這本帳本", { k -> "已把 $k 筆移到「${b.name}」帳本" }) { it.copy(bookId = b.id) } > 0) done() else close()
                            }.padding(horizontal = 8.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconGlyph(b.emoji, 20.sp)
                            Text(b.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { close() }) { Text("取消") } },
        )
        "del" -> AlertDialog(
            onDismissRequest = { close() },
            title = { Text("刪除 $n 筆？") },
            text = { Text("刪掉後可以按提示上的「復原」。") },
            confirmButton = { TextButton(onClick = { if (vm.deleteMany(ids) > 0) done() else close() }) { Text("刪除", color = cute.expense) } },
            dismissButton = { TextButton(onClick = { close() }) { Text("取消") } },
        )
    }
}

/** 一起加上或拿掉一個標籤 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TagDialog(vm: MoneyViewModel, ids: Set<Long>, onDismiss: () -> Unit, onDone: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val list = d.txns.filter { it.id in ids }
    val have = pickedTags(list)
    var mode by remember { mutableIntStateOf(0) }
    var typed by remember { mutableStateOf("") }
    var tries by remember { mutableIntStateOf(0) }
    fun add(tag: String) {
        val t = tag.trim().removePrefix("#").trim()
        if (t.isEmpty()) { tries++; return }
        if (vm.editMany(ids, "都已經有「#$t」了", { k -> "已把 $k 筆加上「#$t」" }) { it.withTagAdded(t) } > 0) onDone() else onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("標籤（選了 ${list.size} 筆）") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PillSegment(listOf("加上標籤", "拿掉標籤"), mode, { mode = it })
                if (mode == 0) {
                    val bad = tries > 0 && typed.isBlank()
                    OutlinedTextField(
                        typed, { typed = it.take(12) }, singleLine = true, placeholder = { Text("新的標籤") },
                        isError = bad, supportingText = if (bad) ({ Text("請輸入標籤，或點下面用過的") }) else null,
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "新的標籤" },
                    )
                    val all = d.allTags()
                    if (all.isNotEmpty()) {
                        Text("用過的（點一下就加上）", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            all.forEach { t -> CuteChip("#$t", false, { add(t) }) }
                        }
                    }
                } else if (have.isEmpty()) {
                    Text("選的記錄都沒有標籤", color = cute.sub)
                } else {
                    Text("點要拿掉的標籤", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        have.forEach { t ->
                            CuteChip("#$t", false, {
                                if (vm.editMany(ids, "沒有「#$t」", { k -> "已把 $k 筆拿掉「#$t」" }) { it.withTagRemoved(t) } > 0) onDone() else onDismiss()
                            })
                        }
                    }
                }
            }
        },
        confirmButton = { if (mode == 0) TextButton(onClick = { add(typed) }) { Text("加上") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 一起改店家：打字或點用過的店家（照打的字篩選） */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShopDialog(vm: MoneyViewModel, count: Int, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    var typed by remember { mutableStateOf("") }
    var tries by remember { mutableIntStateOf(0) }
    val sugg = remember(d) { d.shopSuggestions() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$count 筆的店家改成") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val bad = tries > 0 && typed.isBlank()
                OutlinedTextField(
                    typed, { typed = it.take(30) }, singleLine = true, placeholder = { Text("店家") },
                    isError = bad, supportingText = if (bad) ({ Text("請輸入店家") }) else null,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "店家" },
                )
                val show = pickSuggestions(sugg, typed).take(12)
                if (show.isNotEmpty()) {
                    Text("用過的店家", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        show.forEach { s -> CuteChip(s, s == typed.trim(), { typed = s }) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { if (typed.isBlank()) tries++ else onPick(typed.trim()) }) { Text("改好") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
