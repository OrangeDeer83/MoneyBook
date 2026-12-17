package tw.moneybook.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.horizontalDrag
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.Contrast
import tw.moneybook.app.CustomPal
import tw.moneybook.app.MoneyViewModel

// 自訂配色（使用者 12/17，草圖 ci-out/custom_color.png、auto_pal.png）：
// 先只挑主色，其他照規則自動配；「進階」展開後點綴、背景、收入、支出可以自己挑（沒挑的照自動算）。
// 只有一套；挑顏色有色票、色相＋深淺兩條、色碼；太淡會提醒，用的時候自動加深一點

private val CustomPalSaver = listSaver<CustomPal, Any>(
    save = { listOf(it.name, it.primary, it.accentMode, it.accent, it.bg, it.inc, it.exp) },
    restore = { CustomPal(it[0] as String, it[1] as Long, it[2] as Int, it[3] as Long, it[4] as Long, it[5] as Long, it[6] as Long) },
)

/** 色碼：#RRGGBB */
fun hexOf(c: Long): String = "#%06X".format(c and 0xFFFFFF)

/** #RRGGBB 或 RRGGBB → 顏色；格式不對是 null */
fun parseHex(s: String): Long? {
    val t = s.trim().removePrefix("#")
    if (t.length != 6 || !t.all { it.isDigit() || it.lowercaseChar() in 'a'..'f' }) return null
    return 0xFF000000L or t.toLong(16)
}

/** 編輯頁要挑的是哪一個顏色 */
private enum class Slot(val title: String, val desc: String) {
    PRIMARY("主色", "按鈕、進度條、選到的"),
    ACCENT("點綴色", "吉祥物對話框、小標籤"),
    BG("背景", "整個畫面的底色"),
    INC("收入", "收入金額、圖表"),
    EXP("支出", "支出金額、圖表"),
}

private fun CustomPal.get(s: Slot): Long = when (s) {
    Slot.PRIMARY -> primary; Slot.ACCENT -> accent; Slot.BG -> bg; Slot.INC -> inc; Slot.EXP -> exp
}

private fun CustomPal.with(s: Slot, v: Long): CustomPal = when (s) {
    Slot.PRIMARY -> copy(primary = v); Slot.ACCENT -> copy(accent = v); Slot.BG -> copy(bg = v); Slot.INC -> copy(inc = v); Slot.EXP -> copy(exp = v)
}

/** 這個顏色實際用的（沒自己挑就是自動算的） */
private fun Pal.get(s: Slot): Long = when (s) {
    Slot.PRIMARY -> primary; Slot.ACCENT -> accent2; Slot.BG -> bg; Slot.INC -> inc; Slot.EXP -> exp
}

@Composable
fun PaletteEditScreen(vm: MoneyViewModel, onClose: () -> Unit) {
    val prefs = vm.data.prefs
    val orig = remember { prefs.customPal ?: CustomPal(primary = palOf(prefs).primary) }
    var c by rememberSaveable(stateSaver = CustomPalSaver) { mutableStateOf(orig) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) }
    var advanced by rememberSaveable { mutableStateOf(orig.accent != 0L || orig.bg != 0L || orig.inc != 0L || orig.exp != 0L) }
    var darkPreview by rememberSaveable { mutableStateOf(0) }
    val pal = remember(c) { autoPal(c) }
    val dirty = c != orig || prefs.customPal == null
    val slot = picking?.let { k -> Slot.entries.firstOrNull { it.name == k } }
    if (slot != null) {
        ColorPickScreen(
            "挑${slot.title}", slot, pal.get(slot), pal,
            onDone = { v -> c = c.with(slot, if (slot == Slot.BG) customBg(v) else v); picking = null },
            onBack = { picking = null },
        )
    } else PaletteEditor(c, { c = it }, pal, advanced, { advanced = it }, darkPreview, { darkPreview = it }, dirty, { picking = it.name }, {
        vm.setCustomPal(c.copy(name = c.name.trim().ifBlank { "我的配色" })); onClose()
    }, onClose)
}

