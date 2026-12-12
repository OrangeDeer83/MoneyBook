package tw.moneybook.app.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.YearReview
import tw.moneybook.app.YrPage
import tw.moneybook.app.formatMoney
import tw.moneybook.app.yearReview
import tw.moneybook.app.reviewBubble
import java.io.File
import java.time.LocalDate

/*
 * 年度回顧的畫面（使用者 12/12，草圖 ci-out/plan_review.png；計算在 YearReview.kt）：
 * 統計 → 年最上面的入口卡、首頁 12/15～1/31 的小泡泡、點進去全螢幕左右滑（下面的點點是第幾張），
 * 每張下面可以「存成圖片分享」（只把那張卡畫成圖片，用 Android 分享交給使用者選的 App，不上傳任何地方）。
 */

/** 吉祥物的名字（照設定；關掉吉祥物時寫「記帳本」） */
@Composable
private fun reviewName(vm: MoneyViewModel): String {
    val p = vm.data.prefs
    return if (p.mascot == "none") "記帳本" else p.mascotName.ifBlank { mascotDefaultName(p.mascot) }
}

/** 吉祥物（關掉吉祥物時用帳本的圖示） */
@Composable
private fun ReviewMascot(vm: MoneyViewModel, mood: Mood, size: androidx.compose.ui.unit.Dp) {
    val kind = vm.data.prefs.mascot
    if (kind == "none") CatBubble("img:ui_ledger", 2, size) else Mascot(kind, mood, Modifier.size(size))
}

/** 統計 → 年最上面的入口卡：「YYYY 年度回顧」＋「小鹿幫你整理了這一年 ›」；那一年沒有記錄就不出現 */
@Composable
fun YearReviewEntry(vm: MoneyViewModel, year: Int, onOpen: (Int) -> Unit) {
    val d = vm.data
    val has = remember(d, year) { d.bookTxns.any { !it.adjust && it.date.year == year } }
    if (!has) return
    val cute = LocalCute.current
    CuteCard(
        Modifier.fillMaxWidth(),
        color = cute.accent2.copy(alpha = 0.28f),
        onClick = { onOpen(year) },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ReviewMascot(vm, Mood.CHEER, 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("$year 年度回顧", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${reviewName(vm)}幫你整理了這一年 ›", style = MaterialTheme.typography.bodySmall, color = cute.sub)
            }
        }
    }
}

