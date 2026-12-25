package tw.moneybook.app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import tw.moneybook.app.Defaults
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.Txn
import androidx.compose.foundation.gestures.scrollBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import java.time.LocalDate
import java.time.YearMonth

val WEEKDAYS = arrayOf("一", "二", "三", "四", "五", "六", "日")

/** 圓角卡片 */
@Composable
fun CuteCard(
    modifier: Modifier = Modifier,
    color: Color = LocalCute.current.card,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val base = modifier.clip(RoundedCornerShape(24.dp)).background(color)
    val clickable = if (onClick != null) base.clickable(onClick = onClick) else base
    Column(clickable.padding(padding), content = content)
}

/**
 * 打開「上網抓價與匯率」的同意視窗。標題和按鈕看是從哪裡打開的，說明都一樣（NET_CONSENT_TEXT），
 * 這樣每個入口寫的連網時機才不會跟實際不一致。[lead] 是這個入口按下去馬上會做什麼（例如只抓這個帳戶），寫在最前面。
 * 字放大時說明可以捲動。
 */
@Composable
fun NetConsentDialog(title: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit, lead: String? = null) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState())) {
                if (lead != null) {
                    Text(lead, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                }
                Text(tw.moneybook.app.NET_CONSENT_TEXT, style = MaterialTheme.typography.bodyMedium)
            }
        },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("不要") } },
    )
}

/** 分類圖示：粉彩底色的圓角方塊 + 表情符號 */
@Composable
fun CatBubble(emoji: String, color: Int, size: Dp = 40.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.36f))
            .background(catColor(color).copy(alpha = if (LocalCute.current.dark) 0.30f else 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        if (AppImages.isImg(emoji)) IconImage(emoji, size * 0.7f)
        else Text(emoji, fontSize = (size.value * 0.46f).sp)
    }
}

/** 膠囊狀的切換按鈕 */
@Composable
fun PillSegment(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    equal: Boolean = false,
) {
    val cute = LocalCute.current
    Row(
        modifier = modifier.clip(CircleShape).background(cute.soft).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { i, label ->
            val on = i == selected
            Box(
                modifier = (if (equal) Modifier.weight(1f) else Modifier)
                    .clip(CircleShape)
                    .background(if (on) cute.card else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.primary else cute.sub,
                )
            }
        }
    }
}

/** 小圓角標籤按鈕 */
/**
 * 一排建議（常用備註、常用名字）：左右滑，點一下填上；和打的字符合的部分用主色標出來。
 * 沒有建議就什麼都不顯示。
 */
@Composable
fun SuggestRow(label: String, items: List<String>, typed: String, onPick: (String) -> Unit, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    val q = typed.trim()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = cute.sub)
        Row(Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEach { s ->
                val at = if (q.isEmpty()) -1 else s.indexOf(q, ignoreCase = true)
                val text = androidx.compose.ui.text.buildAnnotatedString {
                    if (at < 0) append(s) else {
                        append(s.substring(0, at))
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = primary, fontWeight = FontWeight.SemiBold))
                        append(s.substring(at, at + q.length))
                        pop()
                        append(s.substring(at + q.length))
                    }
                }
                Box(
                    Modifier.clip(CircleShape).background(cute.card).border(1.5.dp, cute.soft, CircleShape)
                        .clickable { onPick(s) }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) { Text(text, style = MaterialTheme.typography.labelLarge, color = cute.ink, maxLines = 1) }
            }
        }
    }
}

/** 一排小按鈕（買進／賣出／日期、日期／時間…）：放不下時換到下一行，不會把最後一顆擠到字被切掉 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ChipRow(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) { content() }
}

/**
 * 實心按鈕（material Button）的顏色：底色用 LocalCute.btn（配色原本的主色，白字不到 3 的配色稍微加深）、白字。
 * 淺色模式的 colorScheme.primary 是給文字用的深色版，Button 不指定 colors 的話底色會整個變深。
 */
@Composable
fun fillButtonColors(): androidx.compose.material3.ButtonColors {
    val cute = LocalCute.current
    return androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = cute.btn, contentColor = cute.onBtn)
}