@Composable
private fun PaletteEditor(
    c: CustomPal, setC: (CustomPal) -> Unit, pal: Pal, advanced: Boolean, setAdvanced: (Boolean) -> Unit,
    darkPreview: Int, setDarkPreview: (Int) -> Unit, dirty: Boolean, pick: (Slot) -> Unit, onSave: () -> Unit, onClose: () -> Unit,
) {
    var dialog by rememberSaveable { mutableStateOf("") }
    val cute = LocalCute.current
    androidx.activity.compose.BackHandler(enabled = dirty) { dialog = "unsaved" }
    SubPage("自訂配色", { if (dirty) dialog = "unsaved" else onClose() }) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PalPreview(pal, darkPreview == 1)
                    PillSegment(listOf("淺色", "深色"), darkPreview, setDarkPreview)
                }
            }
            item { SectionTitle("名字") }
            item {
                OutlinedTextField(
                    c.name, { setC(c.copy(name = it.take(12))) }, Modifier.fillMaxWidth(), singleLine = true,
                    placeholder = { Text("我的配色") },
                )
            }
            item { SectionTitle("主色（只要挑這一個，其他自動配）") }
            item { ColorRow(Slot.PRIMARY, pal.primary, null) { pick(Slot.PRIMARY) } }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionTitle("點綴色要怎麼配")
                    PillSegment(listOf("和諧（鄰近色）", "活潑（對比色）"), c.accentMode, { setC(c.copy(accentMode = it)) })
                    if (c.accent != 0L) Text("進階裡自己挑了點綴色，改回自動才會照這裡配", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                }
            }
            item { SectionTitle("配好的顏色") }
            item {
                CuteCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        listOf(pal.accent2 to "點綴", pal.bg to "背景", pal.soft to "淡色", pal.inc to "收入", pal.exp to "支出").forEach { (col, n) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Dot(col, 26)
                                Text(n, style = MaterialTheme.typography.labelSmall, color = cute.sub)
                            }
                        }
                    }
                }
            }
            item {
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { setAdvanced(!advanced) }.padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("進階：自己挑點綴、背景、收入、支出", Modifier.weight(1f), color = MaterialTheme.colorScheme.primary)
                    Text(if (advanced) "收起 ▴" else "展開 ▾", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
            }
            if (advanced) {
                listOf(Slot.ACCENT, Slot.BG, Slot.INC, Slot.EXP).forEach { s ->
                    item(key = s.name) {
                        ColorRow(s, pal.get(s), c.get(s) != 0L, onAuto = { setC(c.with(s, 0L)) }) { pick(s) }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SoftButton("收入、支出顏色對調", { setC(c.copy(inc = pal.exp, exp = pal.inc)) }, Modifier.fillMaxWidth())
                        Text("習慣紅色是收入、綠色是支出（像股票紅漲綠跌）可以對調", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                    }
                }
            }
            item {
                Text(
                    "卡片、淡色底、字和深色模式會自動算；字太淡時會自動調深，看得清楚",
                    style = MaterialTheme.typography.labelMedium, color = cute.sub,
                )
            }
            item {
                Button(
                    colors = fillButtonColors(),
                    onClick = onSave,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) { Text("完成") }
            }
        }
    }
    if (dialog == "unsaved") AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text("還沒儲存") },
        text = { Text("配色還沒按完成，要離開嗎？") },
        confirmButton = { TextButton(onClick = { dialog = ""; onClose() }) { Text("不儲存") } },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("繼續編輯") } },
    )
}

@Composable
private fun Dot(c: Long, size: Int) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(Color(c)).border(1.dp, LocalCute.current.soft, CircleShape))
}

/** 一個顏色一列：圓點、名字、用在哪；進階的那幾個多一個「自動／改回自動」 */
@Composable
private fun ColorRow(s: Slot, color: Long, custom: Boolean?, onAuto: () -> Unit = {}, onClick: () -> Unit) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp), onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Dot(color, 30)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.title, style = MaterialTheme.typography.bodyLarge)
                Text(s.desc + "・" + hexOf(color), style = MaterialTheme.typography.labelMedium, color = cute.sub)
            }
            when (custom) {
                true -> TextButton(onClick = onAuto) { Text("改回自動") }
                false -> Text("自動", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                null -> {}
            }
            Text(" ›", color = cute.sub, fontSize = 18.sp)
        }
    }
}