/** 首頁吉祥物旁邊的小泡泡（12/15～1/31，點了或關掉就不再出現）；不在期間或看過了就什麼都不畫 */
@Composable
fun YearReviewBubble(vm: MoneyViewModel, modifier: Modifier = Modifier, onOpen: (Int) -> Unit) {
    val d = vm.data
    val year = remember(d) { d.reviewBubble(LocalDate.now()) } ?: return
    val cute = LocalCute.current
    Row(
        modifier.clip(CircleShape).background(cute.accent2.copy(alpha = 0.30f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clickable { vm.setReviewSeen(year); onOpen(year) }
                .semantics { contentDescription = "打開 $year 年度回顧" }
                .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconGlyph("vec:star", 15.sp)
            Spacer(Modifier.width(6.dp))
            Text("$year 年度回顧 ›", style = MaterialTheme.typography.labelLarge)
        }
        Box(
            Modifier.clip(CircleShape).clickable { vm.setReviewSeen(year) }
                .semantics { contentDescription = "關掉年度回顧泡泡" }
                .padding(horizontal = 10.dp, vertical = 8.dp),
        ) { Text("×", color = cute.sub, style = MaterialTheme.typography.labelLarge) }
    }
}

/** 年度回顧：全螢幕左右滑，一張一個重點，下面的點點是第幾張 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun YearReviewScreen(vm: MoneyViewModel, year: Int, onBack: () -> Unit) {
    val d = vm.data
    val r = remember(d, year) { d.yearReview(year, LocalDate.now()) }
    if (r == null) {
        SubPage("$year 年度回顧", onBack) { EmptyHint(d.prefs.mascot, "$year 年還沒有記錄喔") }
        return
    }
    val pages = r.pages
    val pager = rememberPagerState { pages.size }
    val cute = LocalCute.current
    SubPage("$year 年度回顧", onBack) {
        Column(Modifier.fillMaxSize()) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { i ->
                ReviewPage(vm, r, pages[i], last = i == pages.lastIndex)
            }
            Row(
                Modifier.fillMaxWidth().padding(vertical = 12.dp)
                    .semantics { contentDescription = "第 ${pager.currentPage + 1} 張，共 ${pages.size} 張" },
                horizontalArrangement = Arrangement.Center,
            ) {
                pages.indices.forEach { k ->
                    Box(
                        Modifier.padding(horizontal = 4.dp).size(if (k == pager.currentPage) 9.dp else 7.dp).clip(CircleShape)
                            .background(if (k == pager.currentPage) cute.fill else cute.fill.copy(alpha = 0.28f))
                    )
                }
            }
        }
    }
}

/** 一張：卡片（會被畫成圖片的部分）＋下面的分享按鈕 */
@Composable
private fun ReviewPage(vm: MoneyViewModel, r: YearReview, page: YrPage, last: Boolean) {
    val layer = rememberGraphicsLayer()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val bg = MaterialTheme.colorScheme.background
    fun share() {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { shareReviewImage(ctx, layer, "review_${r.year}_${page.name.lowercase()}.png") }
            busy = false
        }
    }
    // 卡片在畫面中間；字放大、放不下時可以往下捲
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val minH = maxHeight
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = minH).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 畫成圖片的範圍：背景色＋卡片
            Box(
                Modifier.widthIn(max = 480.dp).fillMaxWidth()
                    .drawWithContent {
                        layer.record { this@drawWithContent.drawContent() }
                        drawLayer(layer)
                    }
                    .background(bg).padding(8.dp)
            ) {
                ReviewCard(vm, r, page)
            }
            Spacer(Modifier.height(12.dp))
            if (last) {
                Button(onClick = { share() }, colors = fillButtonColors(), modifier = Modifier.widthIn(min = 220.dp)) {
                    Text("存成圖片分享")
                }
            } else {
                TextButton(onClick = { share() }) { Text("分享這張", color = LocalCute.current.sub) }
            }
        }
    }
}