@Composable
fun CuteChip(
    text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: String? = null,
    /** 選到時的底色和字色（預設主色），例如預算外用 cute.out */
    color: Color? = null, onColor: Color? = null,
) {
    val cute = LocalCute.current
    val primary = color ?: cute.btn
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (selected) primary else cute.card)
            .border(1.5.dp, if (selected) primary else cute.soft, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        val textColor = if (selected) onColor ?: cute.onBtn else cute.ink
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                CompositionLocalProvider(LocalContentColor provides textColor) { IconGlyph(icon, 15.sp) }
                Spacer(Modifier.width(5.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                color = textColor,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun MonthSwitcher(
    month: YearMonth, onChange: (YearMonth) -> Unit, modifier: Modifier = Modifier,
    /** 信用卡：標題改寫「x 月帳單」，小字寫這一期的期間；點標題回到 home（目前這一期） */
    label: String? = null, sub: String? = null, home: YearMonth = YearMonth.now(),
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) {
            Icon(AppIcons.ChevronLeft, contentDescription = "上個月")
        }
        Column(
            Modifier.clip(CircleShape).clickable { onChange(home) }.padding(horizontal = 6.dp, vertical = 4.dp),
        ) {
            Text(
                text = label ?: "${month.year} 年 ${month.monthValue} 月",
                style = MaterialTheme.typography.titleMedium,
            )
            if (sub != null) Text(sub, style = MaterialTheme.typography.labelSmall, color = LocalCute.current.sub)
        }
        IconButton(onClick = { onChange(month.plusMonths(1)) }) {
            Icon(AppIcons.ChevronRight, contentDescription = "下個月")
        }
    }
}

@Composable
fun YearSwitcher(year: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onChange(year - 1) }) { Icon(AppIcons.ChevronLeft, contentDescription = "前一年") }
        Text(
            "$year 年",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.clip(CircleShape).clickable { onChange(LocalDate.now().year) }
                .padding(horizontal = 6.dp, vertical = 4.dp),
        )
        IconButton(onClick = { onChange(year + 1) }) { Icon(AppIcons.ChevronRight, contentDescription = "下一年") }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        if (trailing != null) trailing()
    }
}

/** 空狀態：吉祥物 + 一句話 */
@Composable
fun EmptyHint(mascot: String, text: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (mascot != "none") {
            Mascot(kind = mascot, mood = Mood.NORMAL, modifier = Modifier.size(96.dp))
            Spacer(Modifier.height(8.dp))
        }
        Text(
            text,
            textAlign = TextAlign.Center,
            color = LocalCute.current.sub,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

/** 設定頁用的一列選單 */
@Composable
fun MenuRow(emoji: String, title: String, subtitle: String?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(28.dp), contentAlignment = Alignment.Center) {
            CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph(emoji, 22.sp) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrEmpty()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalCute.current.sub,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = LocalCute.current.sub)
    }
}

/** 子頁面的標題列 */
/**
 * 整頁的對話框（記一筆的報銷／欠款、快速加入庫存）：視窗蓋滿整個螢幕，內容自己用 statusBarsPadding／navigationBarsPadding 避開系統列。
 * 只設 decorFitsSystemWindows = false 時，系統會把視窗往下推一個狀態列的高度、高度卻還是整個螢幕，最下面一截跑到畫面外
 * （放在最下面的按鈕或摘要會被切掉），所以另外把視窗設成可以蓋到狀態列。
 */
@Composable
fun FullScreenDialog(onDismissRequest: () -> Unit, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        // 轉方向時要照新的螢幕高度再設一次（讀了設定，換方向就會重跑下面的 SideEffect）
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val window = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
        val sizeKey = config.screenWidthDp to config.screenHeightDp
        androidx.compose.runtime.SideEffect {
            if (sizeKey.first > 0) window?.apply {
                // 高度用整個螢幕（含手勢列），MATCH_PARENT 會少掉手勢列那一條，露出後面變暗的底色
                val h = if (android.os.Build.VERSION.SDK_INT >= 30) windowManager.currentWindowMetrics.bounds.height()
                else android.util.DisplayMetrics().also { @Suppress("DEPRECATION") windowManager.defaultDisplay.getRealMetrics(it) }.heightPixels
                setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, h)
                // Android 11 起對話框視窗預設會避開系統列（往下推、少掉手勢列）；改成不避開，由內容自己留白
                if (android.os.Build.VERSION.SDK_INT >= 30) attributes = attributes.apply { fitInsetsTypes = 0 }
                addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
            }
        }
        content()
    }
}