/** 預覽：照這套配色畫一小塊首頁（不管 App 現在用哪套配色） */
@Composable
private fun PalPreview(p: Pal, dark: Boolean) {
    val t = p.lightText()
    val bg = Color(if (dark) p.dBg else p.bg)
    val card = Color(if (dark) p.dCard else p.card)
    val soft = Color(if (dark) p.dSoft else p.soft)
    val ink = Color(if (dark) p.dInk else p.ink)
    val sub = Color(if (dark) p.dSub else t.sub)
    val fill = Color(if (dark) p.dPrimary else p.primary)
    val btn = Color(if (dark) p.dPrimary else t.btn)
    val onBtn = if (dark) bg else Color.White
    val inc = Color(if (dark) p.dInc else t.inc)
    val exp = Color(if (dark) p.dExp else t.exp)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(bg).border(1.dp, soft, RoundedCornerShape(20.dp))
            .padding(12.dp).semantics { contentDescription = "配色預覽" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(card).padding(12.dp)) {
            Text("本月支出", style = MaterialTheme.typography.labelMedium, color = sub)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$12,345", style = MaterialTheme.typography.titleLarge, color = ink, modifier = Modifier.weight(1f))
                Box(Modifier.width(110.dp).height(10.dp).clip(CircleShape).background(soft)) {
                    Box(Modifier.width(60.dp).height(10.dp).clip(CircleShape).background(fill))
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(card).padding(10.dp)) {
                Text("午餐", style = MaterialTheme.typography.bodyMedium, color = ink)
                Row {
                    Text("-$120", color = exp, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.width(12.dp))
                    Text("+$500", color = inc, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(Color(p.accent2)))
            Box(Modifier.size(48.dp).clip(CircleShape).background(btn), contentAlignment = Alignment.Center) {
                Text("＋", color = onBtn, fontSize = 22.sp)
            }
        }
    }
}

/** 色票：一般的 3 排（中、淺、深）× 6 色；背景用淺色的 */
private fun swatches(bg: Boolean): List<Long> {
    val hues = listOf(0.0, 35.0, 130.0, 185.0, 225.0, 285.0)
    val rows = if (bg) listOf(0.97 to 0.6, 0.92 to 0.55) else listOf(0.55 to 0.55, 0.72 to 0.6, 0.38 to 0.55)
    val list = rows.flatMap { (l, s) -> hues.map { h -> Contrast.fromHsl(h / 360, l, s) } }
    return if (bg) list + listOf(0xFFFFFFFF, 0xFFF7F7F7, 0xFFF7EFE6, 0xFFF3F4FC, 0xFFEFF8F2, 0xFFFFF4EA) else list
}

/** 挑一個顏色：色票、色相、深淺、色碼，最下面提醒看不看得清楚 */
@Composable
private fun ColorPickScreen(title: String, slot: Slot, init: Long, pal: Pal, onDone: (Long) -> Unit, onBack: () -> Unit) {
    val cute = LocalCute.current
    var col by rememberSaveable { mutableStateOf(init) }
    var hex by rememberSaveable { mutableStateOf(hexOf(init)) }
    // 色相、彩度記住：灰色、很淺很深時色相會跑掉，拉深淺不要改到色相
    var hue by rememberSaveable { mutableStateOf(Contrast.toHsl(init).first) }
    var sat by rememberSaveable { mutableStateOf(Contrast.toHsl(init).third) }
    val isBg = slot == Slot.BG
    val lMax = if (isBg) 0.99 else 0.88
    val lMin = if (isBg) 0.85 else 0.22
    fun set(v: Long, fromHex: Boolean = false) {
        val (h, _, s) = Contrast.toHsl(v)
        col = v
        if (s > 0.02) { hue = h; sat = s } else sat = s
        if (!fromHex) hex = hexOf(v)
    }
    val l = Contrast.toHsl(col).second
    SubPage(title, onBack) {
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { SectionTitle("常用顏色") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    swatches(isBg).chunked(6).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { s ->
                                val on = s == col
                                Box(
                                    Modifier.size(42.dp).clip(CircleShape)
                                        .then(if (on) Modifier.border(3.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                                        .padding(4.dp).clip(CircleShape).background(Color(s)).border(1.dp, cute.soft, CircleShape)
                                        .clickable { set(s) }
                                        .semantics { contentDescription = "顏色 ${hexOf(s)}" },
                                )
                            }
                        }
                    }
                }
            }
            item { SectionTitle("色相") }
            item {
                GradientBar(
                    "色相", (0..12).map { Color(Contrast.fromHsl(it / 12.0, 0.6, 0.75)) }, hue.toFloat(),
                ) { v -> hue = v.toDouble(); val s = if (sat > 0.02) sat else 0.55.also { sat = it }; set(Contrast.fromHsl(v.toDouble(), l.coerceIn(lMin, lMax), s)) }
            }
            item { SectionTitle("深淺") }
            item {
                GradientBar(
                    "深淺", listOf(Color(Contrast.fromHsl(hue, lMax, sat)), Color(Contrast.fromHsl(hue, (lMax + lMin) / 2, sat)), Color(Contrast.fromHsl(hue, lMin, sat))),
                    ((lMax - l) / (lMax - lMin)).toFloat().coerceIn(0f, 1f),
                ) { v -> set(Contrast.fromHsl(hue, lMax - v * (lMax - lMin), sat)) }
            }
            item { SectionTitle("色碼（會的人可以直接打）") }
            item {
                OutlinedTextField(
                    hex, { s -> hex = s.take(7); parseHex(s)?.let { set(if (isBg) customBg(it) else it, fromHex = true) } },
                    Modifier.fillMaxWidth(), singleLine = true,
                    isError = parseHex(hex) == null,
                    supportingText = if (parseHex(hex) == null) ({ Text("像 #468CC8 這樣，# 後面 6 個字") }) else null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
            }
            item {
                val (ok, msg) = pickHint(slot, col, pal)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dot(col, 30)
                    Spacer(Modifier.width(10.dp))
                    Text(msg, style = MaterialTheme.typography.bodyMedium, color = if (ok) cute.income else cute.expense)
                }
            }
            item {
                Button(colors = fillButtonColors(), onClick = { onDone(col) }, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text("好了") }
            }
        }
    }
}

