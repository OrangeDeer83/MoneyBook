package tw.moneybook.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import tw.moneybook.app.Account
import tw.moneybook.app.AccountType
import tw.moneybook.app.AppData
import tw.moneybook.app.CardPend
import tw.moneybook.app.Currencies
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.PendState
import tw.moneybook.app.claimedTxns
import tw.moneybook.app.pendSub
import tw.moneybook.app.pendWaiting
import tw.moneybook.app.subTwd
import tw.moneybook.app.formatFx
import tw.moneybook.app.isForeign
import tw.moneybook.app.formatMoney
import tw.moneybook.app.fxPlain
import tw.moneybook.app.possibleHad
import tw.moneybook.app.rateOf
import tw.moneybook.app.resolveCard
import tw.moneybook.app.PendKind
import tw.moneybook.app.pendCat
import tw.moneybook.app.pendShop
import tw.moneybook.app.shopNote
import tw.moneybook.app.isInst
import tw.moneybook.app.maybeTest
import tw.moneybook.app.shopSuggestions
import tw.moneybook.app.pickSuggestions
import tw.moneybook.app.pendRefundOf
import tw.moneybook.app.preauthFor
import tw.moneybook.app.preauthBillMonth
import tw.moneybook.app.refundLabel

/** 首頁最多列幾筆，多的折起來 */
private const val PEND_SHOW = 3

/** 待確認的金額文字：台幣「$85」、外幣「US$15.49」 */
fun pendAmountText(p: CardPend): String = if (p.cur.isEmpty()) formatMoney(p.amount) else formatFx(p.amount, p.cur)

/** 「今天 09:11」「11/13」 */
private fun pendWhen(p: CardPend, today: Long): String =
    shortDay(p.day, today) + if (p.minute >= 0) " %02d:%02d".format(p.minute / 60, p.minute % 60) else ""

/**
 * 刷卡待確認這張卡片正在處理的東西（選卡片、選分類、打到一半的店家…）。
 * 放在整頁那一層：直拿、橫拿卡片在不同的清單，轉方向時卡片會重來（使用者 12/25，見 KeepDialog.kt）
 */
@androidx.compose.runtime.Stable
class CardPendState {
    var expanded by mutableStateOf(false)
    // 正在處理的那一筆：選卡片、選分類、外幣金額
    var pickCard by mutableStateOf<CardPend?>(null)
    var pickCat by mutableStateOf<Pair<CardPend, Long>?>(null)
    // 選分類是從「是試刷」來的：選好記成預估，或記成填好的實際金額
    var pickCatEst by mutableStateOf(false)
    var pickCatAmt by mutableStateOf<Long?>(null)
    // 按了「是試刷」：填實際金額記下來、先記成預估、或不記（草圖 ci-out/noti_test_charge3.png ①）
    var testAsk by mutableStateOf<CardPend?>(null)
    // 通知沒寫商店（只有玉山一則）：按記先問店家（草圖 ci-out/noti_no_shop.png ② 甲）；後面是 分類、預估、試刷填的金額
    var shopAsk by mutableStateOf<Pair<CardPend, Long>?>(null)
    var shopRest by mutableStateOf(Triple<Long?, Boolean, Long?>(null, false, null))
    var fx by mutableStateOf<Triple<CardPend, Long, Long?>?>(null)
    // 對到訂閱、外幣對外幣記在台幣卡又沒有匯率：先問台幣金額
    var subFx by mutableStateOf<CardPend?>(null)

    /**
     * 按「記」：沒有分類先選分類；通知沒寫商店先問店家（可以略過）；外幣記在台幣卡、又沒有匯率，先問金額。
     * est＝試刷記成預估；amt＝試刷直接填的實際金額；shop＝問過的店家（null＝還沒問）
     */
    fun record(vm: MoneyViewModel, p: CardPend, cardId: Long, catId: Long?, est: Boolean = false, shop: String? = null, amt: Long? = null) {
        val d = vm.data
        val acc = d.accMap[cardId]
        when {
            // 退款不用選分類（記在「退款」）
            catId == null && p.kind != PendKind.REFUND -> { pickCat = p to cardId; pickCatEst = est; pickCatAmt = amt }
            p.merchant.isEmpty() && p.kind == PendKind.SPEND && shop == null -> { shopRest = Triple(catId, est, amt); shopAsk = p to cardId }
            p.cur.isNotEmpty() && !(acc?.isForeign == true && acc.currency == p.cur) && d.rateOf(p.cur) == null -> fx = Triple(p, cardId, catId)
            else -> vm.recordPend(p.id, cardId, catId, est = est, shop = shop.orEmpty(), amount = amt)
        }
    }
}

