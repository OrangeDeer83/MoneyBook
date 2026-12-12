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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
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
 * - 記一筆：左邊欄位、右邊金額和計算機鍵盤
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

/** 寬版的導覽列：左邊直排（明細、帳戶、＋記一筆、統計、我的），選中的樣子跟底部導覽列一樣 */
@Composable
internal fun SideRail(tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit) {
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(28.dp)
    Box(Modifier.fillMaxHeight().statusBarsPadding().navigationBarsPadding().padding(start = 8.dp, top = 8.dp, bottom = 8.dp)) {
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
