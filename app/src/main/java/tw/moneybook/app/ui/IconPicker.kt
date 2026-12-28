package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.BadgePreset
import tw.moneybook.app.BadgePresets
import tw.moneybook.app.EmojiInput
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.isEmojiIcon
import tw.moneybook.app.readEmojiInput

/** 帳戶的文字徽章：on＝用文字當圖示；from、to 是雙色漸層（0＝沒有，用 color 的單色） */
data class BadgeDraft(val on: Boolean, val text: String, val color: Int, val from: Long, val to: Long)

/** 可以點了換的圖示：右下角有小鉛筆（使用者 12/28，草圖 ci-out/acc_edit2.png） */
@Composable
fun EditableIcon(onClick: () -> Unit, modifier: Modifier = Modifier, icon: @Composable () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).semantics { contentDescription = "換圖示" },
    ) {
        Box(Modifier.padding(end = 5.dp, bottom = 5.dp)) { icon() }
        Box(
            Modifier.align(Alignment.BottomEnd).size(20.dp).clip(CircleShape).background(LocalCute.current.card)
                .border(1.dp, MaterialTheme.colorScheme.primary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph("vec:pencil", 10.sp) }
        }
    }
}

/**
 * 選圖示的視窗（使用者 12/28，草圖 ci-out/acc_edit3.png、acc_edit4.png）：帳戶、分類、帳本、常用記帳、訂閱、存錢目標共用。
 * 圖示的東西全部在這裡，編輯畫面只留資料。選了先在上面看樣子，按「完成」才交給 onDone，按「取消」什麼都不改。
 * - 圖示：內建圖片，下面可以自己輸入一個表情符號
 * - 文字：只有帳戶有（badge 不是 null 時），銀行、行動支付的預設或自己打字
 * - 圖片：從相簿選（調整位置 →（cutout 才有）去背 → 加貼紙）
 *
 * fallback 是沒有圖示時用的；resettable＝可以空白、用分類的圖示（常用記帳、訂閱）。
 * 不管有沒有打開都要放在畫面上（選相片要先登記）。
 */
