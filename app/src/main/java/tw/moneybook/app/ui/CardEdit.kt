package tw.moneybook.app.ui

import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import tw.moneybook.app.CardLayout
import tw.moneybook.app.CardPage
import tw.moneybook.app.MoneyViewModel

/** 拖曳放下的位置：插在第 index 排前面、放進半排的空位、跟同一排的另一張對調、或丟進隱藏區 */
private sealed interface Drop {
    data class Row(val index: Int) : Drop
    data class Slot(val row: Int, val right: Boolean) : Drop
    data class Swap(val row: Int, val right: Boolean) : Drop
    data object Hide : Drop
}

/**
 * 調整排版（從統計頁卡片的 •••「調整排版…」進來）：照實際寬度排的簡化卡片（只寫名字），所見即所得。
 * 長按卡片拖到兩排之間、半排的空位或隱藏區，拖到同一排另一張上面就兩張對調；••• 選整排／半排、隱藏
 * （使用者 12/5 選：靠左／靠右拿掉，改用拖的，草圖 ci-out/widget_rows.png ③）。改了馬上存，右上角「完成」回去。
 */
@Composable
fun CardLayoutScreen(vm: MoneyViewModel, page: CardPage, onBack: () -> Unit) {
    val layout = vm.cardLayout(page)
    CardLayoutEditor(
        page = page, layout = layout, save = { l -> if (l != layout) vm.setCardLayout(page, l) },
        title = "調整排版・${page.title}", onBack = onBack, onReset = { vm.resetCardLayout(page) },
    )
}

/** 排版頁上的字（統計卡片、自組小工具各用自己的說法） */
class LayoutTexts(
    val hint: String = "長按卡片拖到想要的位置，拖到旁邊那張上面就對調；••• 改寬度或隱藏",
    val reset: String = "恢復預設",
    val empty: String = "所有卡片都隱藏了，從下面加回來",
    val hiddenTitle: (Int) -> String = { "隱藏的卡片（$it）" },
    val hiddenHint: (Boolean) -> String = { none ->
        if (none) "把卡片拖到這裡，或按卡片的 ••• 選「隱藏」" else "點「＋ 顯示」加到最下面；也可以長按拖到上面想要的位置"
    },
    val show: String = "＋ 顯示",
    val hide: String = "隱藏",
    val menuDesc: String = "卡片選單",
)

/**
 * 調整排版的畫面本體（統計卡片、自組小工具共用）：header 放在清單上面（小工具的預覽、名字…）、footer 放在最下面（外觀）；
 * name：卡片上寫的名字；badge：名字下面多一個灰色小標（例如「放不下」）；hiddenIds：隱藏區要列哪幾張（照順序）；
 * extraMenu：••• 選單多的項目（close 關掉選單）；rowLabel：每一排左邊的小字（小工具寫第幾排）；afterRows：排版下面、隱藏區上面
 */
