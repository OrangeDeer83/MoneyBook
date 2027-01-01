package tw.moneybook.app.ui

import tw.moneybook.app.reviewBubble
import tw.moneybook.app.budgetTotal
import tw.moneybook.app.budgetCarry
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.shopNote
import tw.moneybook.app.instText
import tw.moneybook.app.isOutOfBudget
import tw.moneybook.app.refundLabel
import tw.moneybook.app.budgetSpent
import tw.moneybook.app.outOfBudgetSpent
import tw.moneybook.app.preorderReserved
import tw.moneybook.app.preordersDue
import tw.moneybook.app.estDue
import tw.moneybook.app.isTestEst
import tw.moneybook.app.preorderReservedNames
import tw.moneybook.app.AppData
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.flowFor
import tw.moneybook.app.formatFx
import tw.moneybook.app.fmt
import tw.moneybook.app.fxNote
import tw.moneybook.app.fxPendingList
import tw.moneybook.app.debtGroups
import tw.moneybook.app.isFxSpend
import tw.moneybook.app.isDebt
import tw.moneybook.app.debtRemainingTwd
import tw.moneybook.app.debtCurrency
import tw.moneybook.app.debtTotal
import tw.moneybook.app.effective
import tw.moneybook.app.totalUnits
import tw.moneybook.app.isForeign
import tw.moneybook.app.TxType
import tw.moneybook.app.ReimbPay
import tw.moneybook.app.Account
import tw.moneybook.app.Txn
import tw.moneybook.app.expenseSum
import tw.moneybook.app.billMonthFor
import tw.moneybook.app.subsDue
import tw.moneybook.app.subsShownInPend
import tw.moneybook.app.pendWaiting
import tw.moneybook.app.formatMoney
import tw.moneybook.app.formatShort
import tw.moneybook.app.inMonth
import tw.moneybook.app.incomeSum
import tw.moneybook.app.pendingReimb
import java.time.LocalDate
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt

// ───────────────────────── 共用：報銷收款也列在明細裡 ─────────────────────────

/** 欠款還款在 ReimbRecv.idx 的起始編號（和 [tw.moneybook.app.AppData.runningBalances] 的順序一致：報銷收款在前，欠款還款接在後面） */
const val DEBT_IDX = 499

/**
 * 明細裡的一筆報銷收款或欠款還款：t 是原本那筆支出，pay 是這次收到（或還出去）的款，
 * idx 是這筆支出所有收款裡的第幾筆；debt＝true 是欠款的還款（idx 從 [DEBT_IDX] 起算），錢是從帳戶出去的
 */
data class ReimbRecv(val t: Txn, val who: String, val pay: ReimbPay, val idx: Int, val debt: Boolean = false) {
    /** 在 runningBalances 裡的 key */
    val runKey: String get() = if (debt) "d${t.id}_${idx - DEBT_IDX}" else "p${t.id}_$idx"

    /** 是哪一次收款／還款（同一次的在明細裡合併成一列，見 payGroupKey） */
    val groupKey: String get() = tw.moneybook.app.payGroupKey(t.bookId, who, debt, pay.day, pay.time, pay.accountId, pay.offsetId)

    /** 排序用的先後：接在它那筆記錄後面，和算餘額的順序一致 */
    val order: Long get() = t.id * 1000 + 1 + idx

    /** 讓帳戶 a 的餘額增加多少（欠款還款是負的） */
    fun signedFlow(a: Account): Long = if (debt) -pay.flowFor(a) else pay.flowFor(a)
}

/** 分帳結清實際轉的一筆錢（第 k 筆）：明細、帳戶明細各自一列 */
class SettleLine(val s: tw.moneybook.app.Settle, val k: Int) {
    val move: tw.moneybook.app.SettleMove get() = s.moves[k]
    /** 在 runningBalances 裡的 key */
    val runKey: String get() = "s${s.id}_$k"
}

/** 某個帳本（或所有帳本）的分帳結清，每一筆實際轉的錢一列 */
fun AppData.settleLines(bookId: Long? = null): List<SettleLine> =
    settles.filter { bookId == null || it.bookId == bookId }.flatMap { s -> s.moves.indices.map { SettleLine(s, it) } }

/** 點明細裡的收款／還款：打開那個人的紀錄、展開那一次；點分帳結清：看那次結清了什麼（MoneyApp 提供） */
val LocalGoRecs = androidx.compose.runtime.compositionLocalOf<(ReimbRecv) -> Unit> { {} }
val LocalGoSettle = androidx.compose.runtime.compositionLocalOf<(tw.moneybook.app.Settle) -> Unit> { {} }

/** 明細列表的一列：一般記錄、一次報銷收款／還款（recvs：這一次的每一筆，排在最後面的在前），或分帳結清的一筆錢 */
class LedgerEntry(val txn: Txn?, val recvs: List<ReimbRecv> = emptyList(), val settle: SettleLine? = null) {
    /** 這一次裡排在最後面的那一筆：這一列的位置、做完之後的餘額都看它 */
    val recv: ReimbRecv? get() = recvs.firstOrNull()
    val day: Long get() = txn?.day ?: recv?.pay?.day ?: settle!!.s.day
    val time: Int get() = txn?.time ?: recv?.pay?.time ?: settle!!.s.time

    /** 排序用的時間：報銷收款、分帳結清沒有時間的當成當天最後（1440），和算餘額的順序一致 */
    val sortTime: Int get() = txn?.time ?: (recv?.pay?.time ?: settle!!.s.time).let { if (it >= 0) it else 1440 }

    /** 排序用的先後：一般記錄是 id×1000，收款接在它那筆記錄後面（依收款順序），分帳結清用它的 id，和算餘額的順序一致 */
    val sortOrder: Long get() = txn?.let { it.id * 1000 } ?: recv?.order ?: (settle!!.s.id * 1000 + settle.k)

    /** 列表用的 key：一般記錄用 id，收款用「r 原記錄 id _ 第幾筆」，分帳結清用「s 結清 id _ 第幾筆」 */
    val key: Any get() = txn?.id ?: recv?.let { "r${it.t.id}_${it.idx}" } ?: "s${settle!!.s.id}_${settle.k}"
}

/** 這些記錄底下所有的報銷收款（分帳結清的不列：它另外照實際轉的錢列，見 settleLines） */
fun reimbRecvsOf(txns: List<Txn>, settleIds: Set<Long> = emptySet()): List<ReimbRecv> = txns.flatMap { t ->
    t.items.flatMap { i -> i.pays.map { pay -> i.who to pay } }.mapIndexed { idx, (who, pay) -> ReimbRecv(t, who, pay, idx) }
        .filter { it.pay.offsetId !in settleIds } +
        t.debtItems.flatMap { i -> i.pays.map { i.who to it } }
            .mapIndexed { k, (who, p) -> ReimbRecv(t, who, ReimbPay(p.day, p.accountId, p.amount, p.time, p.fxAmount, p.offsetId), DEBT_IDX + k, debt = true) }
            // 互相抵銷只列一次（報銷那一邊），欠款那一邊不重複列
            .filter { it.pay.offsetId == 0L }
}

