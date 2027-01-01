package tw.moneybook.app.ui

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import tw.moneybook.app.AppData
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.ShareItem
import tw.moneybook.app.SharePack
import tw.moneybook.app.amountText
import tw.moneybook.app.formatMoney
import tw.moneybook.app.label
import tw.moneybook.app.isDebt
import tw.moneybook.app.paidUnits
import tw.moneybook.app.remainingTwd
import tw.moneybook.app.matchShareCat
import tw.moneybook.app.parseShare
import tw.moneybook.app.shareAccounts
import tw.moneybook.app.shareDefaultAccount
import tw.moneybook.app.shareDraft
import tw.moneybook.app.shareImported
import tw.moneybook.app.shareItems
import tw.moneybook.app.shareLooksRecorded
import tw.moneybook.app.shareRecordedLike
import tw.moneybook.app.sharePeopleMatch
import tw.moneybook.app.aliasLocal
import tw.moneybook.app.text

/*
 * 欠款分享（使用者 12/23，草圖 ci-out/debt_share.png）：
 * ① 某個人的頁面右上角「分享」→ ShareDebtDialog：自己在對方那邊叫什麼、要分享哪些 → 用 Android 分享交給 LINE 等
 * ③ 對方把訊息分享給記帳本（或在報銷頁按「匯入別人分享的帳」貼上）→ ShareImportScreen：這是誰、勾要匯入哪些 → 一次記好
 * 第二版（使用者 12/24，草圖 ci-out/share2.png）：分享時對方的名字也能改（會記住）；匯入時選我是訊息裡的哪一個、
 * 對方用填的（下面列名字有一樣字的現有的人，打新的名字就是新的人）；每一筆和選分類都有圖示
 * 第三版（使用者 12/24，草圖 ci-out/share_alias.png）：匯入時訊息裡的名字記成誰會記住，跟分享的「對方叫什麼」同一份
 * 第四版（使用者 1/1，草圖 ci-out/share_code.png）：對方沒有用記帳本時可以不附代碼，只傳清單
 */

/** 分享給 who：還沒結清的「他欠我」「我欠他」可以各自勾要不要分享 */
@Composable
fun ShareDebtDialog(vm: MoneyViewModel, who: String, onDismiss: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val ctx = LocalContext.current
    val all = remember(d, who) { d.shareItems(who, "") }
    val a = all.filter { it.dir == 0 }
    val b = all.filter { it.dir == 1 }
    var name by rememberSaveable { mutableStateOf(d.prefs.myName) }
    // 訊息裡寫的對方名字：預設是這邊記的名字，改過會記住（使用者 12/24）
    var other by rememberSaveable { mutableStateOf(d.prefs.shareAlias[who] ?: who) }
    var withA by rememberSaveable { mutableStateOf(true) }
    var withB by rememberSaveable { mutableStateOf(true) }
    // 附不附代碼：預設關掉，對方也用記帳本再打開，每個人分開記（使用者 1/1，草圖 ci-out/share_code.png）
    var code by rememberSaveable { mutableStateOf(who.trim() in d.prefs.shareCode) }
    val tries = rememberNeedTries()
    val need = firstNeed(
        if (name.isBlank()) Need("name", "請輸入你在${who}那邊的名字") else null,
        if (other.isBlank()) Need("other", "請輸入對方的名字") else null,
        if ((a.isEmpty() || !withA) && (b.isEmpty() || !withB)) Need("pick", "請勾要分享哪些") else null,
    )
    val nv = NeedView(need, tries.count)
    fun total(l: List<ShareItem>) = (if (l.any { it.cur.isNotEmpty() }) "約 " else "") + formatMoney(l.sumOf { it.amount })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("分享給$who") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (all.isEmpty()) {
                    Text("跟${who}的帳都結清了，沒有可以分享的。", style = MaterialTheme.typography.bodyMedium)
                    return@Column
                }
                Text("你叫什麼（${who}那邊會看到的名字）", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                OutlinedTextField(
                    name, { name = it.take(20) }, singleLine = true, placeholder = { Text("例如 小明") },
                    isError = nv.on("name"), supportingText = nv.supporting("name"),
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "我的名字" },
                )
                Text("對方叫什麼（訊息裡寫的名字）", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                // 記住的名字（分享或匯入時記的，使用者 12/24）：還沒改的話寫一下是記住的
                val remembered = d.prefs.shareAlias[who]
                OutlinedTextField(
                    other, { other = it.take(20) }, singleLine = true,
                    isError = nv.on("other"),
                    supportingText = nv.supporting("other")
                        ?: if (remembered != null && other.trim() == remembered) ({ Text("上次分享或匯入時記住的") }) else null,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = "對方的名字" },
                )
                Text("要分享哪些（還沒結清的）", style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 4.dp))
                @Composable
                fun pick(text: String, on: Boolean, set: (Boolean) -> Unit) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { set(!on) }.needFrame(nv, "pick", RoundedCornerShape(12.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, set)
                        Text(text, style = MaterialTheme.typography.bodyLarge)
                    }
                }
                if (a.isNotEmpty()) pick("${who}欠我 ${a.size} 筆 ${total(a)}", withA) { withA = it }
                if (b.isNotEmpty()) pick("我欠${who} ${b.size} 筆 ${total(b)}", withB) { withB = it }
                nv.Message("pick")
                SwitchLine(
                    "附上記帳本的代碼",
                    if (code) "${who}也用記帳本，可以一次匯入" else "${who}沒有用記帳本，只傳看得懂的清單",
                    code,
                ) { code = it }
                Text(
                    "會變成一段文字，用 LINE 等傳給${who}。不會上傳到任何地方。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 4.dp),
                )
            }
        },
        confirmButton = {
            if (all.isNotEmpty()) TextButton(onClick = {
                if (need != null) { tries.count++; return@TextButton }
                val id = vm.prepareShare(name, who, other, code)
                val items = vm.data.shareItems(who, id, oweMe = withA, iOwe = withB)
                val text = SharePack(name.trim(), other.trim(), LocalDate.now().toEpochDay(), items).text(code)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, text)
                }
                // 分享選單裡不要出現記帳本自己
                val chooser = Intent.createChooser(send, "分享給$who")
                    .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(android.content.ComponentName(ctx, tw.moneybook.app.MainActivity::class.java)))
                onDismiss()
                ctx.startActivity(chooser)
            }) { Text("分享") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (all.isEmpty()) "關閉" else "取消") } },
    )
}