@Composable
fun SubTopBar(title: String, onBack: () -> Unit, actions: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onBack) { Icon(AppIcons.ChevronLeft, contentDescription = "返回") }
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (actions != null) actions()
    }
}

@Composable
fun AmountText(amount: Long, color: Color, modifier: Modifier = Modifier, big: Boolean = false) {
    Text(
        tw.moneybook.app.formatMoney(amount),
        color = color,
        modifier = modifier,
        style = if (big) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.bodyLarge,
        fontWeight = if (big) FontWeight.Normal else FontWeight.SemiBold,
        maxLines = 1,
    )
}

/** 圖示挑選對話框：表情符號或內建圖片 */
@Composable
fun EmojiPickerDialog(
    current: String, onPick: (String) -> Unit, onDismiss: () -> Unit, onOwnPic: (() -> Unit)? = null,
    /** 「自己的」分頁在「從相簿選一張」下面多放的東西（例如之前存過的圖片） */
    ownExtra: (@Composable () -> Unit)? = null,
    /** 每個分頁最下面都有的東西（例如「用分類的圖示」） */
    footer: (@Composable () -> Unit)? = null,
) {
    var custom by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf(if (UserPics.isPic(current) && onOwnPic != null) 2 else if (AppImages.isImg(current)) 1 else 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("選一個圖示") },
        text = {
            Column {
                PillSegment(listOf("表情符號", "圖片") + (if (onOwnPic != null) listOf("自己的") else emptyList()), tab, { tab = it }, Modifier.fillMaxWidth(), equal = true)
                Spacer(Modifier.height(10.dp))
                if (tab == 2 && onOwnPic != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "用手機裡的圖片當圖示，例如照片、截圖。選好之後可以調整位置、加貼紙和文字；分類還可以去背（點背景把顏色相近的整片去掉，再用手指擦掉或補回）。",
                            style = MaterialTheme.typography.bodySmall, color = LocalCute.current.sub,
                        )
                        Text(
                            "小技巧：Samsung 相簿長按圖片裡的東西 →「另存為圖片」，存成去好背的圖片再選，最省事。",
                            style = MaterialTheme.typography.bodySmall, color = LocalCute.current.sub,
                        )
                        SoftButton("從相簿選一張", onOwnPic, Modifier.fillMaxWidth())
                        ownExtra?.invoke()
                    }
                    if (footer != null) { Spacer(Modifier.height(10.dp)); footer() }
                    return@Column
                }
                val list = if (tab == 0) Defaults.emojis else AppImages.all.keys.toList()
                LazyVerticalGrid(
                    columns = GridCells.Fixed(6),
                    modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    items(list) { e ->
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (e == current) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { onPick(e) },
                            contentAlignment = Alignment.Center,
                        ) { IconGlyph(e, 22.sp) }
                    }
                }
                if (tab == 0) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = custom,
                        onValueChange = { custom = it.take(8) },
                        label = { Text("或自己輸入表情符號") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (footer != null) { Spacer(Modifier.height(10.dp)); footer() }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (tab == 0 && custom.isNotBlank()) onPick(custom.trim()) else onDismiss() }) {
                Text(if (tab == 0 && custom.isNotBlank()) "使用" else "關閉")
            }
        },
    )
}

/**
 * 淡底色圓角塊按鈕（取代一行純文字的按鈕，看得出可以點）：
 * danger＝淡紅底紅字（刪除這類動作），平常是淡棕底主色字；compact 是比較小的版本，放在卡片角落、列表列裡。
 */
@Composable
fun SoftButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, danger: Boolean = false, compact: Boolean = false) {
    val cute = LocalCute.current
    val fg = if (danger) cute.expense else MaterialTheme.colorScheme.primary
    val bg = if (danger) cute.expense.copy(alpha = 0.14f) else cute.soft
    val shape = RoundedCornerShape(if (compact) 12.dp else 14.dp)
    Box(
        modifier.clip(shape).background(bg).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 7.dp else 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = fg, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium,
        )
    }
}

/** 淡底色圓角塊的圖示按鈕（例如帳戶明細右上角的鉛筆）；desc 是無障礙說明，也是畫面測試找得到的名字 */
@Composable
fun SoftIconButton(icon: String, desc: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val cute = LocalCute.current
    Box(
        modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(cute.soft)
            .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph(icon, 20.sp) }
    }
}

