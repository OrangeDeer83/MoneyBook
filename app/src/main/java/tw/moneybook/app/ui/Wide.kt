package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/*
 * 寬版（使用者 12/12，草圖 ci-out/plan_landscape.png）：可用寬度 ≥ 600dp（手機橫拿、平板直拿都算）就用寬版。
 * 看的是「寬度」不是方向：分割畫面變窄了就回到直的版面。
 * - 主畫面：導覽列移到左邊直排（＋記一筆在中間），內容在右邊
 * - 首頁：左邊摘要卡片、右邊明細，各自捲動
 * - 統計：卡片一排 2～3 張
 * - 記一筆（使用者 12/13 改，草圖 ci-out/land_edit_panel.png ②③、land_edit_anim.png）：不再整個畫面切兩半，
 *   改成從離選單遠的那一邊滑出一條跟直拿一樣排法的面板，旁邊留著原本那一頁（首頁只留明細）
 * - 每一頁都有導覽列（帳戶明細、搜尋…也有）；導覽列可以放左邊或右邊（我的 → 外觀與吉祥物）
 * - 其他頁：內容置中、最寬 600dp
 * 注意：寬窄兩種版面的「組合結構」要盡量一樣（只換 Modifier，或用 NavFrame 這種固定順序的版面），
 * 轉方向時 Activity 重建，rememberSaveable 才找得回原本的值（記一筆填到一半的內容）。
 */

/** 寬度到這個（dp）就用寬版 */
const val WIDE_MIN_DP = 600

/** 寬版時一般頁面內容最寬，兩邊留白 */
val PageMaxWidth = 600.dp

/** 寬版統計頁最寬（一排 2～3 張卡片） */
val WideCardMaxWidth = 1200.dp

/** 統計卡片一欄至少這麼寬（dp）才多放一欄 */
const val STAT_COL_MIN_DP = 280

/** 統計卡片一欄比這個窄（dp）就用半排的樣子（上下排、比較精簡） */
const val STAT_COL_HALF_DP = 330

/** 可用寬度（dp）是不是寬版 */
fun isWideWidth(widthDp: Int): Boolean = widthDp >= WIDE_MIN_DP

/** 目前畫面是不是寬版（分割畫面時是這個視窗的寬度） */
@Composable
fun isWide(): Boolean = isWideWidth(LocalConfiguration.current.screenWidthDp)

/** 一般頁面在寬版時置中、最寬 600dp；直的不變 */
fun Modifier.pageMax(wide: Boolean): Modifier = if (wide) widthIn(max = PageMaxWidth) else this

/**
 * 寬版時左右兩邊的瀏海、三鍵導覽列（橫拿時在左邊或右邊）：整個畫面先讓開，裡面各頁的 navigationBarsPadding 就只剩下面。
 * 直的不變（照舊由各頁自己處理）。
 */
@Composable
fun Modifier.wideSideInsets(wide: Boolean): Modifier =
    if (wide) windowInsetsPadding(WindowInsets.displayCutout.union(WindowInsets.navigationBars).only(WindowInsetsSides.Horizontal)) else this

/** 統計頁一排放幾張卡片：widthDp 是列表可以用的寬度（扣掉導覽列），左右各留 16dp、卡片間隔 8dp；2～3 張 */
fun statColumns(widthDp: Float): Int = ((widthDp - 32f + 8f) / (STAT_COL_MIN_DP + 8f)).toInt().coerceIn(2, 3)

/** 一欄卡片的寬度（dp） */
fun statColumnWidth(widthDp: Float, cols: Int): Float = (widthDp - 8f * (cols - 1)) / cols

/** 一張卡片放在第幾欄、離上面多遠 */
data class GridSpot(val col: Int, val y: Int)

/**
 * 瀑布流排版：照順序，每張放到目前最矮的那一欄（一樣矮放左邊），卡片高度不同也不會留一大塊空白。
 * 回傳每張的位置和整體高度（最高那一欄）。
 */
fun masonry(heights: List<Int>, cols: Int, gap: Int): Pair<List<GridSpot>, Int> {
    val n = cols.coerceAtLeast(1)
    val bottom = IntArray(n)
    val used = BooleanArray(n)
    val spots = heights.map { h ->
        var c = 0
        for (i in 1 until n) if (bottom[i] < bottom[c]) c = i
        val y = if (used[c]) bottom[c] + gap else 0
        bottom[c] = y + h
        used[c] = true
        GridSpot(c, y)
    }
    return spots to (bottom.maxOrNull() ?: 0)
}