/** 帳本裡出現過的對象（報銷、欠款），用過越多次越前面 */
private fun AppData.sharePeople(): List<String> {
    val n = HashMap<String, Int>()
    for (t in bookTxns) {
        t.items.forEach { r -> r.who.trim().takeIf { it.isNotEmpty() }?.let { n[it] = (n[it] ?: 0) + 1 } }
        t.debtItems.forEach { r -> r.who.trim().takeIf { it.isNotEmpty() }?.let { n[it] = (n[it] ?: 0) + 1 } }
    }
    return n.entries.sortedByDescending { it.value }.map { it.key }
}

/**
 * 匯入別人分享的帳：vm.shareText 是從別的 App 分享過來的文字；沒有（或讀不懂）時先貼上。
 * 匯入好了呼叫 onDone（那個人的名字），回到報銷頁那個人的頁面。
 */
@Composable
fun ShareImportScreen(vm: MoneyViewModel, onDone: (String) -> Unit, onBack: () -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val clip = LocalClipboardManager.current
    var raw by rememberSaveable { mutableStateOf(vm.shareText ?: "") }
    val pack = remember(raw) { parseShare(raw) }
    // 從別的 App 分享過來但讀不懂：顯示貼上的畫面和提示
    var pasteTries by remember { mutableStateOf(if (vm.shareText != null && pack == null) 1 else 0) }
    // 返回：報銷頁從總覽開始（從報銷頁進來的也是從總覽按的；換頁動畫時前一頁可能又記了某個人，所以在這裡清）
    val close = { vm.shareText = null; vm.reimbPerson = null; onBack() }
    SubPage(if (pack != null && pack.from.isNotEmpty()) "匯入${pack.from}分享的帳" else "匯入別人分享的帳", close) {
        if (pack == null) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "朋友用記帳本按「分享」、打開「附上記帳本的代碼」傳給你的訊息，長按訊息 → 分享 → 記帳本就能直接匯入；也可以複製整則訊息貼在下面。",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
                var input by rememberSaveable { mutableStateOf("") }
                val bad = pasteTries > 0
                OutlinedTextField(
                    input, { input = it }, label = { Text("貼上訊息") },
                    isError = bad, supportingText = if (bad) ({ Text("這段文字裡沒有記帳本的代碼（最後一行 #MB1: 開頭）。請貼上整則訊息，或請對方分享時打開「附上記帳本的代碼」") }) else null,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp).semantics { contentDescription = "貼上訊息" },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton("從剪貼簿貼上", { input = clip.getText()?.text ?: "" }, Modifier.weight(1f))
                    Button(
                        colors = fillButtonColors(), modifier = Modifier.weight(1f),
                        onClick = { if (parseShare(input) == null) pasteTries++ else { pasteTries = 0; raw = input } },
                    ) { Text("下一步") }
                }
            }
            return@SubPage
        }
        ShareImportBody(vm, pack) { who, msgName, list ->
            vm.importShared(list, msgName, who)
            vm.shareText = null
            onDone(who)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShareImportBody(vm: MoneyViewModel, pack: SharePack, onImport: (String, String, List<Pair<tw.moneybook.app.TxnDraft, String>>) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val people = remember(d) { d.sharePeople() }
    // 我是訊息裡的哪一個（使用者 12/24）：預設是分享給的那個人（to）；選了分享的人（from），欠我／我欠對調
    val canSwap = pack.to.isNotBlank() && pack.from.isNotBlank() && pack.to != pack.from
    var meFrom by rememberSaveable { mutableStateOf(false) }
    val items = remember(pack, meFrom) { if (meFrom) pack.items.map { it.copy(dir = 1 - it.dir) } else pack.items }
    val otherName = if (meFrom) pack.to else pack.from
    // 訊息裡的名字以前記成誰（使用者 12/24，草圖 ci-out/share_alias.png）：記過就直接填好
    val alias = d.prefs.shareAlias
    fun localOf(msg: String) = alias.aliasLocal(msg) ?: msg
    var who by rememberSaveable { mutableStateOf(localOf(pack.from)) }
    // 每一筆：勾了沒、分類、帳戶（只有「他欠我」要選帳戶）；key 是對方那筆的代號。
    // 這三個只存使用者自己改過的，沒改過的照預設算：分類照名稱對、帳戶照預設、好像記過了的先不勾（名字改了跟著重新判斷）
    val checked = remember { mutableStateMapOf<String, Boolean>() }
    val cats = remember { mutableStateMapOf<String, Long?>() }
    val accs = remember { mutableStateMapOf<String, Long?>() }
    fun catOf(i: ShareItem): Long? = if (i.key in cats) cats[i.key] else d.matchShareCat(i.top, i.sub)
    fun accOf(i: ShareItem): Long? = if (i.key in accs) accs[i.key] else d.shareDefaultAccount(i)
    fun onOf(i: ShareItem): Boolean = !d.shareImported(i) && (checked[i.key] ?: !d.shareLooksRecorded(i, who))
    var catFor by remember { mutableStateOf<String?>(null) }
    var accFor by remember { mutableStateOf<String?>(null) }
    // 點「好像記過了」：看那一筆（使用者 12/24，草圖 ci-out/looks_view.png）
    var seeFor by remember { mutableStateOf<String?>(null) }
    val chosen = items.filter { onOf(it) }
    val tries = rememberNeedTries()
    val need = firstNeed(
        if (who.isBlank()) Need("who", "請輸入這是誰") else null,
        chosen.firstOrNull { it.dir == 1 && accOf(it) == null }?.let { Need("acc:" + it.key, "請選從哪個帳戶付的") },
        if (chosen.isEmpty()) Need("none", "沒有勾要匯入的帳") else null,
    )
    val nv = NeedView(need, tries.count)
    val name = who.trim().ifEmpty { "對方" }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canSwap) item(key = "me") {
                Column {
                    Text("訊息裡是「${pack.from}」和「${pack.to}」，我是哪一個？", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CuteChip(pack.to, !meFrom, { if (meFrom) { meFrom = false; who = localOf(pack.from) } })
                        CuteChip(pack.from, meFrom, { if (!meFrom) { meFrom = true; who = localOf(pack.to) } })
                    }
                    Text("選錯了換一個，下面的欠我／我欠會對調", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(top = 2.dp))
                }
            }
            item(key = "who") {
                Column {
                    Text("${otherName.ifBlank { "對方" }}要記成誰？", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    val typed = who.trim()
                    OutlinedTextField(
                        who, { who = it.take(20) }, singleLine = true,
                        isError = nv.on("who"),
                        supportingText = nv.supporting("who") ?: when {
                            typed in people && typed != otherName.trim() && alias.aliasLocal(otherName) == typed ->
                                ({ Text("已經有這個人（上次 ${otherName.trim()} 記成 $typed）") })
                            typed in people -> ({ Text("已經有這個人，會跟以前的帳放在一起") })
                            typed.isNotEmpty() -> ({ Text("新的人：會新增「$typed」") })
                            else -> null
                        },
                        modifier = Modifier.fillMaxWidth().needInView(nv, "who").semantics { contentDescription = "這是誰" },
                    )
                    // 現有的人：有重複的字就列出來（使用者 12/24），點了填進去
                    val sugg = sharePeopleMatch(people, who).filter { it.trim() != typed }.take(12)
                    if (sugg.isNotEmpty()) {
                        Text(if (typed.isEmpty()) "現有的人" else "現有的人（名字有一樣的字）", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(top = 2.dp))
                        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            sugg.forEach { p -> CuteChip(p, false, { who = p }) }
                        }
                    }
                }
            }
            for (dir in 0..1) {
                val list = items.filter { it.dir == dir }
                if (list.isEmpty()) continue
                item(key = "head$dir") {
                    Text(
                        if (dir == 0) "我欠$name（記成欠款支出，不從帳戶扣）" else "${name}欠我（記成報銷：當時是你付的）",
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(list, key = { it.key }) { i ->
                    val done = d.shareImported(i)
                    val seen = if (done) null else d.shareRecordedLike(i, who)
                    val looks = seen != null
                    val on = onOf(i)
                    CuteCard(Modifier.fillMaxWidth().needFrame(nv, "acc:" + i.key, RoundedCornerShape(24.dp)), padding = PaddingValues(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.Top) {
                            Checkbox(on, { v -> if (!done) checked[i.key] = v }, enabled = !done)
                            val cc = catOf(i)?.let { d.catMap[it] }
                            Row(Modifier.padding(top = 8.dp, end = 10.dp)) { CatBubble(cc?.emoji ?: "img:cat_box", cc?.color ?: 8, 38.dp) }
                            Column(Modifier.weight(1f).padding(top = 12.dp)) {
                                val dd = LocalDate.ofEpochDay(i.day)
                                Row {
                                    Text("${dd.monthValue}/${dd.dayOfMonth} ${i.label()}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                                    Text(i.amountText(), style = MaterialTheme.typography.titleSmall, color = if (dir == 0) cute.expense else cute.income)
                                }
                                if (i.shop.isNotEmpty() && i.shop != i.label()) Text("店家：${i.shop}", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                                when {
                                    done -> Text("已匯入過", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                                    else -> {
                                        val c = catOf(i)?.let { d.catMap[it] }
                                        Text(
                                            "分類：" + (c?.let { cc -> d.topOf(cc).let { p -> if (p.id != cc.id) "${p.name}・${cc.name}" else cc.name } } ?: "未分類") + " ›",
                                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.padding(top = 4.dp).clickable { catFor = i.key },
                                        )
                                        if (dir == 1) {
                                            Text(
                                                "從哪個帳戶付的：" + (accOf(i)?.let { d.accMap[it]?.name } ?: "請選") + " ›",
                                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(top = 4.dp).clickable { accFor = i.key },
                                            )
                                        }
                                        // 好像記過了：寫是哪一筆（日期、金額，別本帳本寫是哪一本），使用者 12/24
                                        if (seen != null) {
                                            val sd = LocalDate.ofEpochDay(seen.t.day)
                                            val other = d.books.firstOrNull { it.id == seen.t.bookId }?.takeIf { it.id != d.currentBook.id }
                                            Text(
                                                "好像記過了：${sd.monthValue}/${sd.dayOfMonth} 記了 ${formatMoney(seen.amount)}" + (other?.let { "（在「${it.name}」帳本）" } ?: "") + "　查看 ›",
                                                style = MaterialTheme.typography.labelMedium, color = cute.expense,
                                                modifier = Modifier.padding(top = 2.dp).clip(RoundedCornerShape(6.dp)).clickable { seeFor = i.key },
                                            )
                                        }
                                    }
                                }
                                nv.Message("acc:" + i.key)
                            }
                        }
                    }
                }
            }
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            nv.Message("none")
            Button(
                colors = fillButtonColors(), modifier = Modifier.fillMaxWidth().height(48.dp),
                onClick = {
                    if (need != null) { tries.count++; return@Button }
                    val name2 = who.trim()
                    onImport(name2, otherName, chosen.map { i -> shareDraft(i, name2, catOf(i), accOf(i)?.let { d.accMap[it] }) to i.key })
                },
            ) { Text(if (chosen.isEmpty()) "匯入" else "匯入 ${chosen.size} 筆", style = MaterialTheme.typography.titleSmall) }
        }
    }
    catFor?.let { key ->
        SubCatPickDialog(d, catOf(items.first { it.key == key }), { cats[key] = it; catFor = null }, { catFor = null })
    }
    accFor?.let { key ->
        val i = items.first { it.key == key }
        AccountPickDialog(vm, d.shareAccounts(i), accOf(i), { a -> accs[key] = a.id; accFor = null }, { accFor = null }, title = "從哪個帳戶付的")
    }
    seeFor?.let { key ->
        val i = items.firstOrNull { it.key == key }
        val seen = i?.let { d.shareRecordedLike(it, who) }
        if (i != null && seen != null) SeenDialog(
            d, i, seen, who.trim(),
            onImport = { checked[key] = true; seeFor = null },
            onSkip = { checked[key] = false; seeFor = null },
            onDismiss = { seeFor = null },
        )
    }
}

/** 好像記過的那一筆：跟明細一樣的一列，加上日期、欠誰／誰欠我、帳戶、備註，下面對照對方寫的 */
@Composable
private fun SeenDialog(d: AppData, i: ShareItem, seen: tw.moneybook.app.ShareSeen, who: String, onImport: () -> Unit, onSkip: () -> Unit, onDismiss: () -> Unit) {
    val cute = LocalCute.current
    val t = seen.t
    val other = d.books.firstOrNull { it.id == t.bookId }?.takeIf { it.id != d.currentBook.id }
    val day = LocalDate.ofEpochDay(t.day)
    val week = "日一二三四五六"[day.dayOfWeek.value % 7]
    val person = if (i.dir == 0) {
        t.debtItems.firstOrNull { it.who.trim() == who }?.let { r ->
            "欠誰" to "$who ${formatMoney(r.amount)}（" + when {
                r.done -> "已還清"
                r.paidUnits > 0L -> "還欠 ${formatMoney(r.remainingTwd)}"
                else -> "還沒還"
            } + "）"
        }
    } else {
        t.items.firstOrNull { it.who.trim() == who }?.let { r ->
            "誰欠我" to "$who ${formatMoney(r.amount)}（" + when {
                r.closed -> "已結清"
                r.received > 0L -> "還欠 ${formatMoney(r.remaining)}"
                else -> "還沒收"
            } + "）"
        }
    }
    val acc = when {
        t.accountId != null -> d.accMap[t.accountId]?.name ?: "?"
        t.isDebt -> "不從帳戶扣（欠款）"
        else -> "沒有"
    }
    val od = LocalDate.ofEpochDay(i.day)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("你記過的這一筆")
                if (other != null) Text("在「${other.name}」帳本", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TxnRow(d, t) {}
                @Composable
                fun line(k: String, v: String) {
                    Row(Modifier.padding(top = 2.dp)) {
                        Text(k, style = MaterialTheme.typography.bodyMedium, color = cute.sub, modifier = Modifier.width(64.dp))
                        Text(v, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    }
                }
                line("日期", "${day.monthValue}/${day.dayOfMonth}（$week）")
                person?.let { line(it.first, it.second) }
                line("帳戶", acc)
                if (t.note.isNotBlank()) line("備註", t.note.trim())
                Text(
                    "對方寫的：${od.monthValue}/${od.dayOfMonth} ${i.label()} ${i.amountText()}",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.padding(top = 6.dp),
                )
                SoftButton("不是同一筆，要匯入", onImport, Modifier.fillMaxWidth().padding(top = 6.dp))
                Button(onClick = onSkip, colors = fillButtonColors(), modifier = Modifier.fillMaxWidth()) { Text("是同一筆，不匯入") }
            }
        },
        confirmButton = {},
    )
}