/** 把畫好的卡片存成 PNG（App 自己的暫存資料夾），用 Android 分享交出去 */
private suspend fun shareReviewImage(ctx: Context, layer: GraphicsLayer, name: String) {
    val bmp = layer.toImageBitmap().asAndroidBitmap()
    val file = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        // 只留這一張，舊的分享圖清掉
        dir.listFiles()?.forEach { it.delete() }
        File(dir, name).also { f -> f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }
    val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri("", uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    ctx.startActivity(Intent.createChooser(send, "分享年度回顧").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
}

/** 卡片本身 */
@Composable
private fun ReviewCard(vm: MoneyViewModel, r: YearReview, page: YrPage) {
    val cute = LocalCute.current
    CuteCard(Modifier.fillMaxWidth(), padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp, vertical = 24.dp)) {
        when (page) {
            YrPage.COUNT -> CountCard(vm, r)
            YrPage.MONEY -> MoneyCard(r)
            YrPage.CATS -> CatsCard(r)
            YrPage.SHOPS -> ShopsCard(r)
            YrPage.OFTEN -> OftenCard(r)
            YrPage.MONTHS -> MonthsReviewCard(r)
            YrPage.GOALS -> GoalsReviewCard(r)
            YrPage.END -> EndCard(vm, r)
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "記帳本・${r.year} 年度回顧", style = MaterialTheme.typography.labelSmall, color = cute.sub,
            modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun CardHead(text: String) {
    Text(text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(14.dp))
}

@Composable
private fun ReviewCenter(text: String, color: Color = LocalCute.current.sub, style: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text, style = style, color = color, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
}

/** 第 1 張：記了幾筆、有記帳的日子、最長連續 */
@Composable
private fun ColumnScope.CountCard(vm: MoneyViewModel, r: YearReview) {
    val cute = LocalCute.current
    Box(Modifier.align(Alignment.CenterHorizontally)) { ReviewMascot(vm, Mood.HAPPY, 96.dp) }
    Spacer(Modifier.height(12.dp))
    ReviewCenter("${r.year} 年，你記了")
    Spacer(Modifier.height(4.dp))
    ReviewCenter("%,d 筆".format(r.count), cute.ink, MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold))
    Spacer(Modifier.height(10.dp))
    ReviewCenter("有記帳的日子 ${r.days} 天")
    Spacer(Modifier.height(4.dp))
    if (r.streak >= 2) ReviewCenter("最長連續記了 ${r.streak} 天！", cute.income)
}

@Composable
private fun MoneyRow(label: String, value: String, color: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = LocalCute.current.sub, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.titleLarge, color = color)
    }
}

/** 第 2 張：一整年收入、支出、存下來；比去年；平均每天 */
@Composable
private fun MoneyCard(r: YearReview) {
    val cute = LocalCute.current
    CardHead(if (r.partial) "${r.year} 年到今天" else "一整年")
    MoneyRow("收入", formatMoney(r.income), cute.income)
    MoneyRow("支出", formatMoney(r.expense), cute.expense)
    MoneyRow(if (r.saved >= 0) "存下來" else "多花了", formatMoney(kotlin.math.abs(r.saved)), if (r.saved >= 0) cute.ink else cute.expense)
    Spacer(Modifier.height(12.dp))
    r.vsPrev?.let { diff ->
        val than = if (r.partial) "比 ${r.year - 1} 年同期" else "比 ${r.year - 1} 年"
        val pct = r.vsPrevPct?.let { p -> "（${if (p > 0) "+" else ""}$p%）" } ?: ""
        when {
            diff < 0 -> Text("${than}少花 ${formatMoney(-diff)}$pct", color = cute.income, style = MaterialTheme.typography.bodyMedium)
            diff > 0 -> Text("${than}多花 ${formatMoney(diff)}$pct", color = cute.expense, style = MaterialTheme.typography.bodyMedium)
            else -> Text("${than}花的一樣多", color = cute.sub, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(6.dp))
    }
    Text("平均每天花 ${formatMoney(r.perDay)}", style = MaterialTheme.typography.bodyMedium)
}

/** 第 3 張：花最多的前三個大分類 */
@Composable
private fun CatsCard(r: YearReview) {
    val cute = LocalCute.current
    CardHead("錢都花到哪裡去了")
    val max = r.topCats.maxOf { it.amount }.coerceAtLeast(1L)
    r.topCats.forEachIndexed { i, c ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            CatBubble(c.emoji, c.color, 30.dp)
            Spacer(Modifier.width(8.dp))
            Text("${i + 1}. ${c.name}", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text(formatMoney(c.amount), style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(6.dp))
        ReviewBar(c.amount.toFloat() / max)
        if (i < r.topCats.lastIndex) Spacer(Modifier.height(14.dp))
    }
    if (r.expense > 0 && r.topCats.isNotEmpty()) {
        Spacer(Modifier.height(14.dp))
        val top = Math.round(r.topCats.first().amount * 100.0 / r.expense)
        Text("「${r.topCats.first().name}」佔了全年支出的 $top%", style = MaterialTheme.typography.bodySmall, color = cute.sub)
    }
}

@Composable
private fun ReviewBar(frac: Float) {
    val cute = LocalCute.current
    Box(Modifier.fillMaxWidth().height(10.dp).clip(CircleShape).background(cute.fill.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).height(10.dp).clip(CircleShape).background(cute.fill))
    }
}

/** 第 4 張：最常去的店（只算有填店名的） */
@Composable
private fun ShopsCard(r: YearReview) {
    val cute = LocalCute.current
    val s = r.shops.first()
    CardHead("最常去的店")
    Row(verticalAlignment = Alignment.Bottom) {
        Text(s.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.dp))
        Text("去了 ${s.count} 次", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(8.dp))
    Text("一共 ${formatMoney(s.total)}，平均一次 ${formatMoney(s.avg)}", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
    r.shops.getOrNull(1)?.let {
        Spacer(Modifier.height(14.dp))
        Text("第二名 ${it.name} ${it.count} 次", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
    }
}

/** 第 4 張（都沒有店名時）：最常記的分類 */
@Composable
private fun OftenCard(r: YearReview) {
    val cute = LocalCute.current
    val o = r.often ?: return
    CardHead("最常記的分類")
    Row(verticalAlignment = Alignment.CenterVertically) {
        CatBubble(o.emoji, o.color, 40.dp)
        Spacer(Modifier.width(10.dp))
        Text(o.name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(10.dp))
        Text("記了 ${o.count} 次", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
    Spacer(Modifier.height(8.dp))
    Text("一共 ${formatMoney(o.total)}，平均一次 ${formatMoney(if (o.count == 0) 0L else o.total / o.count)}", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
    Spacer(Modifier.height(14.dp))
    Text("記帳時填上店家，明年就能看最常去哪家店喔", style = MaterialTheme.typography.bodySmall, color = cute.sub)
}

/** 第 5 張：最省的月份、花最多的月份、單筆最大 */
@Composable
private fun MonthsReviewCard(r: YearReview) {
    val cute = LocalCute.current
    val c = r.cheapest
    if (c != null) {
        CardHead("最省的月份")
        Text("${c.month} 月：只花了 ${formatMoney(c.spent)}", style = MaterialTheme.typography.titleMedium, color = cute.income)
        Spacer(Modifier.height(12.dp))
    } else CardHead("花最多的月份")
    r.priciest?.let { p ->
        Text(
            (if (c != null) "花最多：" else "") + "${p.month} 月 ${formatMoney(p.spent)}" + if (p.note.isNotEmpty()) "（${p.note}）" else "",
            style = if (c != null) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
            color = if (c != null) cute.sub else cute.ink,
        )
        Spacer(Modifier.height(10.dp))
    }
    r.biggest?.let { b ->
        val dd = LocalDate.ofEpochDay(b.day)
        Text("單筆最大：${dd.monthValue}/${dd.dayOfMonth} ${b.name} ${formatMoney(b.amount)}", style = MaterialTheme.typography.bodyMedium, color = cute.sub)
    }
}

/** 第 6 張：存錢目標（這一年有存進去的） */
@Composable
private fun GoalsReviewCard(r: YearReview) {
    val cute = LocalCute.current
    CardHead("存錢目標")
    Text("今年存進目標 ${formatMoney(r.goalSaved)}", style = MaterialTheme.typography.titleMedium, color = cute.income)
    if (r.goalsReached.isNotEmpty()) {
        Spacer(Modifier.height(4.dp))
        Text("達成了：${r.goalsReached.joinToString("、")}！", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
    r.goals.take(4).forEach { g ->
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            CatBubble(g.emoji, g.color, 30.dp)
            Spacer(Modifier.width(8.dp))
            Text(g.name + if (g.reachedInYear) "（達成）" else "", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("${if (g.savedInYear >= 0) "+" else "−"}${formatMoney(kotlin.math.abs(g.savedInYear))}", style = MaterialTheme.typography.titleSmall)
        }
        Spacer(Modifier.height(6.dp))
        ReviewBar(g.frac)
    }
}

/** 最後一張：吉祥物結語 */
@Composable
private fun EndCard(vm: MoneyViewModel, r: YearReview) {
    val cute = LocalCute.current
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        ReviewMascot(vm, if (r.happy) Mood.CHEER else Mood.NORMAL, 100.dp)
        Spacer(Modifier.height(12.dp))
        Text("${r.year} 辛苦了！", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(r.closing(), style = MaterialTheme.typography.bodyLarge, color = cute.ink, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text("—— ${reviewName(vm)}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
    }
}