/**
 * 首頁「有 N 筆刷卡等你確認」：每一筆要按「記」才記；分類直接寫自動帶的（找不到寫「還沒有分類」）。
 * 對不到卡的問是哪張卡；那天那張卡已經有同金額的，問是不是已經記過了。
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
/** onEdit：「改一下」打開記一筆（第二個是試刷填的實際金額，沒有就是 null） */
fun CardPendCard(vm: MoneyViewModel, all: List<CardPend>, st: CardPendState, onEdit: (Long, Long?) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    val today = LocalDate.now().toEpochDay()
    val waiting = d.pendWaiting(all)
    val claimed = remember(all) { claimedTxns(all) }
    CuteCard(Modifier.fillMaxWidth(), padding = PaddingValues(horizontal = 14.dp, vertical = 10.dp)) {
        Text("有 ${waiting.size} 筆刷卡等你確認", style = MaterialTheme.typography.titleSmall)
        val shown = if (st.expanded) waiting else waiting.take(PEND_SHOW)
        shown.forEach { p ->
            val cardId = d.resolveCard(p)
            val card = cardId?.let { d.accMap[it] }
            val catId = d.pendCat(p, cardId)
            // 照上次的記法（同一家店、金額一樣）：名稱寫店家・備註
            val ps = d.pendShop(p, p.kind == PendKind.SPEND && !p.isInst)
            val cat = catId?.let { d.catMap[it] }
            val sm = d.pendSub(p, cardId)?.takeIf { !it.done }
            // 預先授權的請款（之前記成預估的那筆）、退款連到的那筆
            val pre = if (sm != null) null else d.preauthFor(p, cardId)
            val refund = p.kind == PendKind.REFUND
            val link = if (refund) d.pendRefundOf(p, cardId) else null
            val linkCat = link?.categoryId?.let { d.catMap[it] }
            val preCat = pre?.categoryId?.let { d.catMap[it] }
            val had = if (sm != null || pre != null) null else d.possibleHad(p, cardId, claimed)
            val subCat = sm?.sub?.categoryId?.let { d.catMap[it] }
            // 標題旁邊的小標籤：訂閱、退款、預先授權、請款、分期
            val badge: Pair<String, androidx.compose.ui.graphics.Color>? = when {
                sm != null && sm.exact -> "訂閱" to cute.income
                refund -> "退款" to cute.income
                pre != null -> "請款" to cute.expense
                p.kind == PendKind.PREAUTH -> "預先授權" to cute.expense
                p.isInst -> "分 ${p.inst} 期" to cute.expense
                p.maybeTest -> "可能是試刷" to cute.expense
                else -> null
            }
            Spacer(Modifier.height(8.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cute.soft.copy(alpha = 0.45f)).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when {
                        sm != null && sm.exact -> CatBubble(sm.sub.icon.ifEmpty { subCat?.emoji ?: "img:cat_box" }, subCat?.color ?: 8, 34.dp)
                        refund -> CatBubble("退", linkCat?.color ?: 8, 34.dp)
                        pre != null -> CatBubble(preCat?.emoji ?: "？", preCat?.color ?: 8, 34.dp)
                        else -> CatBubble(cat?.emoji ?: "？", cat?.color ?: 8, 34.dp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                when {
                                    sm != null && sm.exact -> sm.sub.name
                                    p.merchant.isEmpty() -> "（通知沒寫商店）"
                                    else -> ps.name
                                },
                                style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
                            )
                            if (badge != null) {
                                Text(
                                    badge.first, style = MaterialTheme.typography.labelSmall, color = badge.second, maxLines = 1,
                                    modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(8.dp)).background(badge.second.copy(alpha = 0.16f)).padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }
                        val where = card?.name ?: (p.label + if (p.last4.isNotEmpty()) "・末四碼 ${p.last4}" else "")
                        val fxNote = if (p.cur.isNotEmpty() && !(card?.isForeign == true && card.currency == p.cur)) "外幣消費（待請款）" else null
                        Text(
                            listOfNotNull(
                                where, p.wallet.ifEmpty { null }, pendWhen(p, today),
                                when {
                                    card == null -> null
                                    sm != null && sm.exact -> subCat?.name ?: "還沒有分類"
                                    refund -> "退款"
                                    pre != null -> preCat?.name
                                    else -> cat?.name ?: "還沒有分類"
                                },
                                fxNote,
                            ).joinToString("・"),
                            style = MaterialTheme.typography.labelSmall, color = cute.sub, maxLines = 2,
                        )
                    }
                    Text(
                        (if (refund) "+" else "") + pendAmountText(p), color = if (refund) cute.income else cute.expense,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp),
                    )
                }
                val hint: Pair<String, String>? = when {
                    card == null -> (if (p.last4.isNotEmpty()) "${p.label} 的 ${p.last4} 是哪張卡？" else "${p.label} 的通知是哪張卡？") to "選一次就記住"
                    sm != null && !sm.exact -> "可能是訂閱：${sm.sub.name}（${subAmountText(sm.sub)}）" to
                        (d.subTwd(sm.sub)?.let { "用現在的匯率算大約 ${formatMoney(it)}" } ?: "")
                    refund -> if (link != null) "退的是 ${d.refundLabel(link)}" to "（${linkCat?.name ?: "沒有分類"}，統計時從${linkCat?.name ?: "那筆"}扣掉）"
                    else "找不到原本那筆：只記成不算收入" to "按「改一下」可以自己選退的是哪一筆"
                    pre != null -> {
                        val bm = d.preauthBillMonth(pre, p.day)
                        "${shortDay(pre.day, today)} 記的預估是 ${formatMoney(pre.amount)}" to
                            (tw.moneybook.app.billMonthFromCode(bm)?.takeIf { bm != pre.billMonth }?.let { "請款落在 ${it.monthValue} 月帳單 → 入帳月份改 ${it.monthValue} 月" } ?: "")
                    }
                    p.kind == PendKind.PREAUTH -> "預先授權：實際金額請款時才知道" to "先記成預估，請款時再改"
                    p.isInst -> "分 ${p.inst} 期，${tw.moneybook.app.instSplitText(p.amount, p.inst)}" to "按「記」會記成 ${p.inst} 期，第 1 期入這期帳單"
                    p.maybeTest && had == null -> "剛好 \$1：可能是試刷（加油站常這樣）" to "按「是試刷」填實際金額，或先記成預估"
                    had != null -> "${shortDay(had.day, today)} ${card.name} 已經有一筆 ${formatMoney(had.recorded)}" to
                        "（" + listOfNotNull(had.categoryId?.let { d.catMap[it]?.name }, had.shopNote().takeIf { it.isNotBlank() }).distinct().joinToString("，") + "）"
                    else -> null
                }
                if (hint != null) {
                    Column(
                        Modifier.padding(start = 44.dp, top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(9.dp))
                            .background(if (card == null) cute.accent2.copy(alpha = 0.18f) else cute.soft).padding(horizontal = 8.dp, vertical = 5.dp),
                    ) {
                        Text(hint.first, style = MaterialTheme.typography.labelMedium, color = cute.ink)
                        if (hint.second.length > 2) Text(hint.second, style = MaterialTheme.typography.labelSmall, color = cute.sub)
                    }
                }
                // 按鈕多的時候（記、改一下、不是消費、是試刷）放不下就換到下一行，不會把字擠成直的
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.padding(start = 44.dp, top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val name = p.merchant.ifEmpty { pendAmountText(p) }
                    when {
                        card == null -> {
                            PendMainButton("選卡片", "選卡片 $name") { st.pickCard = p }
                            SoftButton(if (p.kind == PendKind.SPEND) "不是消費" else "不用記", { vm.notSpendPend(p.id) }, compact = true)
                        }
                        pre != null -> {
                            PendMainButton("改成 ${pendAmountText(p)}", "改成 ${pendAmountText(p)} $name") { vm.settlePreauthPend(p.id, pre.id) }
                            SoftButton("是另一筆", { vm.notPrePend(p.id) }, compact = true)
                        }
                        refund || p.kind == PendKind.PREAUTH -> {
                            PendMainButton(if (refund) "記" else "記成預估", (if (refund) "記 " else "記成預估 ") + name) { st.record(vm, p, card.id, catId) }
                            SoftButton("改一下", { if (refund) vm.ensureRefundCat(); onEdit(p.id, null) }, compact = true)
                            SoftButton("不用記", { vm.notSpendPend(p.id) }, compact = true)
                        }
                        sm != null -> {
                            PendMainButton(if (sm.exact) "記" else "是訂閱", (if (sm.exact) "記 " else "是訂閱 ") + sm.sub.name) {
                                if (!vm.recordPendSub(p.id) && sm.sub.isForeign) st.subFx = p
                            }
                            SoftButton(if (sm.exact) "不是這個訂閱" else "不是", { vm.notSubPend(p.id) }, compact = true)
                        }
                        had != null -> {
                            PendMainButton("已經記過了", "已經記過了 $name") { vm.hadPend(p.id, had.id) }
                            SoftButton("還是要記", { st.record(vm, p, card.id, catId) }, compact = true)
                        }
                        else -> {
                            PendMainButton("記", "記 $name") { st.record(vm, p, card.id, catId) }
                            SoftButton("改一下", { onEdit(p.id, null) }, compact = true)
                            SoftButton("不是消費", { vm.notSpendPend(p.id) }, compact = true)
                            // 剛好 $1：可能是試刷（草圖 ci-out/noti_test_charge2.png）
                            if (p.maybeTest) SoftButton("是試刷", { st.testAsk = p }, compact = true)
                        }
                    }
                }
            }
        }
        if (waiting.size > PEND_SHOW) {
            Text(
                if (st.expanded) "收起來" else "還有 ${waiting.size - PEND_SHOW} 筆 ›",
                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable { st.expanded = !st.expanded }.padding(4.dp),
            )
        }
    }
}