/**
 * 首頁轉方向時捲動位置對過去。直的列表前面有 base 個摘要項目、後面才是明細；寬版右邊只有明細。
 * 直的捲到摘要裡（還沒到明細）→ 寬版明細從頭；捲到明細 → 同一個項目。
 */
fun homeNarrowToWide(index: Int, offset: Int, base: Int): Pair<Int, Int> =
    if (index < base) 0 to 0 else (index - base) to offset

/** 寬版 → 直的：明細在最上面就回到整頁最上面（摘要看得到），不然捲到同一個明細項目 */
fun homeWideToNarrow(index: Int, offset: Int, base: Int): Pair<Int, Int> =
    if (index == 0 && offset == 0) 0 to 0 else (index + base) to offset

/**
 * 主畫面的外框：content（各分頁）和 bar（導覽列）。直的導覽列在下面、寬版在左邊。
 * 兩種都用同一個版面、content 永遠是第一個，轉方向時分頁裡記住的東西才不會不見。
 */
@Composable
internal fun NavFrame(wide: Boolean, content: @Composable () -> Unit, bar: @Composable () -> Unit) {
    Layout(contents = listOf(content, bar), modifier = Modifier.fillMaxHeight().fillMaxWidth()) { (cm, bm), c ->
        val w = c.maxWidth
        val h = c.maxHeight
        if (wide) {
            val bp = bm.map { it.measure(Constraints(maxWidth = w, minHeight = h, maxHeight = h)) }
            val bw = bp.maxOfOrNull { it.width } ?: 0
            val cp = cm.map { it.measure(Constraints.fixed((w - bw).coerceAtLeast(0), h)) }
            layout(w, h) {
                cp.forEach { it.place(bw, 0) }
                bp.forEach { it.place(0, 0) }
            }
        } else {
            val bp = bm.map { it.measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h)) }
            val bh = bp.maxOfOrNull { it.height } ?: 0
            val cp = cm.map { it.measure(Constraints.fixed(w, (h - bh).coerceAtLeast(0))) }
            layout(w, h) {
                // 導覽列後放：浮起來的 ＋ 和陰影蓋在內容上面
                cp.forEach { it.place(0, 0) }
                bp.forEach { it.place(0, h - bh) }
            }
        }
    }
}

/** 寬版的導覽列：直排（明細、帳戶、＋記一筆、統計、我的），選中的樣子跟底部導覽列一樣；right＝放在右邊 */
@Composable
internal fun SideRail(tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit, right: Boolean = false) {
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(start = if (right) 0.dp else 8.dp, end = if (right) 8.dp else 0.dp, top = 8.dp, bottom = 8.dp)) {
        Column(
            Modifier.fillMaxHeight().width(80.dp)
                .shadow(8.dp, shape, clip = false)
                .background(cute.card, shape)
                .padding(horizontal = 6.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceEvenly,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Tabs.forEachIndexed { i, t ->
                if (i == 2) {
                    Box(
                        Modifier.size(56.dp)
                            .shadow(6.dp, RoundedCornerShape(20.dp), clip = false)
                            .clip(RoundedCornerShape(20.dp))
                            .background(cute.btn)
                            .clickable(onClick = onAdd),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            androidx.compose.material.icons.Icons.Filled.Add,
                            contentDescription = "記一筆",
                            tint = cute.onBtn,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                }
                val on = i == tab
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (on) cute.soft else Color.Transparent)
                        .clickable { onTab(i) }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, contentDescription = t.label, tint = if (on) primary else cute.sub, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(t.label, fontSize = 11.sp, color = if (on) primary else cute.sub)
                }
            }
        }
    }
}

// ───────────────────────── 記一筆面板（使用者 12/13） ─────────────────────────

/** 記一筆面板打開的程度（0＝關、1＝全開），給首頁收起摘要用；在排版、繪製階段讀，不會每一格都重組 */
val LocalPanelP = compositionLocalOf<() -> Float> { { 0f } }

/** 記一筆面板正在改的那一筆（明細裡框起來）；沒有＝null */
val LocalEditingId = compositionLocalOf<Long?> { null }

/** 導覽列在右邊（寬版）：首頁的明細也放到靠記一筆那邊 */
val LocalRailRight = compositionLocalOf { false }