/** 分帳結清的一筆錢（點了看這次結清了什麼）：「分帳結清・收 Bob」，第二行寫一起結清了幾筆，金額是實際收到（＋）或付出（－）的錢 */
@Composable
fun SettleLineRow(d: AppData, line: SettleLine, showAcc: Boolean, balance: String? = null, balanceNegative: Boolean = false, tappable: Boolean = true) {
    val cute = LocalCute.current
    val go = LocalGoSettle.current
    val mv = line.move
    val acc = mv.accountId?.let { d.accMap[it] }
    val n = d.txns.sumOf { t -> t.items.count { i -> i.pays.any { it.offsetId == line.s.id } } + t.debtItems.count { i -> i.pays.any { it.offsetId == line.s.id } } }
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card).clickable(enabled = tappable) { go(line.s) }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CatBubble("img:acc_receipt", 2, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("分帳結清・" + (if (mv.receive) "收 " else "付給 ") + mv.who.ifBlank { "對方" }, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("一起結清 $n 筆報銷／欠款", style = MaterialTheme.typography.bodySmall, color = cute.sub, maxLines = 1)
            if (showAcc && acc != null) {
                Row(Modifier.padding(top = 3.dp)) { TxnChip(acc.name) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text((if (mv.receive) "+" else "-") + formatMoney(mv.amount), color = if (mv.receive) cute.income else cute.expense, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (balance != null) {
                Text(balance, style = MaterialTheme.typography.labelSmall, color = if (balanceNegative) cute.expense else cute.sub, maxLines = 1)
            }
        }
    }
}

/** 報銷結案時少收的金額（不追了的部分） */
private fun reimbShort(t: Txn): Long = t.items.filter { it.closed }.sumOf { (it.amount - it.received).coerceAtLeast(0L) }

/** 名單的簡短寫法：一個人寫名字；多人時名字加起來不超過 8 個字就全列（A、B），太長就寫「3 人」 */
private fun namesLabel(names: List<String>): String {
    val list = names.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    val joined = list.joinToString("、")
    return if (list.size <= 1 || joined.length <= 8) joined else "${list.size} 人"
}

/**
 * 欠款那一行小字（明細列）：還沒還時寫「我付 $100（現金）・欠 A、B 共 $200」；還了一部分寫「總欠・已還・還剩」；
 * 結清寫「欠 誰 $x・已還 $y」（多付、免掉時寫「實際還」）；同時有報銷再接「報銷 C、D 共 $300」。
 */
fun debtInfo(d: AppData, t: Txn): String {
    val items = t.debtItems
    val cur = t.debtCurrency
    val names = items.map { it.who }
    val many = names.map { it.trim() }.distinct().size > 1
    val who = namesLabel(names)
    val owe = if (cur.isNotEmpty()) formatFx(items.sumOf { it.totalUnits }, cur) else formatMoney(t.debtTotal)
    val back = items.sumOf { it.pays.sumOf { p -> p.amount } }
    val parts = ArrayList<String>()
    when {
        items.all { it.done } -> {
            parts.add("欠 $who ${if (many) "共 " else ""}$owe")
            parts.add((if (items.sumOf { it.effective } == t.debtTotal) "已還 " else "實際還 ") + formatMoney(back))
        }
        items.any { it.pays.isNotEmpty() } -> {
            parts.add("總欠 $owe")
            parts.add("已還 ${formatMoney(back)}")
            parts.add("還剩 ${formatMoney(t.debtRemainingTwd)}")
        }
        else -> {
            val acc = t.accountId?.let { d.accMap[it] }
            parts.add("我付 ${formatMoney(t.debtSelf)}" + (acc?.let { "（${it.name}）" } ?: ""))
            parts.add("欠 $who ${if (many) "共 " else ""}$owe")
        }
    }
    if (t.items.isNotEmpty()) {
        val rNames = t.items.map { it.who }
        val rMany = rNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().size > 1
        val rWho = namesLabel(rNames)
        parts.add("報銷" + (if (rWho.isNotEmpty()) " $rWho" else "") + " " + (if (rMany) "共 " else "") + formatMoney(t.items.sumOf { it.amount }))
    }
    return parts.joinToString("・")
}

/** 欠款對象的簡短寫法：一個人寫名字；多人時名字加起來不超過 8 個字就全列（A、B），太長就寫「3 人」 */
fun debtWhoLabel(t: Txn): String {
    val names = t.debtItems.map { it.who.trim() }.distinct()
    val joined = names.joinToString("、")
    return if (names.size <= 1 || joined.length <= 8) joined else "${names.size} 人"
}

/**
 * 一般記錄和報銷收款合在一起，由新到舊排。排序規則要和 [AppData.runningBalances]（算每一筆做完之後的餘額）
 * 剛好相反，這樣同一天裡由下往上讀，餘額才會一筆一筆加上去，最上面那筆是當天最後的餘額：
 * 日期 → 時間（一般記錄沒有時間的排最前面；報銷收款沒有時間的排當天最後）→ 記錄編號（收款接在它那筆記錄後面、依收款順序）。
 * 同一次收款／還款的幾筆合併成一列（使用者 12/26，草圖 ci-out/records.png ④）。
 */
fun ledgerEntries(txns: List<Txn>, recvs: List<ReimbRecv>, settles: List<SettleLine> = emptyList()): List<LedgerEntry> =
    (txns.map { LedgerEntry(it) } + recvs.groupBy { it.groupKey }.values.map { g -> LedgerEntry(null, g.sortedByDescending { it.order }) } + settles.map { LedgerEntry(null, settle = it) })
        .sortedWith(
            compareByDescending<LedgerEntry> { it.day }
                .thenByDescending { it.sortTime }
                .thenByDescending { it.sortOrder },
        )

/**
 * 一次收款／還款／抵銷的一列（和一般明細一樣大，不能左滑）：「收款・對象」，第二行寫是哪幾筆（只有一筆時寫分類路徑和備註），
 * 金額是這一次的合計；點了打開那個人的紀錄、展開這一次。showAcc：顯示收進哪個帳戶；balance：帳戶明細裡這一次之後的餘額。
 */
@Composable
fun ReimbRecvRow(d: AppData, rs: List<ReimbRecv>, showAcc: Boolean, amount: String, balance: String? = null, balanceNegative: Boolean = false, tappable: Boolean = true) {
    val cute = LocalCute.current
    val go = LocalGoRecs.current
    val r = rs.first()
    val acc = r.pay.accountId?.let { d.accMap[it] }
    val note = r.t.note.trim().lineSequence().firstOrNull()?.trim().orEmpty()
    val bills = rs.map { it.t }.distinctBy { it.id }.sortedWith(compareBy({ it.day }, { it.id }))
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card).clickable(enabled = tappable) { go(r) }.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CatBubble("img:acc_receipt", 2, 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            val off = r.pay.offsetId != 0L
            Text((if (off) "互相抵銷" else if (r.debt) "還款" else "收款") + if (r.who.isNotBlank()) "・${r.who}" else "", style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (bills.size > 1) "${bills.size} 筆：" + bills.joinToString("、") { billNote(it).ifEmpty { catPath(d, it) } }
                else listOf(catPath(d, r.t), note).filter { it.isNotEmpty() }.joinToString("・"),
                style = MaterialTheme.typography.bodySmall, color = cute.sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            if (showAcc && acc != null) {
                Row(Modifier.padding(top = 3.dp)) { TxnChip(acc.name) }
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            // 互相抵銷沒有動帳戶：不寫正負號、用灰色
            if (r.pay.offsetId != 0L) Text(amount, color = cute.sub, fontWeight = FontWeight.SemiBold, maxLines = 1)
            else Text((if (r.debt) "-" else "+") + amount, color = if (r.debt) cute.expense else cute.income, fontWeight = FontWeight.SemiBold, maxLines = 1)
            if (balance != null) {
                Text(balance, style = MaterialTheme.typography.labelSmall, color = if (balanceNegative) cute.expense else cute.sub, maxLines = 1)
            }
        }
    }
}

// ───────────────────────── 共用：一筆記錄 ─────────────────────────

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun TxnRow(d: AppData, t: Txn, signedFor: Long? = null, balance: Long? = null, highlight: Boolean = false, onClick: () -> Unit) {
    val cute = LocalCute.current
    val cat = t.categoryId?.let { d.catMap[it] }
    val acc = t.accountId?.let { d.accMap[it] }
    val title: androidx.compose.ui.text.AnnotatedString
    val emoji: String
    val color: Int
    // 帳戶、分期、入帳月份和標籤一樣用小膠囊；第二行只放備註（外幣備註接在後面）；手續費、優惠放在金額上面
    val chips = ArrayList<String>()
    val fees = ArrayList<String>()
    // 在某個帳戶的明細裡（signedFor 有值）已經知道是哪個帳戶，不用再標帳戶
    // 有欠款的那一筆：帳戶寫在分配那行小字裡，不另外用膠囊
    val showAcc = acc != null && d.accounts.size > 1 && signedFor == null && !t.isDebt
    if (t.adjust) {
        // 用投資帳戶裡的現金買賣股票（備註寫買賣什麼）
        val tr = d.tradeByTxn[t.id]
        title = androidx.compose.ui.text.AnnotatedString(if (tr == null) "餘額調整" else if (tr.buy) "買進股票" else "賣出股票")
        emoji = if (tr == null) "img:ui_ledger" else "img:extra_gold"
        color = 5
        if (showAcc) chips.add(acc!!.name)
    } else if (t.type == TxType.TRANSFER) {
        title = androidx.compose.ui.text.AnnotatedString("轉帳")
        emoji = "img:ui_transfer"
        color = 5
        val to = t.toAccountId?.let { d.accMap[it] }
        chips.add("${acc?.name ?: "?"} → ${to?.name ?: "?"}")
    } else {
        // 標題一律從大分類開始：「餐飲」或「餐飲 › 午餐」，不會一筆顯示大分類、一筆顯示子分類
        val parent = cat?.parentId?.let { d.catMap[it] }
        title = if (cat != null && parent != null) androidx.compose.ui.text.buildAnnotatedString {
            append(parent.name)
            withStyle(androidx.compose.ui.text.SpanStyle(color = cute.sub)) { append(" › ${cat.name}") }
        } else androidx.compose.ui.text.AnnotatedString(cat?.name ?: "未分類")
        emoji = cat?.emoji ?: "img:cat_box"
        color = cat?.color ?: 8
        if (showAcc) chips.add(acc!!.name)
    }
    if (t.instTotal > 1) chips.add(t.instText())
    // 信用卡手動指定了入帳月份（和消費日期自動算的不同）才標出來
    if (acc != null && acc.type == tw.moneybook.app.AccountType.CARD && acc.statementDay in 1..31) {
        val eff = t.billMonthFor(acc)
        val auto = tw.moneybook.app.autoBillMonth(acc.statementDay, t.date)
        if (eff != null && eff != auto) chips.add("入帳 ${eff.monthValue} 月")
    }
    if (t.fee > 0) fees.add("手續費 ${formatMoney(t.fee)}")
    if (t.discount > 0) fees.add("優惠 -${formatMoney(t.discount)}")
    // 外幣：在外幣帳戶的明細裡主金額是外幣、備註放台幣；其他地方主金額是台幣、備註放外幣
    val signedAcc = signedFor?.let { d.accMap[it] }
    val inForeign = signedAcc?.isForeign == true
    val notes = ArrayList<String>()
    // 店家・備註
    t.shopNote().takeIf { it.isNotEmpty() }?.let { notes.add(it) }
    d.fxNote(t, inForeign)?.let { notes.add(it) }
    // 欠款：列裡多一行寫分配（我付多少、欠誰多少…），帳戶明細不顯示
    val info: String? = if (t.isDebt && signedFor == null) debtInfo(d, t) else null
    // 首頁／日曆／搜尋：粗體是實際支出（總額 − 報銷），灰色小字是總額（兩者不一樣時才有）
    val actualMode = signedFor == null && t.type == TxType.EXPENSE && !t.adjust
    // 帳戶明細：粗體是這個帳戶動了多少，實際支出不一樣時寫在小字
    if (signedAcc != null && !inForeign && t.type == TxType.EXPENSE && !t.adjust) {
        val flow = kotlin.math.abs(t.flowFor(signedAcc))
        if (t.spent != flow) notes.add(0, "實際支出 ${formatMoney(t.spent)}")
    }

    // 高亮：剛出現時深一點（淺色 50%、深色 45%），約 1 秒後定格（淺色 30%、深色 24%）
    val hlAnim = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(highlight) {
        if (highlight) {
            hlAnim.snapTo(if (cute.dark) 0.45f else 0.50f)
            hlAnim.animateTo(if (cute.dark) 0.24f else 0.30f, tween(1000))
        } else hlAnim.snapTo(0f)
    }
    val hlAlpha = hlAnim.value
    // 標題列的狀態標籤（待請款、欠款、報銷）：完整寫法和放不下時的短寫法（拿掉金額，金額在下面那行小字或右邊都看得到）
    val tags = ArrayList<StatusTag>()
    // 預算外（分類預設或這筆自己設的）：實心的小標籤，和其他狀態分得出來
    if (!t.adjust && t.type == TxType.EXPENSE && d.isOutOfBudget(t)) tags.add(StatusTag("預算外", "預算外", cute.onOut, cute.out))
    // 退款：退的是哪一筆（統計從那筆的分類扣掉）；沒選的寫「不算收入」
    if (t.type == TxType.INCOME && t.noIncome && !t.adjust) {
        val o = if (t.refundOf != 0L) d.txnMap[t.refundOf] else null
        tags.add(StatusTag(o?.let { "退 ${d.refundLabel(it)}" } ?: "不算收入", if (o != null) "退款" else "不算收入", cute.income, cute.income.copy(alpha = 0.14f)))
    }
    if (t.fxPending && t.isFxSpend) {
        // 外幣刷卡還沒請款：金額是預估的
        tags.add(StatusTag("待請款", "待請款", cute.ink, cute.accent2.copy(alpha = 0.4f)))
    }
    // 預先授權記的：金額是預估的，還沒請款
    if (t.est) tags.add(StatusTag("預估", "預估", cute.ink, cute.accent2.copy(alpha = 0.4f)))
    if (t.isDebt) {
        // 欠款：還沒付、還了一部分（剩多少）、已還清
        val open = t.debtItems.any { !it.done }
        val who = debtWhoLabel(t)
        // 結清時多付（多還了）或被免掉的差額
        val diff = t.debtItems.sumOf { it.effective } - t.debtTotal
        val col = if (open) cute.expense else cute.income
        tags.add(
            StatusTag(
                when {
                    !open -> "已還清・$who" + when {
                        diff > 0L -> " 多付 ${formatMoney(diff)}"
                        diff < 0L -> " 免 ${formatMoney(-diff)}"
                        else -> ""
                    }
                    t.debtItems.all { it.pays.isEmpty() } -> if (t.debtSelf > 0L) "欠 $who ${formatMoney(t.debtTotal)}" else "還沒付・欠 $who"
                    else -> "欠 $who 還剩 ${formatMoney(t.debtRemainingTwd)}"
                },
                if (open) "欠 $who" else "已還清",
                col, col.copy(alpha = 0.14f),
            )
        )
    }
    if (t.reimb != 0) {
        val col = if (t.reimb == 1) cute.expense else cute.income
        tags.add(
            StatusTag(
                (if (t.reimb == 1) "待報銷" else "已報銷") + when {
                    t.reimb == 1 && t.reimbOutstanding < t.reimbAmount -> " 剩${formatMoney(t.reimbOutstanding)}"
                    // 結案時收得比較多（回饋算收入）或比較少（不追了）
                    t.reimb == 2 && t.reimbGain > 0L -> " ${formatMoney(t.reimbAmount)}・回饋 +${formatMoney(t.reimbGain)}"
                    t.reimb == 2 && reimbShort(t) > 0L -> " ${formatMoney(t.reimbAmount)}・少收 ${formatMoney(reimbShort(t))}"
                    t.reimbAmount < t.paid -> " ${formatMoney(t.reimbAmount)}"
                    // 待報銷：全額也標出金額；已報銷全額不另外標
                    t.reimb == 1 -> " ${formatMoney(t.reimbAmount)}"
                    else -> ""
                },
                if (t.reimb == 1) "待報銷" else "已報銷",
                col, col.copy(alpha = 0.14f),
            )
        )
    }
    val (sign, c) = when {
        t.type == TxType.EXPENSE -> "-" to cute.expense
        t.type == TxType.INCOME -> "+" to cute.income
        signedFor != null && t.toAccountId == signedFor -> "+" to cute.income
        signedFor != null && t.accountId == signedFor -> "-" to cute.expense
        else -> "" to cute.sub
    }
    val shown = when {
        inForeign && signedAcc != null -> kotlin.math.abs(t.flowFor(signedAcc))
        t.type == TxType.TRANSFER && signedFor != null && t.accountId == signedFor -> t.amount + t.fee
        // 帳戶明細：這個帳戶實際扣了多少（有欠款時只有自己付的那一份）
        signedAcc != null && t.type == TxType.EXPENSE -> kotlin.math.abs(t.flowFor(signedAcc))
        actualMode -> t.spent
        else -> t.paid
    }
    val shownText = if (inForeign && signedAcc != null) formatFx(shown, signedAcc.currency) else formatMoney(shown)
    val gray = if (actualMode && t.recorded != shown) formatMoney(t.recorded).removePrefix(tw.moneybook.app.Money.twd) else null
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val typo = MaterialTheme.typography
    // 標題至少要留得下大分類（後面接「 …」）
    val titleHead = title.text.substringBefore(" ›")
    androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 依這一列實際的寬度決定排法：0＝標籤寫完整；1＝標籤拿掉金額、灰色總額移到金額下面；2＝標籤移到下一行
        val level = with(density) {
            fun w(s: String, style: androidx.compose.ui.text.TextStyle): Float = measurer.measure(s, style, maxLines = 1).size.width.toFloat()
            fun tagW(s: String): Float = w(s, typo.labelSmall) + 12.dp.toPx() + 6.dp.toPx()
            // 列寬扣掉左右留白、圖示（40）、圖示後的間距（12）、金額前的間距（8）
            val inner = (maxWidth - (if (highlight) 22.dp else 12.dp) - 12.dp - 60.dp).toPx()
            // 大分類名稱很長時最多保留標題區的 45%，其餘照舊用「…」截掉，不然標籤永遠被推到下一行
            val titleNeed = minOf(w(titleHead, typo.bodyLarge), inner * 0.45f) + 28.dp.toPx()
            val amountW = w(sign + shownText, typo.bodyLarge.copy(fontWeight = FontWeight.SemiBold))
            val feesW = if (fees.isEmpty()) 0f else w(fees.joinToString("・"), typo.labelSmall)
            val right0 = maxOf(amountW + (gray?.let { w(it, typo.bodyMedium) + 8.dp.toPx() } ?: 0f), feesW)
            val right1 = maxOf(amountW, gray?.let { w("總額 $it", typo.labelSmall) } ?: 0f, feesW)
            when {
                titleNeed + tags.map { tagW(it.full) }.sum() <= inner - right0 -> 0
                tags.isEmpty() || titleNeed + tags.map { tagW(it.short) }.sum() <= inner - right1 -> 1
                else -> 2
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(cute.card)
                // 剛記好（或剛改好）的那一筆：主色的底色、外框，左邊一條粗色條；剛出現時比較深，約 1 秒後淡成定格的樣子
                // （用主色不用輔助色：輔助色和卡片、背景太接近，會融進去；深色模式的主色是淺色，疊上去整張會變亮）
                .then(
                    if (highlight) {
                        val hl = MaterialTheme.colorScheme.primary
                        Modifier
                            .background(hl.copy(alpha = hlAlpha))
                            // 外框細一點、淡一點；色條離外框一段距離，兩者才分得出來
                            .border(2.dp, hl.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
                            .drawBehind {
                                drawRoundRect(
                                    color = hl,
                                    topLeft = Offset(11.dp.toPx(), 12.dp.toPx()),
                                    size = androidx.compose.ui.geometry.Size(5.dp.toPx(), size.height - 24.dp.toPx()),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.5.dp.toPx()),
                                )
                            }
                    } else Modifier
                )
                // 寬版記一筆面板正在改這一筆：主色外框（使用者 12/13，草圖 ci-out/land_edit_anim.png ②）
                .then(
                    if (!highlight && LocalEditingId.current == t.id) {
                        Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(20.dp)).semantics { stateDescription = "正在修改" }
                    } else Modifier
                )
                .clickable(onClick = onClick)
                // 高亮時左邊要放色條，內容往右讓一點
                .padding(start = if (highlight) 22.dp else 12.dp, end = 12.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CatBubble(emoji, color, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (level < 2) tags.forEach { StatusTagText(it, level == 0) }
                }
                if (notes.isNotEmpty()) {
                    Text(
                        notes.joinToString("・"),
                        style = MaterialTheme.typography.bodySmall,
                        color = cute.sub,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (info != null) {
                    Text(info, style = MaterialTheme.typography.bodySmall, color = cute.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                // 窄到標題列放不下：狀態標籤（短寫法）移到這裡，一排放不下再換行
                if (level == 2) {
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.padding(top = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) { tags.forEach { StatusTagText(it, false, Modifier) } }
                }
                if (chips.isNotEmpty() || t.tags.isNotEmpty()) {
                    Row(Modifier.padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        // 第一個膠囊（通常是帳戶，名字可能很長）可以縮短，後面的照原樣
                        chips.forEachIndexed { i, text -> TxnChip(text, if (i == 0) Modifier.weight(1f, fill = false) else Modifier) }
                        t.tags.take(3).forEach { tag -> TxnChip("#$tag") }
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            // 金額下面小字：這一筆做完之後這個帳戶的餘額（只有帳戶明細會帶 balance），和左邊的標題／備註一大一小
            Column(horizontalAlignment = Alignment.End) {
                if (fees.isNotEmpty()) {
                    Text(fees.joinToString("・"), style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (gray != null && level == 0) {
                        Text(gray, color = cute.sub.copy(alpha = 0.7f), style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Spacer(Modifier.width(8.dp))
                    }
                    // 實際支出是 0（全額報銷）也照寫，顏色淡一點
                    Text(sign + shownText, color = if (actualMode && shown == 0L) c.copy(alpha = 0.5f) else c, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
                // 放不下時灰色總額移到粗體金額下面
                if (gray != null && level > 0) Text("總額 $gray", style = MaterialTheme.typography.labelSmall, color = cute.sub.copy(alpha = 0.8f), maxLines = 1)
                if ((t.fxPending && t.isFxSpend) || (t.isFxSpend && t.debtItems.any { !it.done })) Text("預估", style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 1)
                if (balance != null) {
                    Text(
                        "餘額 ${signedAcc?.fmt(balance) ?: formatMoney(balance)}", style = MaterialTheme.typography.labelSmall,
                        color = if (balance < 0) cute.expense else cute.sub, maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 明細列標題旁的狀態標籤：完整寫法、放不下時的短寫法、文字色、底色 */
private class StatusTag(val full: String, val short: String, val fg: Color, val bg: Color)

@Composable
private fun StatusTagText(tag: StatusTag, full: Boolean, modifier: Modifier = Modifier.padding(start = 6.dp)) {
    Text(
        if (full) tag.full else tag.short,
        style = MaterialTheme.typography.labelSmall,
        color = tag.fg,
        maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(CircleShape).background(tag.bg).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

/** 明細列的小膠囊（帳戶、分期、入帳月份、標籤共用） */
@Composable
private fun TxnChip(text: String, modifier: Modifier = Modifier) {
    val cute = LocalCute.current
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.clip(CircleShape).background(cute.soft).padding(horizontal = 6.dp, vertical = 1.dp),
    )
}

@Composable
fun DayHeader(day: Long, list: List<Txn>) {
    val cute = LocalCute.current
    val exp = list.expenseSum()
    val inc = list.incomeSum()
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(dayLabel(day), style = MaterialTheme.typography.labelLarge, color = cute.sub, modifier = Modifier.weight(1f))
        if (inc > 0) Text("收 ${formatMoney(inc)}  ", style = MaterialTheme.typography.labelMedium, color = cute.income)
        if (exp > 0) Text("支 ${formatMoney(exp)}", style = MaterialTheme.typography.labelMedium, color = cute.sub)
    }
}

/** 明細與日曆共用的切換鈕：目前是明細就顯示日曆圖示，點一下切過去；反之亦然 */
@Composable
fun ViewToggle(vm: MoneyViewModel) {
    val cute = LocalCute.current
    val cal = vm.homeCalendar
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(cute.card).clickable { vm.homeCalendar = !cal },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (cal) AppIcons.ListAlt else AppIcons.Calendar,
            contentDescription = if (cal) "切換成明細列表" else "切換成日曆",
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

// ───────────────────────── 首頁（明細） ─────────────────────────

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    vm: MoneyViewModel,
    onEdit: (Long) -> Unit,
    onManageBooks: () -> Unit,
    onReimb: () -> Unit,
    onFxPending: () -> Unit = {},
    onDebt: () -> Unit = {},
    /** 預算排行「看明細」：打開統計下鑽頁（vm.drill 已經設好） */
    onDrill: () -> Unit = {},
    /** 刷卡待確認按「改一下」；試刷填了實際金額按「下一步」時第二個是那個金額 */
    onEditPend: (Long, Long?) -> Unit = { _, _ -> },
    /** 打開某一頁：「買好了嗎」卡片 po-buy:<id> 買了、po-later:<id> 延後；預算卡 po-month:<月>、budgetroll（預算怎麼來的） */
    onPreorder: (String) -> Unit = {},
) {
    val d = vm.data
    val cute = LocalCute.current
    val month = vm.month
    val list = d.bookTxns.inMonth(month)
    val income = list.incomeSum()
    val expense = list.expenseSum()
    val book = d.currentBook
    val mascot = d.prefs.mascot
    var showBooks by remember { mutableStateOf(false) }
    var showBudget by remember { mutableStateOf(false) }
    // 點預算卡：這個月錢花在哪（見 BudgetRank.kt）；rankBudget＝從排行點了改預算（排行先收起來，存好再回來）
    var showRank by remember { mutableStateOf(false) }
    // 自組小工具點預算的區塊進來：打開「錢花在哪」
    LaunchedEffect(vm.rankAsk) {
        if (vm.rankAsk) { showRank = true; vm.rankAsk = false }
    }
    var rankBudget by remember { mutableStateOf(false) }
    var rankTab by rememberSaveable { mutableIntStateOf(0) }
    // 到期還沒記的固定扣款（見 Subs.kt）：放在書本列下面
    // 刷卡待確認（見 CardPendUi.kt）：放在固定扣款提醒下面；讀通知的服務加了新的就重新讀
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val pendVer by tw.moneybook.app.notify.CardPendLog.version.collectAsState()
    val pends = remember(pendVer) { tw.moneybook.app.notify.CardPendLog.load(ctx) }
    val pendN = remember(pends, d) { d.pendWaiting(pends).size }
    val hasPend = pendN > 0
    // 到期還沒記的固定扣款；已經在刷卡待確認裡出現（金額一樣）的不再列
    val subsDue = remember(d, pends) {
        val inPend = d.subsShownInPend(pends)
        d.subsDue(LocalDate.now().toEpochDay()).filter { (s, day) -> (s.id to day) !in inPend }
    }
    // 預購到了預計那天還沒回答的（見 Preorder.kt）
    val preDue = remember(d) { d.preordersDue(LocalDate.now().toEpochDay()) }
    // 預估放太久還沒填實際金額（試刷隔天起、預先授權 14 天，見 EstDue.kt）
    val estDue = remember(d) { d.estDue(LocalDate.now().toEpochDay()) }
    // 提醒（草圖 ci-out/home_todo.png 甲）：不再疊在吉祥物上面，吉祥物說「有 N 件事等你處理」，下面一排膠囊，
    // 點一顆才在吉祥物下面展開那一張（一次一張、再點收起；不記住，重新打開 App 都是收起來的）
    val reminds = listOfNotNull(
        if (subsDue.isNotEmpty()) Triple("subs", "扣款", subsDue.size) else null,
        if (preDue.isNotEmpty()) Triple("pre", "預購", preDue.size) else null,
        if (hasPend) Triple("pend", "刷卡", pendN) else null,
        if (estDue.isNotEmpty()) Triple("est", if (estDue.all { it.isTestEst }) "試刷" else "預估", estDue.size) else null,
    )
    var remindOpen by rememberSaveable { mutableStateOf<String?>(null) }
    // 從「預估放太久」的通知點進來：展開那一張
    LaunchedEffect(vm.remindAsk) {
        vm.remindAsk?.let { remindOpen = it; vm.remindAsk = null }
    }
    // 那一種都處理完了：收起來
    val openKind = remindOpen?.takeIf { k -> reminds.any { it.first == k } }
    // 提醒卡片正在處理的東西和視窗放在這一層（使用者 12/25）：直拿、橫拿卡片在不同的清單，放在卡片裡轉方向就不見了；換一種提醒就清掉
    val pendSt = remember(openKind) { CardPendState() }
    var subFx by remember(openKind) { mutableStateOf<Pair<tw.moneybook.app.Sub, Long>?>(null) }
    var preLater by remember(openKind) { mutableStateOf<tw.moneybook.app.Preorder?>(null) }
    var estFill by remember(openKind) { mutableStateOf<Txn?>(null) }
    // 前面固定的項目：書本列、吉祥物（關掉吉祥物但有提醒時是一排膠囊）、展開的提醒、預算、本月摘要
    val homeBase = 3 + (if (mascot != "none" || reminds.isNotEmpty()) 1 else 0) + (if (openKind != null) 1 else 0)
    // 這個月收到的報銷款也列在明細裡（只顯示，不算進收支），和一般記錄一起照日期時間排
    val settleIds = d.settles.map { it.id }.toSet()
    val homeRecvs = reimbRecvsOf(d.bookTxns, settleIds).filter { java.time.YearMonth.from(LocalDate.ofEpochDay(it.pay.day)) == month }
    val homeSettles = d.settleLines(d.currentBook.id).filter { java.time.YearMonth.from(LocalDate.ofEpochDay(it.s.day)) == month }
    val homeEntries = ledgerEntries(list, homeRecvs, homeSettles)
    val homeGroups = homeEntries.groupBy { it.day }
    // 多選（使用者 12/25，草圖 ci-out/multi_edit.png ②）：長按一筆開始，換月份就結束；返回鍵＝取消
    val pick = vm.homePick
    val monthIds = homeEntries.mapNotNull { it.txn?.id }.toSet()
    LaunchedEffect(month) { vm.homePick = null }
    if (pick != null && pick.any { it !in monthIds }) vm.homePick = pick.filter { it in monthIds }.toSet()
    androidx.activity.compose.BackHandler(enabled = pick != null) { vm.homePick = null }
    // 寬版（橫拿、平板）：左邊摘要、右邊明細各自捲動；右邊只有明細，前面沒有摘要項目
    val wide = isWide()
    val listBase = if (wide) 0 else homeBase
    // 轉方向（直的⇄寬版）：明細捲到的地方對過去
    LaunchedEffect(wide) {
        val was = vm.homeWasWide
        vm.homeWasWide = wide
        if (was == null || was == wide) return@LaunchedEffect
        if (wide) homeNarrowToWide(vm.homeListState.firstVisibleItemIndex, vm.homeListState.firstVisibleItemScrollOffset, homeBase)
            .let { (i, o) -> vm.homeWideState.scrollToItem(i, o) }
        else homeWideToNarrow(vm.homeWideState.firstVisibleItemIndex, vm.homeWideState.firstVisibleItemScrollOffset, homeBase)
            .let { (i, o) -> vm.homeListState.scrollToItem(i, o) }
    }
    val homeHl = CenterOnSaved(vm, if (wide) vm.homeWideState else vm.homeListState, listBase + 1, month, switchTo = { t ->
        // 記在別的月份（例如現在看 10 月，記了 8/20）：切到那個月
        val m = java.time.YearMonth.from(t.date)
        (m != vm.month).also { if (it) vm.month = m }
    }) { txnItemIndex(homeGroups, listBase, it) }
    // 摘要：書本列、吉祥物、提醒、預算、本月支出（寬版在左欄）
    val homeHead: LazyListScope.() -> Unit = {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    modifier = Modifier.clip(CircleShape).background(cute.card).clickable { showBooks = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconGlyph(book.emoji, 16.sp)
                    Spacer(Modifier.width(6.dp))
                    Text(book.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, modifier = Modifier.widthIn(max = 120.dp))
                    Text(" ▾", color = cute.sub)
                }
                Spacer(Modifier.weight(1f))
                ViewToggle(vm)
                Spacer(Modifier.width(8.dp))
                MonthSwitcher(month, { vm.month = it })
            }
        }

        // 提醒的膠囊：一種一顆（扣款 2、預購 1、刷卡 3），點了展開那一張、再點收起
        val remindChips: @Composable () -> Unit = {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                reminds.forEach { (k, label, n) ->
                    CuteChip(
                        "$label $n", openKind == k, { remindOpen = if (openKind == k) null else k },
                        modifier = Modifier.semantics { contentDescription = "提醒：$label $n" },
                    )
                }
            }
        }
        if (mascot != "none") {
            item {
                val mood = moodOf(d)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    Mascot(mascot, mood, Modifier.size(68.dp), tap = true)
                    Spacer(Modifier.width(8.dp))
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomEnd = 18.dp, bottomStart = 4.dp))
                            .background(cute.card)
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val name = d.prefs.mascotName.ifBlank { mascotDefaultName(mascot) }
                        Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        Text(
                            if (reminds.isEmpty()) mascotLine(mood, d) else "有 ${reminds.sumOf { it.third }} 件事等你處理喔",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        if (reminds.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            remindChips()
                        }
                    }
                }
            }
        } else if (reminds.isNotEmpty()) {
            // 關掉吉祥物：只有一排膠囊
            item { remindChips() }
        }
        // 年度回顧的小泡泡（使用者 12/12）：12/15～1/31 冒在吉祥物旁邊，點了或關掉就不再出現
        if (d.reviewBubble() != null) {
            item(key = "reviewBubble") {
                YearReviewBubble(vm, Modifier.padding(start = if (mascot != "none") 76.dp else 0.dp)) { onPreorder("review:$it") }
            }
        }
        when (openKind) {
            "subs" -> item(key = "subsDue") { SubDueCard(vm, subsDue) { s, day -> subFx = s to day } }
            "pre" -> item(key = "preDue") { PreorderDueCard(vm, preDue, onPreorder) { preLater = it } }
            "pend" -> item(key = "cardPend") { CardPendCard(vm, pends, pendSt, onEditPend) }
            "est" -> item(key = "estDue") { EstDueCard(vm, estDue) { estFill = it } }
        }

        // 預算沒花完的留到下個月（見 BudgetRoll.kt）：預算＝基本預算＋前面留下的
        val budgetBase = book.budgetFor(month)
        val carry = d.budgetCarry(month)
        val budgetAll = d.budgetTotal(month)
        val budget = budgetAll.coerceAtLeast(1L) // 超支扣到不剩時避免除以 0
        item {
            if (budgetBase > 0) {
                // 預算只算「算預算」的支出；預算外的另外寫一行。預購預留的錢先扣掉（見 Preorder.kt），條上淡色那段
                val inBudget = d.budgetSpent(list)
                val reserved = d.preorderReserved(month)
                val used = inBudget + reserved
                val outSpent = expense - inBudget
                val frac = used.toFloat() / budget.toFloat()
                val color = budgetColor(frac)
                val textColor = budgetColor(frac, text = true)
                val level = when {
                    frac > 1f -> 2
                    frac >= 0.8f -> 1
                    else -> 0
                }
                // 越接近上限卡片越醒目；超支時邊框會輕輕閃
                val pulse = rememberInfiniteTransition(label = "budget")
                val glow by pulse.animateFloat(
                    initialValue = 0.35f, targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "glow",
                )
                val bg = when (level) {
                    2 -> cute.expense.copy(alpha = 0.16f)
                    1 -> cute.accent2.copy(alpha = 0.22f)
                    else -> cute.card
                }
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cute.card).background(bg)
                        .then(
                            if (level == 2) Modifier.border(2.dp, cute.expense.copy(alpha = glow), RoundedCornerShape(20.dp))
                            else if (level == 1) Modifier.border(1.5.dp, cute.accent2, RoundedCornerShape(20.dp))
                            else Modifier
                        )
                        .clickable { showRank = true }
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompositionLocalProvider(LocalContentColor provides (if (level == 2) cute.expense else cute.ink)) {
                            IconGlyph(when (level) { 2 -> "vec:siren"; 1 -> "vec:warning"; else -> "vec:target" }, 16.sp)
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when (level) {
                                2 -> "已經超出預算了！"
                                1 -> "預算快用完了"
                                else -> "${month.monthValue} 月預算"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = when (level) { 2 -> cute.expense; else -> cute.ink },
                            fontWeight = if (level > 0) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "${(frac * 100).toInt()}%",
                            style = if (level > 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
                            color = textColor,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    RatioBar(inBudget.toFloat() / budget.toFloat(), color, thick = level > 0, reserved = reserved.toFloat() / budget.toFloat())
                    Spacer(Modifier.height(5.dp))
                    Text(
                        if (frac > 1f) "超出 ${formatMoney(used - budgetAll)}（預算 ${formatMoney(budgetAll)}）"
                        else "已花 ${formatMoney(inBudget)}・還剩 ${formatMoney(budgetAll - used)}（預算 ${formatMoney(budgetAll)}）",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (level == 2) cute.expense else cute.sub,
                        fontWeight = if (level == 2) FontWeight.SemiBold else FontWeight.Normal,
                    )
                    if (carry != 0L) {
                        val prev = month.minusMonths(1).monthValue
                        Text(
                            // 點了看每個月怎麼滾過來（草圖 ci-out/plan_budget_roll.png）
                            (if (carry > 0) "含 $prev 月留下的 ${formatMoney(carry)}" else "已扣掉之前超支的 ${formatMoney(-carry)}") + "  ›",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(6.dp))
                                .clickable { onPreorder("budgetroll") },
                        )
                    }
                    if (reserved > 0) {
                        Text(
                            // 點了打開預購清單，只列這個月預留的（草圖 ci-out/budget_preorder_entry.png 甲）
                            "其中預留給預購 ${formatMoney(reserved)}（${d.preorderReservedNames(month)}）  ›",
                            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 3.dp).clip(RoundedCornerShape(6.dp))
                                .clickable { onPreorder("po-month:$month") },
                        )
                    }
                    if (outSpent > 0) {
                        Text(
                            "另有預算外 ${formatMoney(outSpent)}（不算在預算裡）",
                            style = MaterialTheme.typography.labelSmall, color = cute.out.asText(), modifier = Modifier.padding(top = 3.dp),
                        )
                    }
                    Text(
                        "點這裡看錢花在哪  ›", style = MaterialTheme.typography.labelMedium,
                        color = if (level == 2) cute.expense else MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 3.dp),
                    )
                }
            } else {
                Row(
                    Modifier.clip(CircleShape).clickable { showBudget = true }.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph("vec:target", 16.sp) }
                    Spacer(Modifier.width(6.dp))
                    Text("設定每月預算", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        item {
            CuteCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("本月支出", style = MaterialTheme.typography.labelLarge, color = cute.sub)
                        Text(formatMoney(expense), style = MaterialTheme.typography.headlineLarge)
                    }
                    // 把金額蓋起來（使用者 12/12，草圖 ci-out/lock_plan.png 丙）
                    HideEye(vm)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MiniStat("收入", formatMoney(income), cute.income, Modifier.weight(1f))
                    MiniStat("結餘", formatMoney(income - expense), cute.ink, Modifier.weight(1f))
                }
                val pending = d.bookTxns.pendingReimb()
                val fxPend = d.fxPendingList()
                val debts = d.debtGroups()
                if (pending.isNotEmpty() || fxPend.isNotEmpty() || debts.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    // 兩顆小標籤放不下時換行，每顆自己不折行
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        // 報銷（別人欠我）和欠款（我欠別人）合成一顆，寫淨額
                        if (pending.isNotEmpty() || debts.isNotEmpty()) {
                            val net = pending.sumOf { it.reimbOutstanding } - debts.sumOf { it.remainingTwd }
                            Row(
                                Modifier.clip(CircleShape).background(cute.soft).clickable(onClick = onReimb)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconGlyph("vec:receipt", 16.sp)
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "報銷／欠款 " + when {
                                        net > 0L -> "淨收 ${formatMoney(net)}"
                                        net < 0L -> "淨欠 ${formatMoney(-net)}"
                                        else -> "兩清"
                                    } + "  ›",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary, maxLines = 1,
                                )
                            }
                        }
                        // 外幣刷卡還沒請款的提醒
                        if (fxPend.isNotEmpty()) {
                            Row(
                                Modifier.clip(CircleShape).background(cute.soft).clickable(onClick = onFxPending)
                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconGlyph("vec:coin_pending", 18.sp)
                                Spacer(Modifier.width(6.dp))
                                // 顏色和旁邊的「待報銷」一樣
                                Text("待請款外幣 ${fxPend.size} 筆  ›", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

    }
    // 明細：照日期分組（寬版在右欄）
    val homeList: LazyListScope.() -> Unit = {
        if (homeEntries.isEmpty()) {
            item { EmptyHint(mascot, if (wide) "這個月還沒有記錄\n按${if (LocalRailRight.current) "右" else "左"}邊的 ＋ 記下第一筆吧" else "這個月還沒有記錄\n按下方的 ＋ 記下第一筆吧") }
        }
        if (pick != null) stickyHeader(key = "pick") {
            PickBar(pick.size, { vm.homePick = monthIds }, { vm.homePick = null }, Modifier.padding(bottom = 4.dp))
        }
        homeGroups.forEach { (day, dayList) ->
            item(key = "d$day") { DayHeader(day, dayList.mapNotNull { it.txn }) }
            items(dayList, key = { it.key }) { e ->
                val t = e.txn
                if (t != null && pick != null) {
                    val toggle = { vm.homePick = vm.homePick?.let { p -> if (t.id in p) p - t.id else p + t.id } }
                    PickRow(t.id in pick, toggle) { TxnRow(d, t) { toggle() } }
                } else if (t != null) {
                    SwipeRow(onDelete = { vm.deleteWithUndo(t.id) }, onLongPress = { vm.homePick = setOf(t.id) }) { TxnRow(d, t, highlight = t.id == homeHl) { onEdit(t.id) } }
                } else if (e.settle != null) {
                    SettleLineRow(d, e.settle, showAcc = d.accounts.size > 1, tappable = pick == null)
                } else {
                    ReimbRecvRow(d, e.recvs, showAcc = d.accounts.size > 1, amount = formatMoney(e.recvs.sumOf { it.pay.amount }), tappable = pick == null)
                }
            }
        }
    }
    // 寬版左右兩欄放在同一個 Row，直的只有右邊那一欄（同一個位置，記住的東西不會不見）
    // 寬版：記一筆面板打開時摘要往下沉、讓出位置，明細滑過去（HomeColumns）；導覽列在右邊時明細放左邊（靠記一筆那邊）
    val listFirst = LocalRailRight.current
    val listCol: @Composable () -> Unit = {
        LazyColumn(
            state = if (wide) vm.homeWideState else vm.homeListState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = if (wide && !listFirst) 8.dp else 16.dp, end = if (wide && listFirst) 8.dp else 16.dp,
                top = if (wide) 8.dp else 0.dp, bottom = tabBottom(wide),
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!wide) homeHead()
            homeList()
        }
    }
    if (wide) {
        HomeColumns(
            listFirst = listFirst,
            summary = {
                LazyColumn(
                    state = vm.homeLeftState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = if (listFirst) 8.dp else 16.dp, end = if (listFirst) 16.dp else 8.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) { homeHead() }
            },
            list = listCol,
        )
    } else listCol()

    // 提醒卡片的視窗
    CardPendDialogs(vm, pendSt, onEditPend)
    subFx?.let { (s, day) -> SubDueFxDialog(vm, s, day) { subFx = null } }
    preLater?.let { p -> PreorderLaterDialog(vm, p) { preLater = null } }
    estFill?.let { t -> EstFillDialog(vm, t) { estFill = null } }

    if (showBudget) BudgetDialog(vm, month) { showBudget = false }
    if (showRank) {
        if (rankBudget) BudgetDialog(vm, month) { rankBudget = false }
        else BudgetRankDialog(
            vm, month, list, rankTab, { rankTab = it },
            onBudget = { rankBudget = true },
            onEdit = { showRank = false; onEdit(it) },
            onDrill = { showRank = false; onDrill() },
            onDismiss = { showRank = false },
        )
    }

    if (showBooks) {
        AlertDialog(
            onDismissRequest = { showBooks = false },
            title = { Text("切換帳本") },
            text = {
                // 帳本多的時候要能往下滑
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    d.books.forEach { b ->
                        val on = b.id == book.id
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                .clickable { vm.switchBook(b.id); showBooks = false }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconGlyph(b.emoji, 20.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(b.name, modifier = Modifier.weight(1f))
                            if (on) Text("使用中", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showBooks = false; onManageBooks() }) { Text("管理帳本") } },
            dismissButton = { TextButton(onClick = { showBooks = false }) { Text("關閉") } },
        )
    }
}

@Composable
private fun MiniStat(label: String, value: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(LocalCute.current.soft.copy(alpha = 0.55f)).padding(horizontal = 12.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = LocalCute.current.sub)
        Text(value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
    }
}

// ───────────────────────── 日曆 ─────────────────────────

@Composable
fun CalendarScreen(vm: MoneyViewModel, onEdit: (Long) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val month = vm.month
    val list = d.bookTxns.inMonth(month)
    val byDay = list.groupBy { it.day }
    val today = LocalDate.now()
    var selected by vm::calSelected
    LaunchedEffect(month) {
        val sel = LocalDate.ofEpochDay(selected)
        if (sel.year != month.year || sel.monthValue != month.monthValue) {
            selected = if (today.year == month.year && today.monthValue == month.monthValue) today.toEpochDay()
            else month.atDay(1).toEpochDay()
        }
    }
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value % 7 // 週日開頭
    val days = month.lengthOfMonth()
    val cells = lead + days
    val weeks = (cells + 6) / 7
    val selList = byDay[selected] ?: emptyList()
    // 選到的那天收到的報銷款也列出來（只顯示）
    val selRecvs = reimbRecvsOf(d.bookTxns, d.settles.map { it.id }.toSet()).filter { it.pay.day == selected }
    val selEntries = ledgerEntries(selList, selRecvs, d.settleLines(d.currentBook.id).filter { it.s.day == selected })
    // 前面固定 4 項（標題、本月收支、日曆、選到的日期）＋ 1 項（沒記錄的提示或小技巧，只有收款時兩個都沒有），選到的那天的明細接在後面
    // 寬版（橫拿）：日曆在一欄、選到那天的明細在另一欄（使用者 12/13），明細那欄前面只有日期那一項
    val wideCal = isWide()
    val calFirst = (if (wideCal) 1 else 4) + if (selEntries.isEmpty() || selList.isNotEmpty()) 1 else 0
    val calHl = CenterOnSaved(vm, vm.calListState, calFirst, month to selected, switchTo = { t ->
        // 記在別的月份或別天：切到那一天（月份跟著切）
        val m = java.time.YearMonth.from(t.date)
        val changed = m != vm.month || t.day != vm.calSelected
        if (changed) {
            vm.calSelected = t.day
            vm.month = m
        }
        changed
    }) { id -> selEntries.indexOfFirst { it.txn?.id == id }.let { k -> if (k >= 0) calFirst + k else -1 } }

    // 長按拖曳：記錄每個日期格子的位置
    val cellRects = remember(month) { HashMap<Long, Rect>() }
    var dragging by remember { mutableStateOf<Txn?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    var boxPos by remember { mutableStateOf(Offset.Zero) }
    // 拖到一半轉方向：手指的位置對不上了，小卡收起來（那筆留在原本那天）
    LaunchedEffect(wideCal) { dragging = null }
    val hoverDay: Long? = if (dragging != null) cellRects.entries.firstOrNull { it.value.contains(dragPos) }?.key else null

    Box(Modifier.fillMaxSize().onGloballyPositioned { boxPos = it.positionInRoot() }) {
    val cellH = if (wideCal) 54.dp else 64.dp
    // 日曆本體：標題、本月收支、月曆格子
    val calPart: LazyListScope.() -> Unit = {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("日曆", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp))
                ViewToggle(vm)
                Spacer(Modifier.width(8.dp))
                MonthSwitcher(month, { vm.month = it })
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("本月收入 ${formatMoney(list.incomeSum())}", color = cute.income, style = MaterialTheme.typography.labelLarge)
                Text("本月支出 ${formatMoney(list.expenseSum())}", color = cute.expense, style = MaterialTheme.typography.labelLarge)
            }
        }
        item {
            CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(10.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    listOf("日", "一", "二", "三", "四", "五", "六").forEach { w ->
                        Text(
                            w,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            style = MaterialTheme.typography.labelMedium,
                            color = cute.sub,
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                for (w in 0 until weeks) {
                    Row(Modifier.fillMaxWidth()) {
                        for (c in 0 until 7) {
                            val idx = w * 7 + c
                            val dayNum = idx - lead + 1
                            if (dayNum < 1 || dayNum > days) {
                                Spacer(Modifier.weight(1f).height(cellH))
                            } else {
                                val date = month.atDay(dayNum)
                                val ep = date.toEpochDay()
                                val dl = byDay[ep] ?: emptyList()
                                val exp = dl.expenseSum()
                                val inc = dl.incomeSum()
                                val isSel = ep == selected
                                val isToday = date == today
                                val isHover = hoverDay == ep
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(cellH)
                                        .onGloballyPositioned { cellRects[ep] = it.boundsInRoot() }
                                        .padding(2.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            when {
                                                isHover -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                                isSel -> MaterialTheme.colorScheme.primaryContainer
                                                else -> Color.Transparent
                                            }
                                        )
                                        .then(
                                            if (isToday) Modifier.border(1.5.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(14.dp))
                                            else Modifier
                                        )
                                        .clickable { selected = ep },
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Top,
                                ) {
                                    Spacer(Modifier.height(5.dp))
                                    Text(
                                        "$dayNum",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (isToday) MaterialTheme.colorScheme.primary else cute.ink,
                                    )
                                    if (inc > 0) Text("+" + formatShort(inc), fontSize = 9.sp, lineHeight = 11.sp, color = cute.income, maxLines = 1)
                                    if (exp > 0) Text("-" + formatShort(exp), fontSize = 9.sp, lineHeight = 11.sp, color = cute.expense, maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    // 選到的那一天：日期、收支、明細
    val dayPart: LazyListScope.() -> Unit = {
        item {
            Row(Modifier.fillMaxWidth().padding(top = if (wideCal) 12.dp else 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(dayLabel(selected), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                val i = selList.incomeSum()
                val e = selList.expenseSum()
                if (i > 0) Text("收 ${formatMoney(i)}  ", color = cute.income, style = MaterialTheme.typography.labelLarge)
                if (e > 0) Text("支 ${formatMoney(e)}", color = cute.expense, style = MaterialTheme.typography.labelLarge)
            }
        }
        if (selEntries.isEmpty()) {
            item {
                Text(
                    "這天沒有記錄",
                    color = cute.sub,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        if (selList.isNotEmpty()) {
            item {
                Text(
                    "小技巧：長按記錄可以拖到其他日期，左滑可以刪除",
                    style = MaterialTheme.typography.labelSmall,
                    color = cute.sub,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
        }
        items(selEntries, key = { it.key }) { e ->
          val t = e.txn
          if (t == null && e.settle != null) {
            SettleLineRow(d, e.settle, showAcc = d.accounts.size > 1)
          } else if (t == null) {
            ReimbRecvRow(d, e.recvs, showAcc = d.accounts.size > 1, amount = formatMoney(e.recvs.sumOf { it.pay.amount }))
          } else {
            SwipeRow(
                onDelete = { vm.deleteWithUndo(t.id) },
                drag = DragCallbacks(
                    onStart = { p -> dragging = t; dragPos = p },
                    onMove = { p -> dragPos = p },
                    onEnd = {
                        val target = cellRects.entries.firstOrNull { it.value.contains(dragPos) }?.key
                        if (target != null && target != t.day) {
                            vm.moveTxnDay(t.id, target)
                            selected = target
                        }
                        dragging = null
                    },
                    onCancel = { dragging = null },
                ),
            ) { TxnRow(d, t, highlight = t.id == calHl) { onEdit(t.id) } }
          }
        }
    }
    val calPad = PaddingValues(start = 16.dp, end = 16.dp, bottom = tabBottom(wideCal))
    if (!wideCal) {
        LazyColumn(state = vm.calListState, modifier = Modifier.fillMaxSize(), contentPadding = calPad, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            calPart()
            dayPart()
        }
    } else {
        // 記一筆打開時日曆往下沉、明細橫移過去（跟首頁一樣，見 HomeColumns）
        val calTop = rememberLazyListState()
        HomeColumns(
            listFirst = LocalRailRight.current,
            ratio = 0.5f,
            summary = { LazyColumn(state = calTop, modifier = Modifier.fillMaxSize(), contentPadding = calPad, verticalArrangement = Arrangement.spacedBy(8.dp)) { calPart() } },
            list = { LazyColumn(state = vm.calListState, modifier = Modifier.fillMaxSize(), contentPadding = calPad, verticalArrangement = Arrangement.spacedBy(8.dp)) { dayPart() } },
        )
    }
        // 拖曳中跟著手指的小卡
        val dt = dragging
        if (dt != null) {
            val c = dt.categoryId?.let { d.catMap[it] }
            Row(
                Modifier
                    .offset { IntOffset((dragPos.x - boxPos.x).roundToInt() - 60, (dragPos.y - boxPos.y).roundToInt() - 90) }
                    .shadow(10.dp, CircleShape)
                    .clip(CircleShape)
                    .background(LocalCute.current.btn)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "${iconLabel(c?.emoji ?: "img:ui_transfer", c?.name ?: "轉帳")} ${formatMoney(dt.paid)}" +
                        (hoverDay?.let { "  →  ${LocalDate.ofEpochDay(it).monthValue}/${LocalDate.ofEpochDay(it).dayOfMonth}" } ?: ""),
                    color = LocalCute.current.onBtn,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}