/** 刷卡待確認的各個視窗（選卡片、選分類、問店家、試刷、外幣金額）：畫在整頁那一層 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CardPendDialogs(vm: MoneyViewModel, st: CardPendState, onEdit: (Long, Long?) -> Unit) {
    val d = vm.data
    val cute = LocalCute.current
    st.pickCard?.let { p ->
        CardPickDialog(d, p, onDismiss = { st.pickCard = null }) { cardId, remember ->
            st.pickCard = null
            vm.pickPendCard(p.id, cardId, remember)
            st.record(vm, p, cardId, vm.data.pendCat(p, cardId))
        }
    }
    st.subFx?.let { p ->
        val s = d.pendSub(p, d.resolveCard(p))?.sub
        if (s == null) st.subFx = null
        else FxSpendDialog(
            vm = vm,
            init = FxSpendInit(cur = s.cur, amount = fxPlain(p.amount, Currencies.of(s.cur).decimals), pending = true, twd = 0L),
            hasValue = false,
            onConfirm = { _, _, twd, pending -> st.subFx = null; vm.recordPendSub(p.id, twd, pending) },
            onClear = { st.subFx = null },
            onDismiss = { st.subFx = null },
            title = s.name,
        )
    }
    st.pickCat?.let { (p, cardId) ->
        SubCatPickDialog(d, null, onPick = { c -> st.pickCat = null; st.record(vm, p, cardId, c, st.pickCatEst, amt = st.pickCatAmt) }, onDismiss = { st.pickCat = null })
    }
    st.shopAsk?.let { (p, cardId) ->
        val (catId, est, amt) = st.shopRest
        var shop by remember(p.id) { mutableStateOf("") }
        val all = remember(d, catId) { d.shopSuggestions(catId) }
        // 打字時跟著篩選（使用者 12/21：試刷先記 $1 後問店家，用過的店家不會照打的字過濾）；
        // 點了其中一個（跟某個用過的店家一模一樣）就照樣全部列出來，可以直接換點別的
        val sugg = pickSuggestions(all, shop).take(8)
        AlertDialog(
            onDismissRequest = { st.shopAsk = null },
            title = { Text("${p.label.ifEmpty { "銀行" }} 的通知沒寫商店") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        listOfNotNull(pendAmountText(p), pendWhen(p, LocalDate.now().toEpochDay()), d.accMap[cardId]?.name).joinToString("・"),
                        style = MaterialTheme.typography.bodySmall, color = cute.sub,
                    )
                    CompactField(shop, { shop = it.replace("\n", "").take(40) }, "店家（選填，例如 全聯）", Modifier.fillMaxWidth())
                    if (sugg.isNotEmpty()) {
                        Text("用過的店家", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            sugg.forEach { sname -> CuteChip(sname, shop.trim() == sname, { shop = sname }) }
                        }
                    }
                }
            },
            confirmButton = { Button(colors = fillButtonColors(), onClick = { st.shopAsk = null; st.record(vm, p, cardId, catId, est, shop.trim(), amt) }) { Text("記") } },
            dismissButton = { TextButton(onClick = { st.shopAsk = null; st.record(vm, p, cardId, catId, est, "", amt) }) { Text("略過") } },
        )
    }
    st.testAsk?.let { p ->
        val cardId = d.resolveCard(p)
        val name = p.merchant.ifEmpty { "這筆" }
        var amtText by remember(p.id) { mutableStateOf("") }
        val amt = amtText.toLongOrNull()?.takeIf { it > 0 }
        val tries = rememberNeedTries()
        val nv = NeedView(if (amt == null) Need("amt", "要填實際金額") else null, tries.count)
        AlertDialog(
            onDismissRequest = { st.testAsk = null },
            title = { Text("$name ${pendAmountText(p)} 是試刷") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("加油站這類的試刷，之後不會再通知真正的金額。看加油機或發票填一下：", style = MaterialTheme.typography.bodyMedium)
                    Column {
                        Text("實際金額", style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, bottom = 4.dp))
                        AmountField(
                            amtText, { amtText = it.filter { c -> c.isDigit() }.take(8) }, "0", "$name 實際金額", Modifier.fillMaxWidth(),
                            error = nv.on("amt"), maxDigits = 8,
                        )
                        nv.Message("amt")
                    }
                    Button(colors = fillButtonColors(),
                        onClick = {
                            if (amt == null) tries.count++
                            // 使用者 12/8 選乙（草圖 ci-out/test_charge_shop.png）：打開記一筆，店家（列用過的）、分類都能改，按完成才算記好
                            else { st.testAsk = null; onEdit(p.id, amt) }
                        },
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "下一步：確認店家、分類" },
                    ) { Text("下一步：確認店家、分類 ›") }
                    SoftButton(
                        "先記 ${pendAmountText(p)}，之後再填",
                        { st.testAsk = null; if (cardId != null) st.record(vm, p, cardId, d.pendCat(p, cardId), est = true) }, Modifier.fillMaxWidth(),
                    )
                    SoftButton("不記", { st.testAsk = null; vm.notSpendPend(p.id) }, Modifier.fillMaxWidth())
                    Text(
                        "先記：記成預估，隔天起首頁提醒填金額；同一家店的請款通知來了也會問",
                        style = MaterialTheme.typography.bodySmall, color = cute.sub,
                    )
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { st.testAsk = null }) { Text("取消") } },
        )
    }
    st.fx?.let { (p, cardId, catId) ->
        FxSpendDialog(
            vm = vm,
            init = FxSpendInit(cur = p.cur, amount = fxPlain(p.amount, Currencies.of(p.cur).decimals), pending = true, twd = 0L),
            hasValue = false,
            onConfirm = { _, _, twd, pending -> st.fx = null; vm.recordPend(p.id, cardId, catId, twd, pending) },
            onClear = { st.fx = null },
            onDismiss = { st.fx = null },
            title = p.merchant.ifEmpty { "外幣消費" },
        )
    }
}

/** 一列裡主要的那顆按鈕（實心） */
@Composable
private fun PendMainButton(text: String, desc: String, onClick: () -> Unit) {
    Button(colors = fillButtonColors(),
        onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
        modifier = Modifier.height(32.dp).semantics { contentDescription = desc },
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

/** 一張卡的末四碼說明：「已記：1234、5566（手機）」「還沒有記末四碼」 */
private fun cardNosText(a: Account): String =
    if (a.cardNos.isEmpty()) "還沒有記末四碼" else "已記：" + a.cardNos.joinToString("、") { it.digits + if (it.note.isNotEmpty()) "（${it.note}）" else "" }

/**
 * 對不到卡時選卡片：來源 App 設定的卡排上面，其他信用卡在下面；
 * 「記住」預設打勾（9012 記到這張卡、之後不會再問）。按下去就照「記」一樣記好。
 */
@Composable
private fun CardPickDialog(d: AppData, p: CardPend, onDismiss: () -> Unit, onPick: (Long, Boolean) -> Unit) {
    val cute = LocalCute.current
    val cards = d.accounts.filter { it.type == AccountType.CARD && !it.hidden }
    val appIds = p.src.flatMap { s -> d.notiApps.firstOrNull { it.pkg == s.pkg }?.cardIds.orEmpty() }.toSet()
    val mine = cards.filter { it.id in appIds }
    val others = cards.filter { it.id !in appIds }
    var sel by remember { mutableStateOf<Long?>(null) }
    var keep by remember { mutableStateOf(true) }
    val tries = rememberNeedTries()
    val need = firstNeed(if (sel == null) Need("card", "請選一張卡") else null)
    val nv = NeedView(need, tries.count)
    val today = LocalDate.now().toEpochDay()
    val selName = sel?.let { id -> cards.firstOrNull { it.id == id }?.name }
    val title = p.src.firstOrNull { it.last4.isEmpty() }?.title ?: ""
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (p.last4.isNotEmpty()) "${p.label} 的 ${p.last4} 是哪張卡？" else "這筆是哪張卡？") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    listOf(p.merchant.ifEmpty { "（通知沒寫商店）" }, pendAmountText(p), pendWhen(p, today)).joinToString("・"),
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
                if (cards.isEmpty()) Text("還沒有信用卡，請先到帳戶新增一張信用卡。", style = MaterialTheme.typography.bodyMedium)
                @Composable
                fun group(label: String, list: List<Account>) {
                    if (list.isEmpty()) return
                    Text(label, style = MaterialTheme.typography.labelMedium, color = cute.sub, modifier = Modifier.padding(top = 6.dp))
                    list.forEach { a ->
                        val on = sel == a.id
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (on) cute.soft else cute.soft.copy(alpha = 0.4f))
                                .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)) else Modifier)
                                .clickable { sel = a.id }.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name, style = MaterialTheme.typography.bodyLarge)
                                Text(cardNosText(a), style = MaterialTheme.typography.labelSmall, color = cute.sub)
                            }
                            RadioButton(selected = on, onClick = { sel = a.id })
                        }
                    }
                }
                group("${p.label} 的卡", mine)
                group(if (mine.isEmpty()) "信用卡" else "其他信用卡", others)
                nv.Message("card")
                Row(
                    Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).clickable { keep = !keep }.padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = keep, onCheckedChange = { keep = it })
                    Column {
                        val what = when {
                            p.last4.isNotEmpty() -> p.last4
                            title.isNotEmpty() -> "「$title」"
                            else -> "${p.label} 沒寫末四碼的"
                        }
                        Text("記住：$what 是${selName ?: "這張卡"}", style = MaterialTheme.typography.bodyMedium)
                        Text(if (keep) "以後直接記到${selName ?: "這張卡"}" else "只有這一筆記到${selName ?: "這張卡"}", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { val s = sel; if (need != null || s == null) tries.count++ else onPick(s, keep) }) { Text(if (selName != null) "記到$selName" else "記下來") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}