/** 簡單的確認對話框 */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = onConfirm) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}

/** 日期加上時間（沒有時間就只有日期），例如「今天・10/5 14:30」 */
fun dayTimeLabel(day: Long, time: Int): String = dayLabel(day) + if (time >= 0) " " + tw.moneybook.app.formatTime(time) else ""

fun dayLabel(day: Long): String {
    val d = LocalDate.ofEpochDay(day)
    val today = LocalDate.now()
    val w = WEEKDAYS[d.dayOfWeek.value - 1]
    return when (d) {
        today -> "今天・${d.monthValue}/${d.dayOfMonth}"
        today.minusDays(1) -> "昨天・${d.monthValue}/${d.dayOfMonth}"
        else -> "${d.monthValue}月${d.dayOfMonth}日 週$w"
    }
}

fun shortDate(day: Long): String {
    val d = LocalDate.ofEpochDay(day)
    return "${d.year}/${d.monthValue}/${d.dayOfMonth}"
}

/** 自己設計的日期選擇器：快速按鈕 + 月曆 */
@Composable
fun CuteDatePickerDialog(
    initial: Long,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit,
    title: String = "選擇日期",
) {
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    val fill = cute.btn
    val today = LocalDate.now()
    var sel by remember { mutableStateOf(LocalDate.ofEpochDay(initial)) }
    var shown by remember { mutableStateOf(YearMonth.from(sel)) }

    // 寬版（橫拿）高度不夠：左邊日期和按鈕、右邊月曆（每列矮一點）；直的照舊上下排（放不下時可以捲）
    val wide = isWide()
    val tapSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val head: @Composable () -> Unit = {
        Column {
            Text(title, style = MaterialTheme.typography.labelLarge, color = cute.sub)
            Text(
                "${sel.monthValue} 月 ${sel.dayOfMonth} 日・週${WEEKDAYS[sel.dayOfWeek.value - 1]}",
                style = MaterialTheme.typography.headlineSmall,
                color = primary,
            )
            if (sel.year != today.year) {
                Text("${sel.year} 年", style = MaterialTheme.typography.labelMedium, color = cute.sub)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("今天" to 0L, "昨天" to 1L, "前天" to 2L).forEach { (label, back) ->
                    val d = today.minusDays(back)
                    CuteChip(label, sel == d, {
                        sel = d
                        shown = YearMonth.from(d)
                    })
                }
            }
        }
    }
    val calendar: @Composable () -> Unit = {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(cute.card).padding(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "«",
                        fontSize = 20.sp,
                        color = cute.sub,
                        modifier = Modifier.clip(CircleShape).clickable { shown = shown.minusYears(1) }.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                    IconButton(onClick = { shown = shown.minusMonths(1) }, modifier = Modifier.size(36.dp)) {
                        Icon(AppIcons.ChevronLeft, contentDescription = "上個月")
                    }
                    Text(
                        "${shown.year} 年 ${shown.monthValue} 月",
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { shown = shown.plusMonths(1) }, modifier = Modifier.size(36.dp)) {
                        Icon(AppIcons.ChevronRight, contentDescription = "下個月")
                    }
                    Text(
                        "»",
                        fontSize = 20.sp,
                        color = cute.sub,
                        modifier = Modifier.clip(CircleShape).clickable { shown = shown.plusYears(1) }.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEachIndexed { i, w ->
                        Text(
                            w,
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (i == 0 || i == 6) cute.expense.copy(alpha = 0.7f) else cute.sub,
                        )
                    }
                }
                val lead = shown.atDay(1).dayOfWeek.value % 7
                val days = shown.lengthOfMonth()
                val weeks = (lead + days + 6) / 7
                for (w in 0 until weeks) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val n = w * 7 + c - lead + 1
                            Box(Modifier.weight(1f).height(if (wide) 36.dp else 40.dp), contentAlignment = Alignment.Center) {
                                if (n in 1..days) {
                                    val date = shown.atDay(n)
                                    val isSel = date == sel
                                    val isToday = date == today
                                    Box(
                                        Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(if (isSel) fill else Color.Transparent)
                                            .then(if (isToday && !isSel) Modifier.border(1.5.dp, fill, CircleShape) else Modifier)
                                            .clickable { sel = date },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            "$n",
                                            color = when {
                                                isSel -> cute.onBtn
                                                isToday -> primary
                                                else -> cute.ink
                                            },
                                            style = MaterialTheme.typography.bodyMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    }
    val buttons: @Composable () -> Unit = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Spacer(Modifier.width(4.dp))
                androidx.compose.material3.Button(onClick = { onPick(sel.toEpochDay()) }) { Text("確定") }
            }
    }

    // 寬版：系統預設的對話框太窄，改成整個畫面、日期框置中最寬 600dp，點旁邊空白關掉
    Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = !wide)) {
        Box(
            if (wide) Modifier.fillMaxSize().clickable(tapSrc, null, onClick = onDismiss).padding(24.dp) else Modifier,
            contentAlignment = Alignment.Center,
        ) {
        Column(
            Modifier
                .then(if (wide) Modifier.widthIn(max = 600.dp).clickable(tapSrc, null) {} else Modifier)
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(18.dp),
        ) {
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(Modifier.weight(0.9f)) {
                        head()
                        Spacer(Modifier.height(16.dp))
                        buttons()
                    }
                    Box(Modifier.weight(1f)) { calendar() }
                }
            } else {
                head()
                Spacer(Modifier.height(10.dp))
                calendar()
                Spacer(Modifier.height(12.dp))
                buttons()
            }
        }
        }
    }
}