/** 記一筆面板多寬（dp）：導覽列以外的一半，最窄 340、最寬 440 */
fun panelWidthDp(availDp: Float): Float = (availDp * 0.5f).coerceIn(340f, 440f)

/** 寬版外框裡各塊放哪裡（px）：底下那一頁的 x 和寬度、面板的 x */
data class FrameSpots(val baseX: Int, val baseW: Int, val panelX: Int)

/**
 * w＝整個寬、rw＝導覽列寬、pw＝面板寬、p＝面板打開的程度（0～1）、right＝導覽列在右邊。
 * 面板固定在離導覽列最遠的那一邊（從桌子裡浮上來，見 MoneyApp 的 graphicsLayer），底下那一頁跟著讓出位置。
 */
fun frameSpots(w: Int, rw: Int, pw: Int, p: Float, right: Boolean): FrameSpots {
    val shown = (pw * p.coerceIn(0f, 1f)).toInt()
    val baseW = (w - rw - shown).coerceAtLeast(0)
    return if (!right) FrameSpots(baseX = rw, baseW = baseW, panelX = w - pw)
    else FrameSpots(baseX = shown, baseW = baseW, panelX = 0)
}

/**
 * 面板打開到 p 時，底下那一頁的寬度是 w（dp），反推面板關著時它有多寬（dp）：
 * 面板寬＝全寬的一半（夾在 340～440），底下那一頁＝全寬－面板寬×p。首頁、日曆、統計用來讓沒動的那一欄固定不動。
 */
fun baseFullDp(wDp: Float, p: Float): Float {
    val v = p.coerceIn(0f, 1f)
    val half = wDp / (1f - v / 2f)
    return when {
        half * 0.5f < 340f -> wDp + 340f * v
        half * 0.5f > 440f -> wDp + 440f * v
        else -> half
    }
}

/**
 * App 最外面的版面：base（底下那一頁）、panel（記一筆）、rail（導覽列）。三塊的順序永遠一樣，
 * 轉方向時記一筆填到一半的內容才找得回來（記一筆直的、寬的都放在 panel 這一格）。
 * - 直的：base 和 panel 都是整個畫面，panel 疊在上面（動畫在 panel 自己的 graphicsLayer）
 * - 寬版：導覽列一邊、面板固定在另一邊（從桌子裡浮上來），底下那一頁照 p 讓出寬度（p 在排版時讀，動畫時只重新排版）
 */
@Composable
internal fun AppFrame(
    wide: Boolean,
    right: Boolean,
    p: () -> Float,
    base: @Composable () -> Unit,
    panel: @Composable () -> Unit,
    rail: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    Layout(contents = listOf(base, panel, rail), modifier = modifier.fillMaxSize()) { (bm, pm, rm), c ->
        val w = c.maxWidth
        val h = c.maxHeight
        if (!wide) {
            val bp = bm.map { it.measure(Constraints.fixed(w, h)) }
            val pp = pm.map { it.measure(Constraints.fixed(w, h)) }
            layout(w, h) {
                bp.forEach { it.place(0, 0) }
                pp.forEach { it.place(0, 0) }
            }
        } else {
            val rp = rm.map { it.measure(Constraints(maxWidth = w, minHeight = h, maxHeight = h)) }
            val rw = rp.maxOfOrNull { it.width } ?: 0
            val pw = panelWidthDp((w - rw).toDp().value).dp.roundToPx().coerceAtMost(w - rw)
            val s = frameSpots(w, rw, pw, p(), right)
            val bp = bm.map { it.measure(Constraints.fixed(s.baseW, h)) }
            val pp = pm.map { it.measure(Constraints.fixed(pw, h)) }
            layout(w, h) {
                bp.forEach { it.place(s.baseX, 0) }
                pp.forEach { it.place(s.panelX, 0) }
                rp.forEach { it.place(if (right) w - rw else 0, 0) }
            }
        }
    }
}

/**
 * 記一筆面板打開時，離開的那一塊「沉進桌子裡」（使用者 12/13，草圖 ci-out/land_sink.png）：
 * 先縮小、變淡，後半段往導覽列那邊飄一點消失（drift＝飄走的方向，-1 往左、1 往右、0 不飄）。v＝打開的程度 0～1。
 */