@Composable
fun IconPicker(
    vm: MoneyViewModel,
    title: String,
    /** 樣子右邊寫的名稱 */
    name: String,
    icon: String,
    fallback: String,
    open: Boolean,
    onClose: () -> Unit,
    corner: Float = 0.3f,
    cutout: Boolean = false,
    resettable: Boolean = false,
    badge: BadgeDraft? = null,
    preview: @Composable (icon: String, badge: BadgeDraft?) -> Unit,
    onDone: (icon: String, badge: BadgeDraft?) -> Unit,
) {
    val flow = rememberOwnPicFlow(corner, cutout)
    if (!open) return
    val cute = LocalCute.current
    val base = if (resettable) "" else fallback
    var cur by remember { mutableStateOf(icon) }
    var typed by remember { mutableStateOf(if (isEmojiIcon(icon)) icon else "") }
    // 清空輸入的表情符號時，回到最後選的圖片
    var picked by remember { mutableStateOf(if (isEmojiIcon(icon)) base else icon) }
    var bd by remember { mutableStateOf(badge) }
    // 切到「文字」會先帶名稱的前兩個字看樣子；什麼都沒改就切走，還原成這個
    var before by remember { mutableStateOf<BadgeDraft?>(null) }
    val tabs = if (badge != null) listOf("圖示", "文字", "圖片") else listOf("圖示", "圖片")
    var tab by remember { mutableStateOf(if (badge?.on == true) "文字" else if (UserPics.isPic(icon)) "圖片" else "圖示") }
    val bad = tab == "圖示" && readEmojiInput(typed) is EmojiInput.Bad

    fun select(e: String) {
        cur = e
        picked = e
        typed = ""
        bd = bd?.copy(on = false)
        before = null
    }
    fun typeEmoji(raw: String) {
        when (val r = readEmojiInput(raw, typed)) {
            is EmojiInput.One -> {
                typed = r.emoji
                cur = r.emoji
                bd = bd?.copy(on = false)
            }
            EmojiInput.Empty -> { typed = ""; cur = picked }
            is EmojiInput.Bad -> typed = r.text
        }
    }
    fun go(t: String) {
        if (t == tab) return
        if (bad) typed = if (isEmojiIcon(cur)) cur else ""
        before?.let { bd = it }
        before = null
        val b = bd
        if (t == "文字" && b != null && !b.on) {
            before = b
            bd = b.copy(on = true, text = b.text.ifBlank { name.trim().take(2) })
        }
        tab = t
    }
    fun editBadge(b: BadgeDraft) {
        before = null
        bd = b.copy(on = true)
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(cute.soft.copy(alpha = 0.5f)).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    preview(cur, bd)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(name.ifBlank { "還沒取名" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("選了先在這裡看樣子", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                }
                PillSegment(tabs, tabs.indexOf(tab), { go(tabs[it]) }, Modifier.fillMaxWidth(), equal = true)
                when (tab) {
                    "圖示" -> {
                        val shown = cur.ifEmpty { fallback }
                        BuiltinGrid(if (bd?.on == true) "" else shown) { select(it) }
                        OutlinedTextField(
                            typed, { typeEmoji(it) },
                            label = { Text("自己輸入表情符號") }, singleLine = true,
                            isError = bad,
                            supportingText = if (bad) ({ Text("請輸入一個表情符號，或清空改選圖片") }) else null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    "文字" -> bd?.let { b -> BadgeEditor(b) { editBadge(it) } }
                    else -> OwnPicTab(vm, flow, if (bd?.on == true) "" else cur, cutout) { select(it) }
                }
                if (resettable && cur.isNotEmpty() && tab != "文字") {
                    OutlinedButton(onClick = { select("") }, modifier = Modifier.fillMaxWidth()) { Text("用分類的圖示") }
                }
            }
        },
        confirmButton = {
            // 打的不是表情符號：紅框已經亮著，先不關掉
            TextButton(onClick = {
                if (!bad) {
                    onDone(cur, bd?.let { if (it.text.isBlank()) it.copy(on = false) else it })
                    onClose()
                }
            }) { Text("完成") }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("取消") } },
    )
    OwnPicFlowDialogs(flow, vm, cur) { select(it) }
}

/** 內建圖片；打開時捲到現在選的那一列 */
@Composable
private fun BuiltinGrid(current: String, onPick: (String) -> Unit) {
    val list = remember { AppImages.all.keys.toList() }
    val at = remember { (list.indexOf(current).coerceAtLeast(0) / 6) * 6 }
    LazyVerticalGrid(
        columns = GridCells.Fixed(6),
        state = rememberLazyGridState(at),
        modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items(list) { e ->
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (e == current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                    .clickable { onPick(e) }
                    .semantics { contentDescription = "內建圖片 ${list.indexOf(e) + 1}" + if (e == current) "（選了）" else "" },
                contentAlignment = Alignment.Center,
            ) { IconGlyph(e, 22.sp) }
        }
    }
}

/** 帳戶的文字徽章：點銀行、行動支付帶入簡稱和雙色漸層，或自己打字選顏色 */
@Composable
private fun BadgeEditor(b: BadgeDraft, onChange: (BadgeDraft) -> Unit) {
    val cute = LocalCute.current
    fun usePreset(p: BadgePreset) = onChange(b.copy(text = p.badge, from = p.from, to = p.to))
    /** 用這個顏色自動配雙色漸層 */
    fun withGradient(d: BadgeDraft): BadgeDraft {
        val (f, t) = BadgePresets.autoGradient(badgeColor(d.color).toArgb().toLong() and 0xFFFFFFFFL)
        return d.copy(from = f, to = t)
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("常見銀行", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        PresetRow(BadgePresets.banks) { usePreset(it) }
        Text("常見行動支付", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        PresetRow(BadgePresets.pays) { usePreset(it) }
        OutlinedTextField(
            b.text, { onChange(b.copy(text = it.take(4))) },
            label = { Text("文字（最多 4 個字）") }, singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("雙色漸層", modifier = Modifier.weight(1f))
            Switch(checked = b.from != 0L, onCheckedChange = { on -> onChange(if (on) withGradient(b) else b.copy(from = 0L, to = 0L)) })
        }
        Text("顏色", style = MaterialTheme.typography.labelMedium, color = cute.sub)
        ColorDots(BadgeColors, if (b.from == 0L) b.color else -1) { i ->
            val d = b.copy(color = i)
            onChange(if (b.from != 0L) withGradient(d) else d)
        }
    }
}

/** 自己的圖片：從相簿選、去背、加貼紙、調整位置，或選之前存過的 */
@Composable
private fun OwnPicTab(vm: MoneyViewModel, flow: OwnPicFlow, current: String, cutout: Boolean, onPick: (String) -> Unit) {
    val cute = LocalCute.current
    val isPic = UserPics.isPic(current)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SoftButton("從相簿選一張", { flow.pick() }, Modifier.fillMaxWidth())
        if (isPic) {
            // 調整位置要剛選的那張原圖，所以只有這次選的才有
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (cutout) SoftButton("去背", { flow.recut() }, Modifier.weight(1f), compact = true)
                SoftButton("加貼紙", { flow.redecorate() }, Modifier.weight(1f), compact = true)
                if (flow.canRecrop(current)) SoftButton("調整位置", { flow.recrop(current) }, Modifier.weight(1f), compact = true)
            }
        }
        val saved = remember { vm.ownPicChoices() }
        if (saved.isNotEmpty()) {
            Text("之前存過的", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            LazyVerticalGrid(
                columns = GridCells.Fixed(5),
                modifier = Modifier.fillMaxWidth().heightIn(max = 160.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(saved) { p ->
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (p == current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                            .clickable { onPick(p) }
                            .semantics { contentDescription = "存過的圖片" },
                        contentAlignment = Alignment.Center,
                    ) { IconImage(p, 36.dp) }
                }
            }
        }
        Text(
            if (isPic) "只存在記帳本裡，會跟著備份"
            else "只存在記帳本裡，會跟著備份。小技巧：Samsung 相簿長按圖片裡的東西 →「另存為圖片」，存成去好背的圖片再選，最省事。",
            style = MaterialTheme.typography.bodySmall, color = cute.sub,
        )
    }
}