/**
 * 記完（或改完）一筆回到列表：把那一筆捲到畫面正中間；上面的內容不夠多就停在最上面（下面不夠就停在最下面）。
 * 如果它就是列表裡最上面的第一筆，上面沒有其他明細，就直接回到最上面，不把上方的摘要卡捲掉。
 * indexOf 回傳那一筆在這個列表裡的項目編號，不在這個列表（例如在別的月份）回傳 -1；firstTxnIndex 是第一筆明細的項目編號。
 * 不在目前這個列表時，先呼叫 switchTo 切到那一筆所在的月份（切了回傳 true），等畫面換好再捲過去。
 * 回傳要高亮的那一筆的 id：一直亮著，直到離開這一頁，或 resetKey（月份、選到的日期）變了。
 */
@Composable
fun CenterOnSaved(
    vm: MoneyViewModel,
    state: androidx.compose.foundation.lazy.LazyListState,
    firstTxnIndex: Int,
    resetKey: Any?,
    switchTo: (Txn) -> Boolean = { false },
    indexOf: (Long) -> Int,
): Long? {
    val id = vm.savedTxnId
    var shown by remember { mutableStateOf<Pair<Long, Any?>?>(null) }
    val keyNow = androidx.compose.runtime.rememberUpdatedState(resetKey)
    // 換月份之後要用新的列表算編號，所以讀最新一次組合的函式
    val latest = androidx.compose.runtime.rememberUpdatedState(indexOf)
    androidx.compose.runtime.LaunchedEffect(id) {
        if (id == null) return@LaunchedEffect
        try {
            var idx = latest.value(id)
            if (idx < 0) {
                val t = vm.data.txns.firstOrNull { it.id == id }
                if (t != null && switchTo(t)) {
                    repeat(2) { androidx.compose.runtime.withFrameNanos { } }
                    idx = latest.value(id)
                }
            }
            if (idx < 0) return@LaunchedEffect
            shown = id to keyNow.value
            if (idx <= firstTxnIndex) {
                state.scrollToItem(0)
                return@LaunchedEffect
            }
            state.scrollToItem(idx)
            val info = kotlinx.coroutines.withTimeoutOrNull(1000) {
                androidx.compose.runtime.snapshotFlow { state.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx } }
                    .filterNotNull().first()
            } ?: return@LaunchedEffect
            val lay = state.layoutInfo
            val want = lay.viewportStartOffset + (lay.viewportEndOffset - lay.viewportStartOffset - info.size) / 2
            state.scrollBy((info.offset - want).toFloat())
        } finally {
            vm.savedTxnId = null
        }
    }
    return shown?.takeIf { it.second == resetKey }?.first
}

/** 依「日期標題＋當天每一列」排列的列表裡，某一筆的項目編號（base = 前面固定項目的數量）；不在裡面回傳 -1 */
fun txnItemIndex(groups: Map<Long, List<LedgerEntry>>, base: Int, id: Long): Int {
    var i = base
    for ((_, l) in groups) {
        i += 1
        val k = l.indexOfFirst { it.txn?.id == id }
        if (k >= 0) return i + k
        i += l.size
    }
    return -1
}