fun Modifier.sinkAway(v: () -> Float, drift: Float): Modifier = graphicsLayer {
    val e = v().coerceIn(0f, 1f)
    val s = 1f - 0.22f * (e * 1.6f).coerceAtMost(1f)
    scaleX = s
    scaleY = s
    alpha = 1f - e
    translationX = drift * 30.dp.toPx() * ((e - 0.35f) / 0.65f).coerceIn(0f, 1f)
}

/**
 * 首頁、日曆寬版的兩欄：side（摘要／日曆，靠導覽列那邊）和 list（明細）。
 * 記一筆面板打開時像摩天輪的車廂往導覽列那邊移一格（使用者 12/13）：記一筆從桌子裡浮上來、明細平平地橫移到 side 的位置、side 沉進桌子裡。
 * listFirst＝明細放前面（導覽列在右邊時整個左右相反）。ratio＝side 佔的比例（關著時）。
 */
@Composable
internal fun HomeColumns(listFirst: Boolean, summary: @Composable () -> Unit, list: @Composable () -> Unit, ratio: Float = 1f / 2.15f) {
    val p = LocalPanelP.current
    Layout(
        contents = listOf(
            { Box(Modifier.sinkAway(p, if (listFirst) 1f else -1f)) { summary() } },
            list,
        ),
        modifier = Modifier.fillMaxSize().clipToBounds(),
    ) { (sm, lm), c ->
        val w = c.maxWidth
        val h = c.maxHeight
        val v = p().coerceIn(0f, 1f)
        // side 照面板關著時的寬度量，位置固定不動，在原地沉下去
        val full = baseFullDp(w.toDp().value, v).dp.roundToPx()
        val sFull = (full * ratio).toInt()
        val sw = (sFull * (1f - v)).toInt()
        val lw = w - sw
        val sp = sm.map { it.measure(Constraints.fixed(sFull, h)) }
        val lp = lm.map { it.measure(Constraints.fixed(lw, h)) }
        layout(w, h) {
            // 沉到底就不畫了（也不會被 TalkBack 念到）
            val sinking = v < 1f
            if (listFirst) {
                if (sinking) sp.forEach { it.place(w - sFull, 0) }
                lp.forEach { it.place(0, 0) }
            } else {
                if (sinking) sp.forEach { it.place(0, 0) }
                lp.forEach { it.place(sw, 0) }
            }
        }
    }
}


/** 統計寬版兩欄的寬度（px）：另一欄跟記一筆面板一樣寬（記一筆浮上來剛好佔住它的位置），靠導覽列那一欄拿剩下的 */
fun statColumnWidths(fullPx: Int, panelPx: Int): Pair<Int, Int> {
    val other = panelPx.coerceIn(0, fullPx)
    return (fullPx - other) to other
}

/**
 * 統計寬版的兩欄（使用者 12/13）：main 靠導覽列、other 在另一邊。
 * 記一筆打開時 main 不動、other 在原地沉進桌子裡，記一筆在同一個位置浮上來（other 畫在底下那一頁外面也沒關係，面板會蓋在上面）。
 */
@Composable
internal fun StatColumns(railRight: Boolean, main: @Composable () -> Unit, other: @Composable () -> Unit) {
    val p = LocalPanelP.current
    Layout(
        contents = listOf(
            main,
            { Box(Modifier.sinkAway(p, 0f)) { other() } },
        ),
        modifier = Modifier.fillMaxSize(),
    ) { (mm, om), c ->
        val w = c.maxWidth
        val h = c.maxHeight
        val v = p().coerceIn(0f, 1f)
        val fullDp = baseFullDp(w.toDp().value, v)
        val (mw, ow) = statColumnWidths(fullDp.dp.roundToPx(), panelWidthDp(fullDp).dp.roundToPx())
        val mp = mm.map { it.measure(Constraints.fixed(mw, h)) }
        val op = om.map { it.measure(Constraints.fixed(ow, h)) }
        layout(w, h) {
            // other 沉到底就不畫了（也不會被 TalkBack 念到）
            val sinking = v < 1f
            if (!railRight) {
                mp.forEach { it.place(0, 0) }
                if (sinking) op.forEach { it.place(mw, 0) }
            } else {
                // 導覽列在右：底下那一頁往右讓，main 貼著右邊、other 在左邊（超出去的部分被面板蓋住）
                mp.forEach { it.place(w - mw, 0) }
                if (sinking) op.forEach { it.place(w - mw - ow, 0) }
            }
        }
    }
}