@Composable
fun CardLayoutEditor(
    page: CardPage,
    layout: CardLayout,
    save: (CardLayout) -> Unit,
    title: String,
    onBack: () -> Unit,
    onReset: () -> Unit,
    texts: LayoutTexts = LayoutTexts(),
    name: (String) -> String = { page.name(it) },
    badge: (String) -> String? = { null },
    hiddenIds: List<String> = layout.hidden,
    extraMenu: @Composable (id: String, close: () -> Unit) -> Unit = { _, _ -> },
    rowLabel: ((Int) -> String)? = null,
    afterRows: @Composable () -> Unit = {},
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
) {
    BackHandler { onBack() }
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    // 拖曳中的卡片、手指位置（螢幕座標）、按住的地方在卡片裡的位置、卡片大小
    var dragId by remember { mutableStateOf<String?>(null) }
    var finger by remember { mutableStateOf(Offset.Zero) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var dragW by remember { mutableStateOf(0) }
    var rootPos by remember { mutableStateOf(Offset.Zero) }
    // 每一排、每一個半排格子、隱藏區在螢幕上的位置（找放下的位置用）
    val rowBounds = remember { mutableStateMapOf<Int, Rect>() }
    var hiddenArea by remember { mutableStateOf(Rect.Zero) }
    // 拖到清單上下邊界時一路捲動（卡片多時才拖得到畫面外的位置）
    val scroll = rememberScrollState()
    val dragScroll = rememberDragScroll(scroll)
    androidx.compose.runtime.LaunchedEffect(dragId != null) {
        if (dragId != null) dragScroll.run(density, { finger.y })
    }

    fun targetOf(id: String, p: Offset): Drop? {
        if (hiddenArea.contains(p)) return if (id in layout.hidden) null else Drop.Hide
        val n = layout.rows.size
        for (i in 0 until n) {
            val b = rowBounds[i] ?: continue
            if (p.y < b.top) return Drop.Row(i)
            if (p.y <= b.bottom) {
                val r = layout.rows[i]
                if (r.half && page.canHalf(id)) {
                    val right = p.x > b.center.x
                    val who = if (right) r.right else r.left
                    if (who == null) return Drop.Slot(i, right)
                    if (who == id) return null
                    // 拖到同一排另一張上面：兩張對調
                    if (id in r.ids) return Drop.Swap(i, right)
                }
                return Drop.Row(if (p.y < b.center.y) i else i + 1)
            }
        }
        return Drop.Row(n)
    }

    fun apply(id: String, t: Drop): CardLayout = when (t) {
        is Drop.Row -> page.moveToRow(layout, id, t.index)
        is Drop.Slot -> page.moveToSlot(layout, id, t.row, t.right)
        is Drop.Swap -> page.setSide(layout, id, t.right)
        Drop.Hide -> page.hide(layout, id)
    }

    // 目前手指下的放置位置；放下去不會改變排版的就不顯示
    val target = dragId?.let { id -> targetOf(id, finger)?.takeIf { apply(id, it) != layout } }

    /** 掛在卡片上的長按拖曳 */
    @Composable
    fun Modifier.draggable(id: String): Modifier {
        val bounds = remember { arrayOf(Rect.Zero) }
        return onGloballyPositioned { bounds[0] = it.boundsInWindow() }
            .pointerInput(id, layout) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { off ->
                        dragId = id
                        grab = off
                        finger = bounds[0].topLeft + off
                        dragW = size.width
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    },
                    onDrag = { ch, amount ->
                        ch.consume()
                        finger += amount
                    },
                    onDragEnd = {
                        targetOf(id, finger)?.let { save(apply(id, it)) }
                        dragId = null
                    },
                    onDragCancel = { dragId = null },
                )
            }
    }

    @Composable
    fun EditCard(id: String, modifier: Modifier) {
        val i = layout.rowOf(id)
        val half = i >= 0 && layout.rows[i].half
        val canHalf = page.canHalf(id)
        var menu by remember { mutableStateOf(false) }
        // TalkBack：卡片的 ••• 上有「上移／下移」動作（合規檢查第 13 項，畫面不變），跟拖到上一排前面、下一排後面一樣。
        // 放在 ••• 上：它本來就念得到，緊接在卡片名字後面
        val up = page.moveBy(layout, id, -1)
        val down = page.moveBy(layout, id, 1)
        // 靠左／靠右改用拖的，TalkBack 一樣有動作可以換邊
        val side = if (half) page.setSide(layout, id, layout.rows[i].right != id).takeIf { it != layout } else null
        val sideName = if (half && layout.rows[i].right == id) "換到左邊" else "換到右邊"
        // 拖過來要跟這張對調：框起來
        val swapLit = target is Drop.Swap && dragId != id && i == (target as Drop.Swap).row
        Row(
            modifier.alpha(if (dragId == id) 0.35f else 1f).draggable(id)
                .clip(RoundedCornerShape(14.dp)).background(cute.card)
                .border(if (swapLit) 2.5.dp else 1.dp, if (swapLit) primary else cute.soft, RoundedCornerShape(14.dp))
                .heightIn(min = 60.dp).padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(name(id), style = MaterialTheme.typography.titleSmall, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        when {
                            !canHalf -> "只能整排"
                            half -> "半排"
                            else -> "整排・可以改半排"
                        },
                        style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1,
                    )
                    badge(id)?.let { b ->
                        Spacer(Modifier.width(6.dp))
                        Text(
                            b, style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(cute.soft).padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                    }
                }
            }
            Box {
                Box(
                    Modifier.size(36.dp).clip(CircleShape).clickable { menu = true }
                        .semantics {
                            customActions = listOfNotNull(
                                up?.let { l -> CustomAccessibilityAction("上移") { save(l); true } },
                                down?.let { l -> CustomAccessibilityAction("下移") { save(l); true } },
                                side?.let { l -> CustomAccessibilityAction(sideName) { save(l); true } },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) { Icon(AppIcons.More, contentDescription = texts.menuDesc, tint = cute.sub, modifier = Modifier.size(20.dp)) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    val check: @Composable () -> Unit = { Icon(AppIcons.LCheck, contentDescription = "目前", modifier = Modifier.size(18.dp)) }
                    if (canHalf) {
                        DropdownMenuItem(text = { Text("整排") }, trailingIcon = if (!half) check else null, onClick = { menu = false; save(page.setHalf(layout, id, false)) })
                        DropdownMenuItem(text = { Text("半排") }, trailingIcon = if (half) check else null, onClick = { menu = false; save(page.setHalf(layout, id, true)) })
                    }
                    extraMenu(id) { menu = false }
                    DropdownMenuItem(text = { Text(texts.hide, color = cute.expense) }, onClick = { menu = false; save(page.hide(layout, id)) })
                }
            }
        }
    }

    Box(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .onGloballyPositioned { rootPos = it.positionInWindow() }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            SubTopBar(title, onBack) {
                TextButton(onClick = onBack) { Text("完成", style = MaterialTheme.typography.titleSmall) }
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).dragScrollArea(dragScroll).verticalScroll(scroll, enabled = dragId == null)
                    .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            ) {
                header()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        texts.hint,
                        style = MaterialTheme.typography.bodySmall, color = cute.sub, modifier = Modifier.weight(1f),
                    )
                    SoftButton(texts.reset, onReset, compact = true)
                }
                Spacer(Modifier.height(12.dp))
                Column(Modifier.widthIn(max = CardMaxWidth).fillMaxWidth().align(Alignment.CenterHorizontally), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (layout.rows.isEmpty()) {
                        Text(texts.empty, style = MaterialTheme.typography.bodyMedium, color = cute.sub,
                            modifier = Modifier.fillMaxWidth().onGloballyPositioned { rowBounds.clear() }.padding(vertical = 16.dp))
                    }
                    layout.rows.forEachIndexed { i, r ->
                        Row(
                            Modifier.fillMaxWidth().height(IntrinsicSize.Min).onGloballyPositioned { rowBounds[i] = it.boundsInWindow() },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowLabel?.let { lab ->
                                Text(
                                    lab(i), style = MaterialTheme.typography.labelMedium, color = primary, maxLines = 1,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                    modifier = Modifier.width(30.dp).align(Alignment.CenterVertically).semantics { contentDescription = "第 ${lab(i)} 排" },
                                )
                            }
                            if (!r.half) {
                                key(r.left) { EditCard(r.left!!, Modifier.weight(1f)) }
                            } else {
                                listOf(r.left to false, r.right to true).forEach { (id, right) ->
                                    if (id != null) {
                                        key(id) { EditCard(id, Modifier.weight(1f).fillMaxHeight()) }
                                    } else {
                                        val lit = target == Drop.Slot(i, right)
                                        Box(
                                            Modifier.weight(1f).fillMaxHeight().heightIn(min = 60.dp).drawBehind {
                                                drawRoundRect(
                                                    if (lit) primary else cute.sub.copy(alpha = 0.6f),
                                                    style = Stroke(width = (if (lit) 2.5f else 1.5f).dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))),
                                                    cornerRadius = CornerRadius(14.dp.toPx()),
                                                )
                                            },
                                            contentAlignment = Alignment.Center,
                                        ) { Text("空位", style = MaterialTheme.typography.labelMedium, color = if (lit) primary else cute.sub) }
                                    }
                                }
                            }
                        }
                    }
                    afterRows()
                    // 隱藏的卡片：點「＋ 顯示」加到最下面，或長按拖到上面
                    Spacer(Modifier.height(12.dp))
                    HorizontalDivider(color = cute.soft, thickness = 2.dp)
                    Column(
                        Modifier.fillMaxWidth().onGloballyPositioned { hiddenArea = it.boundsInWindow() }
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (target == Drop.Hide) cute.soft else androidx.compose.ui.graphics.Color.Transparent),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(texts.hiddenTitle(hiddenIds.size), style = MaterialTheme.typography.titleSmall)
                        Text(texts.hiddenHint(hiddenIds.isEmpty()), style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        hiddenIds.forEach { id ->
                            key(id) {
                                Row(
                                    Modifier.fillMaxWidth().alpha(if (dragId == id) 0.35f else 1f).draggable(id)
                                        .clip(RoundedCornerShape(14.dp)).background(cute.soft.copy(alpha = 0.5f))
                                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(name(id), style = MaterialTheme.typography.titleSmall, color = cute.sub, modifier = Modifier.weight(1f))
                                    TextButton(onClick = { save(page.show(layout, id)) }) { Text(texts.show) }
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                    }
                    footer()
                }
            }
        }

        // 插入位置的線（畫在上面，不推動其他卡片，拖起來才不會跳）
        val t = target
        if (t is Drop.Row) {
            val y = when {
                layout.rows.isEmpty() -> null
                t.index < layout.rows.size -> rowBounds[t.index]?.top?.minus(with(density) { 4.dp.toPx() })
                else -> rowBounds[layout.rows.size - 1]?.bottom?.plus(with(density) { 4.dp.toPx() })
            }
            val x = rowBounds[0]
            if (y != null && x != null) {
                Box(
                    Modifier.offset { IntOffset((x.left - rootPos.x).toInt(), (y - rootPos.y).toInt() - 2.dp.roundToPx()) }
                        .width(with(density) { x.width.toDp() }).height(4.dp).clip(CircleShape).background(primary)
                )
            }
        }
        // 拖曳中的卡片跟著手指
        dragId?.let { id ->
            Row(
                Modifier.offset { IntOffset((finger.x - grab.x - rootPos.x).toInt(), (finger.y - grab.y - rootPos.y).toInt()) }
                    .width(with(density) { dragW.toDp() }).shadow(8.dp, RoundedCornerShape(14.dp))
                    .clip(RoundedCornerShape(14.dp)).background(cute.card).border(2.dp, primary, RoundedCornerShape(14.dp))
                    .heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Text(name(id), style = MaterialTheme.typography.titleSmall) }
        }
    }
}