/**
 * 挑色畫面最下面的提醒（使用者 12/17 選「提醒＋自動加深一點」）：
 * 主色看按鈕上的白字（3），收入、支出看當金額的字（4.5）；不夠時用的時候會自動加深，這裡先講
 */
fun pickHintText(slot: String, c: Long, bg: Long): Pair<Boolean, String> = when (slot) {
    "PRIMARY" -> if (Contrast.ratio(0xFFFFFFFF, c) >= BTN_TEXT) true to "按鈕上的白字看得清楚"
        else false to "這個顏色比較淡，按鈕上的白字不太清楚，會自動加深一點"
    "INC", "EXP" -> if (Contrast.ratio(c, bg) >= Contrast.TEXT) true to "當金額的字看得清楚"
        else false to "當金額的字比較淡，會自動加深一點"
    "BG" -> true to "背景只能挑淺色；想要深色的畫面請用深色模式"
    else -> true to "點綴色用在色塊上，不放字"
}

private fun pickHint(slot: Slot, c: Long, pal: Pal): Pair<Boolean, String> = pickHintText(slot.name, c, pal.bg)

/** 一條漸層，按或拖拉選位置（0～1）；TalkBack 可以用調整值的手勢 */
@Composable
private fun GradientBar(label: String, colors: List<Color>, value: Float, onChange: (Float) -> Unit) {
    val cb by rememberUpdatedState(onChange)
    val ink = MaterialTheme.colorScheme.onBackground
    Canvas(
        Modifier.fillMaxWidth().height(36.dp)
            .semantics {
                contentDescription = label
                stateDescription = "${(value * 100).toInt()}%"
                setProgress { v -> cb(v.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    fun at(x: Float) = cb(((x - 18.dp.toPx()) / (size.width - 36.dp.toPx())).coerceIn(0f, 1f))
                    at(down.position.x)
                    horizontalDrag(down.id) { ch -> at(ch.position.x); ch.consume() }
                }
            },
    ) {
        val r = 18.dp.toPx()
        val top = size.height / 2 - 8.dp.toPx()
        drawRoundRect(Brush.horizontalGradient(colors, startX = r, endX = size.width - r), Offset(r, top), androidx.compose.ui.geometry.Size(size.width - 2 * r, 16.dp.toPx()), CornerRadius(8.dp.toPx()))
        val cx = r + value.coerceIn(0f, 1f) * (size.width - 2 * r)
        drawCircle(Color.White, 12.dp.toPx(), Offset(cx, size.height / 2))
        drawCircle(ink, 12.dp.toPx(), Offset(cx, size.height / 2), style = Stroke(2.dp.toPx()))
    }
}
