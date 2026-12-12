@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package tw.moneybook.app.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import android.app.Activity
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.border
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.categoryOutOfBudget
import tw.moneybook.app.preorderName
import tw.moneybook.app.AppData
import tw.moneybook.app.instText
import tw.moneybook.app.instGroupTxns
import tw.moneybook.app.instRegroupWarns
import tw.moneybook.app.Calc
import tw.moneybook.app.FxMode
import tw.moneybook.app.cur
import tw.moneybook.app.formatFx
import tw.moneybook.app.fmt
import tw.moneybook.app.fxExpr
import tw.moneybook.app.fxPlain
import tw.moneybook.app.fxPlan
import tw.moneybook.app.fxToTwd
import tw.moneybook.app.impliedRate
import tw.moneybook.app.isDebt
import tw.moneybook.app.debtNames
import tw.moneybook.app.filterSuggestions
import tw.moneybook.app.noteSuggestions
import tw.moneybook.app.isForeign
import tw.moneybook.app.parseFx
import tw.moneybook.app.rateOf
import tw.moneybook.app.rateText
import tw.moneybook.app.twdToFx
import tw.moneybook.app.MoneyViewModel
import tw.moneybook.app.TxType
import tw.moneybook.app.ReimbCodec
import tw.moneybook.app.ReimbItem
import tw.moneybook.app.TxnDraft
import tw.moneybook.app.formatMoney
import tw.moneybook.app.resolveCard
import tw.moneybook.app.pendCat
import tw.moneybook.app.pendShop
import tw.moneybook.app.isFxSpend
import tw.moneybook.app.shopSuggestions
import tw.moneybook.app.NotiSrc
import tw.moneybook.app.mainSrc
import tw.moneybook.app.relearnAsk
import tw.moneybook.app.relearnWhat
import tw.moneybook.app.matchCard
import tw.moneybook.app.CARD_NOTI_TAG
import tw.moneybook.app.catNoIncome
import tw.moneybook.app.refundCands
import tw.moneybook.app.refundLabel
import tw.moneybook.app.refundedOf
import tw.moneybook.app.pendRefundOf
import tw.moneybook.app.isInst
import java.time.LocalDate

private fun defaultCat(d: AppData, type: TxType): Long? =
    if (type == TxType.TRANSFER) null else d.topCategories(type).firstOrNull()?.id

@Composable
fun EditScreen(
    vm: MoneyViewModel,
    editId: Long?,
    presetTo: Long? = null,
    presetAmount: Long? = null,
    tplMode: Boolean = false,
    tplId: Long? = null,
    presetDay: Long? = null,
    presetFrom: Long? = null,
    /** 預設記在哪個帳戶（從帳戶明細按記一筆） */
    presetAcc: Long? = null,
    /** 前往某個人的報銷／欠款紀錄（看要不要刪掉還款、抵銷）：這個畫面會關掉 */
    onGoRecords: (String) -> Unit = {},
    /** 右上角 •••「設成固定扣款」：用這筆記錄新增訂閱（傳記錄 id） */
    onMakeSub: (Long) -> Unit = {},
    /** 從刷卡待確認按「改一下」：內容照那一筆帶好，存好後那筆算記好了 */
    pendId: Long? = null,
    /** 預購（見 Preorder.kt）：new＝新增預購、edit:<id>＝修改預購、buy:<id>＝買了（照那筆帶好，存好那筆算買了） */
    preorder: String? = null,
    /** 一開始的類型（自組小工具的「＋ 記收入／記轉帳」）；null＝照原本的規則 */
    presetType: TxType? = null,
    /** 分期整組重新編輯：點進來的那一期 id（使用者 12/12，草圖 ci-out/inst_manage.png ②）；存的時候整組換掉 */
    regroup: Long? = null,
    /** 修改頁選了「整組重新編輯」：換成整組重新編輯的畫面（傳那一期的 id） */
    onRegroup: (Long) -> Unit = {},
    /** 修改頁選了「這組的紀錄」：換成那組的最近分期紀錄（傳分組 id） */
    onInstLog: (Long) -> Unit = {},
    /** 有沒有改過還沒存（寬版點明細換一筆、點導覽列之前要先問；使用者 12/13） */
    reportDirty: (Boolean) -> Unit = {},
    onClose: () -> Unit,
) {
    val d = vm.data
    val todayEp = LocalDate.now().toEpochDay()
    val poMode = preorder?.substringBefore(':')
    val po = remember(preorder) { preorder?.substringAfter(':', "")?.toLongOrNull()?.let { id -> d.preorders.firstOrNull { it.id == id } } }
    val poBuy = poMode == "buy" && po != null
    val cute = LocalCute.current
    val context = LocalContext.current
    val orig = remember(editId) { editId?.let { id -> d.txns.firstOrNull { it.id == id } } }
    // 分期整組重新編輯：照點進來那一期帶入當初的內容（分類、帳戶、備註、店家），總額、期數、已繳幾期、日期照整組推回來
    val rgSrc = remember(regroup) { regroup?.let { id -> d.txns.firstOrNull { it.id == id } } }
    val rgList = remember(regroup) { rgSrc?.instGroup?.let { d.instGroupTxns(it) } ?: emptyList() }
    val rgFirst = rgList.firstOrNull()
    // 常用記帳的金額是台幣整數，不能選外幣帳戶
    val accs = d.visibleAccounts.filter { !tplMode || !it.isForeign }
    val tpl = remember(tplId) { tplId?.let { id -> d.templates.firstOrNull { it.id == id } } }
    // 刷卡待確認（改一下）：那一筆和對到的卡
    val pend = remember(pendId) { pendId?.let { id -> tw.moneybook.app.notify.CardPendLog.load(context).firstOrNull { it.id == id } } }
    val pendCard = remember(pendId) { pend?.let { d.resolveCard(it) } }
    val pendAcc = pendCard?.let { d.accMap[it] }
    // 外幣刷台幣卡：記成外幣消費（待請款），台幣先用目前匯率估
    val pendFxs = pend != null && pend.cur.isNotEmpty() && !(pendAcc?.isForeign == true && pendAcc.currency == pend.cur)
    var tplName by rememberSaveable { mutableStateOf(tpl?.name ?: "") }
    // 常用記帳自己換的圖示；空白＝用分類的圖示
    var tplIcon by rememberSaveable { mutableStateOf(tpl?.icon ?: "") }
    var showTpl by remember { mutableStateOf(false) }

    var type by rememberSaveable {
        mutableStateOf(
            orig?.type ?: rgSrc?.type ?: tpl?.type ?: if (pend?.kind == tw.moneybook.app.PendKind.REFUND) TxType.INCOME
            else if (presetTo != null || presetFrom != null) TxType.TRANSFER else presetType ?: TxType.EXPENSE
        )
    }
    // 外幣：編輯既有的外幣記錄時，算出當初是哪一種外幣模式，計算機和另一邊的金額才放得回去
    val origPlan = remember(editId) { orig?.let { d.fxPlan(it.type, it.accountId, it.toAccountId) } }
    val origDec = origPlan?.acc?.cur?.decimals ?: 0
    var expr by rememberSaveable {
        mutableStateOf(
            when {
                orig != null && origPlan != null && origPlan.mode == FxMode.BUY -> orig.amount.toString()
                orig != null && origPlan != null && origPlan.mode != FxMode.NONE -> fxExpr(orig.fxAmount, origDec)
                rgSrc != null -> tw.moneybook.app.instTotalAmount(rgList).toString()
                pend != null && pend.cur.isNotEmpty() ->
                    if (pendFxs) d.rateOf(pend.cur)?.let { tw.moneybook.app.fxToTwd(pend.amount, tw.moneybook.app.Currencies.of(pend.cur).decimals, it).toString() } ?: ""
                    else fxExpr(pend.amount, tw.moneybook.app.Currencies.of(pend.cur).decimals)
                // 試刷填了實際金額（加油站之後不會再通知）：帶那個金額
                pend != null && presetAmount != null && presetAmount > 0 -> presetAmount.toString()
                pend != null -> pend.amount.toString()
                else -> orig?.amount?.toString() ?: po?.amount?.takeIf { it > 0 }?.toString() ?: tpl?.amount?.takeIf { it > 0 }?.toString() ?: presetAmount?.takeIf { it > 0 }?.toString() ?: ""
            }
        )
    }
    var catId by rememberSaveable {
        mutableStateOf(
            orig?.categoryId ?: rgSrc?.categoryId ?: po?.categoryId?.takeIf { d.catMap[it] != null } ?: tpl?.categoryId ?: when {
                // 退款：「退款」分類（按「改一下」時已經建好）
                pend?.kind == tw.moneybook.app.PendKind.REFUND ->
                    (d.categories.firstOrNull { it.kind == TxType.INCOME && it.name == tw.moneybook.app.REFUND_CAT } ?: d.categories.firstOrNull { it.kind == TxType.INCOME && it.noIncome })?.id
                pend != null -> d.pendCat(pend, pendCard)
                else -> defaultCat(d, type)
            }
        )
    }
    var accId by rememberSaveable {
        mutableStateOf(
            orig?.accountId
                ?: rgSrc?.accountId
                ?: po?.accountId?.takeIf { id -> accs.any { it.id == id } }
                ?: tpl?.accountId
                ?: pendCard
                ?: presetFrom
                ?: presetAcc?.takeIf { id -> accs.any { it.id == id } }
                ?: (if (presetTo != null) accs.firstOrNull { it.id != presetTo && it.type != tw.moneybook.app.AccountType.CARD && !it.isForeign }?.id else null)
                ?: d.defaultAccount(accs)
        )
    }
    var toAccId by rememberSaveable {
        mutableStateOf(
            orig?.toAccountId ?: presetTo
                ?: (if (presetFrom != null) accs.firstOrNull { it.id != presetFrom && !it.isForeign && it.type != tw.moneybook.app.AccountType.CARD }?.id else null)
                ?: accs.getOrNull(1)?.id
        )
    }
    // 預購：修改照那筆的日期、買了是今天；新增預購預設一週後
    var day by rememberSaveable {
        mutableLongStateOf(
            orig?.day ?: rgFirst?.day ?: pend?.day ?: po?.let { if (poBuy) todayEp else it.day } ?: presetDay ?: (if (poMode == "new") todayEp + 7 else null) ?: todayEp
        )
    }
    // 時間：新增預設現在；編輯舊記錄沒有時間就是「未設定」（-1）
    var timeMin by rememberSaveable {
        mutableIntStateOf(
            when {
                orig != null -> orig.time
                rgSrc != null -> rgSrc.time
                pend != null -> pend.minute
                tplMode -> -1
                else -> java.time.LocalTime.now().let { it.hour * 60 + it.minute }
            }
        )
    }
    // 刷卡通知帶入：店家照你的叫法（沒有就銀行寫的），同一家店、金額一樣的照上次帶備註
    val pendShop = remember { pend?.let { d.pendShop(it, it.kind == tw.moneybook.app.PendKind.SPEND && !it.isInst) } }
    var note by rememberSaveable { mutableStateOf(orig?.note ?: rgSrc?.note ?: po?.note ?: tpl?.note ?: pendShop?.note ?: "") }
    var shop by rememberSaveable { mutableStateOf(orig?.shop ?: rgSrc?.shop ?: po?.shop ?: tpl?.shop ?: pendShop?.shop ?: "") }
    // 銀行寫的：看得到、不能改，按「商店對錯了」拿掉（存檔前可以復原）
    var bankShop by rememberSaveable { mutableStateOf(orig?.bankShop ?: rgSrc?.bankShop ?: pendShop?.bankShop ?: "") }
    // 這筆是哪則刷卡通知來的（待確認「改一下」、或刷卡通知記的那一筆）：右上角信用卡圖示點開看
    val notiSrc = pend?.mainSrc ?: orig?.noti
    // 打開時銀行寫的商店：按了「商店對錯了」存檔前都能「復原」成這個
    val bank0 = orig?.bankShop ?: rgSrc?.bankShop ?: pendShop?.bankShop ?: ""
    val bankRemoved = bankShop.isEmpty() && bank0.isNotEmpty()
    var shopFocused by remember { mutableStateOf(false) }
    var tagsText by rememberSaveable { mutableStateOf((orig?.tags ?: rgSrc?.tags ?: po?.tags ?: tpl?.tags ?: pend?.let { listOf(CARD_NOTI_TAG) })?.joinToString("\n") ?: "") }
    // 刷卡通知寫「分 N 期」的：帶好期數
    var inst by rememberSaveable { mutableIntStateOf(if (rgSrc != null) rgSrc.instTotal else if (pend != null && pend.isInst) pend.inst else 1) }
    // 分期已經繳了幾期（使用者 12/8，草圖 ci-out/loan_inst.png ①）
    var instPaid by rememberSaveable { mutableIntStateOf(rgFirst?.let { (it.instIndex - 1).coerceAtLeast(0) } ?: 0) }
    // 整組重新編輯：手續費、優惠在第 1 期（已經繳過第 1 期就沒有）
    var fee by rememberSaveable { mutableLongStateOf(orig?.fee ?: rgList.firstOrNull { it.instIndex == 1 }?.fee ?: 0L) }
    var discount by rememberSaveable { mutableLongStateOf(orig?.discount ?: rgList.firstOrNull { it.instIndex == 1 }?.discount ?: 0L) }
    // 報銷：reimbFull = 一個人、全額（金額跟著實付走）；否則用 reimbJson 存多個對象
    val origItems = remember { orig?.items ?: emptyList() }
    var reimbOn by rememberSaveable { mutableStateOf(origItems.isNotEmpty()) }
    var reimbFull by rememberSaveable {
        mutableStateOf(origItems.isEmpty() || (origItems.size == 1 && origItems[0].amount >= (orig?.paid ?: 0L)))
    }
    var reimbWho by rememberSaveable { mutableStateOf(origItems.singleOrNull()?.who ?: "") }
    var reimbJson by rememberSaveable { mutableStateOf(ReimbCodec.encode(origItems)) }
    // 外幣：買賣外幣時「另一邊」的金額（買＝收到的外幣、賣＝收到的台幣）、有沒有手動改過；外幣消費用的匯率（這一筆自己的）
    var otherText by rememberSaveable {
        mutableStateOf(
            when {
                orig == null -> ""
                origPlan?.mode == FxMode.BUY -> fxExpr(orig.fxAmount, origDec)
                origPlan?.mode == FxMode.SELL -> orig.amount.toString()
                else -> ""
            }
        )
    }
    var otherTouched by rememberSaveable { mutableStateOf(origPlan?.mode == FxMode.BUY || origPlan?.mode == FxMode.SELL) }
    var rateUser by rememberSaveable {
        mutableStateOf(
            if (orig != null && (origPlan?.mode == FxMode.SPEND || origPlan?.mode == FxMode.SAME))
                impliedRate(orig.amount, orig.fxAmount, origDec)?.let { rateText(it) } ?: ""
            else ""
        )
    }
    var rateUserCode by rememberSaveable { mutableStateOf(origPlan?.acc?.currency ?: "") }
    // 台幣帳戶刷外幣：外幣金額、幣別、是否還沒請款（見 FxSpendDialog）；金額欄位放預估或實際請款的台幣
    var fxsCur by rememberSaveable { mutableStateOf(orig?.fxSpendCur ?: if (pendFxs) pend!!.cur else "") }
    var fxsMinor by rememberSaveable { mutableStateOf(orig?.fxSpendAmount ?: if (pendFxs) pend!!.amount else 0L) }
    var fxsPending by rememberSaveable { mutableStateOf(orig?.fxPending ?: pendFxs) }
    // 欠款：別人先墊、我還沒付（見 Debt.kt）；開了就沒有帳戶，還款時才動帳戶。已經有還款記錄的不能改回一般、金額不能改
    // 欠款：別人先幫我付的部分，每個人一項（名單在「報銷／欠款」頁編輯，見 ReimbEditPage）；帳戶只扣剩下我自己付的。
    // 全部都是別人先付時沒有帳戶。已經有還款記錄的不能改金額
    var debtJson by rememberSaveable { mutableStateOf(tw.moneybook.app.DebtCodec.encode(orig?.debtItems ?: emptyList())) }
    val debtList = if (type == TxType.EXPENSE && !tplMode) tw.moneybook.app.DebtCodec.decode(debtJson) else emptyList()
    val debtOn = debtList.isNotEmpty()
    val debtLocked = orig?.debtItems?.any { it.pays.isNotEmpty() || it.done } == true
    // 欠款有還款／抵銷紀錄的人：改金額被擋時可以「前往刪除」
    val lockedWho = orig?.debtItems?.filter { it.pays.isNotEmpty() || it.done }?.map { it.who.trim() }?.filter { it.isNotEmpty() }?.distinct() ?: emptyList()
    // 在「報銷／欠款」頁按完成時選了互相抵銷的人（一行一個），存檔時才抵
    var offsetWho by rememberSaveable { mutableStateOf("") }
    var noteFocused by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf("") }
    // 整組重新編輯按儲存時要提醒的（見 InstRegroupWarnDialog）
    var rgWarns by remember { mutableStateOf(emptyList<tw.moneybook.app.InstWarn>()) }
    var saved by remember { mutableStateOf(false) }
    // 事後改卡：要問「以後也記到這張嗎」的那則通知
    var relearnSrc by remember { mutableStateOf<NotiSrc?>(null) }
    val focus = LocalFocusManager.current
    // 系統鍵盤直接蓋在畫面上，不要把畫面往上推（備註在最上面，不會被蓋到）
    val hostContext = LocalContext.current
    DisposableEffect(Unit) {
        var c = hostContext
        while (c is ContextWrapper && c !is Activity) c = c.baseContext
        val window = (c as? Activity)?.window
        val old = window?.attributes?.softInputMode
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)
        onDispose { if (window != null && old != null) window.setSoftInputMode(old) }
    }


    // 金額要先知道才能判斷是不是全部別人先付；用目前輸入的數字粗估（外幣帳戶不能記欠款，所以這裡不用換算）
    val debtAll = debtOn && ((debtList.size == 1 && debtList[0].amount <= 0L) || debtList.sumOf { it.amount } >= (Calc.eval(expr) - discount + fee).coerceAtLeast(1L))
    val plan = d.fxPlan(type, if (debtAll) null else accId, if (type == TxType.TRANSFER) toAccId else null)
    val fxAcc = plan.acc
    val dec = fxAcc?.cur?.decimals ?: 0
    // 計算機輸入的是外幣（消費、賣出、同幣別轉帳）還是台幣（一般記帳、買外幣付出的台幣）
    val keyIsFx = plan.mode == FxMode.SPEND || plan.mode == FxMode.SELL || plan.mode == FxMode.SAME
    val keyVal = if (keyIsFx) Calc.evalMinor(expr, dec) else Calc.eval(expr)
    val rate: Double? = fxAcc?.let { a ->
        (if (rateUserCode == a.currency) rateUser.toDoubleOrNull()?.takeIf { it > 0.0 } else null) ?: d.rateOf(a.currency)
    }
    val other: Long? = when (plan.mode) {
        FxMode.BUY -> parseFx(otherText, dec)
        FxMode.SELL -> otherText.filter { it.isDigit() }.toLongOrNull()
        else -> null
    }
    // amount 一律是台幣（統計用）；fxMinor 是外幣帳戶實際增減的外幣金額
    val amount: Long = when (plan.mode) {
        FxMode.SPEND, FxMode.SAME -> if (rate != null) fxToTwd(keyVal, dec, rate) else 0L
        FxMode.SELL -> other ?: 0L
        else -> keyVal
    }
    val fxMinor: Long = when (plan.mode) {
        FxMode.SPEND, FxMode.SAME, FxMode.SELL -> keyVal
        FxMode.BUY -> other ?: 0L
        else -> 0L
    }
    val hasValue = when (plan.mode) {
        FxMode.NONE -> amount > 0
        FxMode.SPEND, FxMode.SAME -> keyVal > 0 && rate != null
        FxMode.BUY -> keyVal > 0 && fxMinor > 0
        FxMode.SELL -> keyVal > 0 && amount > 0
        FxMode.UNSUPPORTED -> false
    }
    val implied: Double? = when (plan.mode) {
        FxMode.BUY -> impliedRate(keyVal, fxMinor, dec)
        FxMode.SELL -> impliedRate(amount, keyVal, dec)
        else -> null
    }
    val fromFx = !debtAll && accId?.let { d.accMap[it] }?.isForeign == true
    // 選的帳戶是外幣帳戶（不管有沒有欠款）
    val fromFxAcc = accId?.let { d.accMap[it] }?.isForeign == true
    val pending = Calc.pending(expr, if (keyIsFx) dec else 0)
    val divZero = Calc.divZero(expr)
    val tags = tagsText.split('\n').map { it.trim() }.filter { it.isNotEmpty() }
    val effDiscount = if (type == TxType.EXPENSE) discount else 0L
    val actual = when (type) {
        TxType.EXPENSE -> (amount - effDiscount + fee).coerceAtLeast(0L)
        TxType.INCOME -> (amount - fee).coerceAtLeast(0L)
        TxType.TRANSFER -> amount + fee
    }
    val reimbItems: List<ReimbItem> = when {
        type != TxType.EXPENSE || !reimbOn -> emptyList()
        reimbFull -> listOf((origItems.singleOrNull() ?: ReimbItem("", 0L)).copy(who = reimbWho.trim(), amount = actual))
        // 上限跟著目前的金額走：先填報銷、後填金額時，金額還是 0，不能先把報銷金額截成 0
        else -> ReimbCodec.decode(reimbJson).map { if (amount + fee > 0L && it.pays.isEmpty() && !it.closed) it.copy(amount = it.amount.coerceAtMost(amount + fee)) else it }
    }
    // 信用卡的入帳月份：記在（轉帳是「從」）設了結帳日的信用卡才有
    val cardAcc = accId?.let { d.accMap[it] }?.takeIf { !debtAll && it.type == tw.moneybook.app.AccountType.CARD && it.statementDay in 1..31 && !tplMode }
    var billMonth by rememberSaveable { mutableIntStateOf(orig?.billMonth ?: rgFirst?.billMonth ?: 0) }
    val billAuto: java.time.YearMonth? = cardAcc?.let { tw.moneybook.app.autoBillMonth(it.statementDay, LocalDate.ofEpochDay(day)) }
    val billManual = tw.moneybook.app.billMonthFromCode(billMonth)
    val billEff: java.time.YearMonth? = billAuto?.let { billManual ?: it }
    // 和自動算的一樣就當作沒指定（存 0）
    val billSet = if (billAuto != null && billManual != null && billManual != billAuto) billMonth else 0
    val cat = catId?.let { d.catMap[it] }
    val parent = cat?.let { d.topOf(it) }
    // 預算外：0＝跟著分類、1＝這筆預算外、2＝這筆算預算（見 Budget.kt）；和分類預設一樣時存 0
    var budgetOut by rememberSaveable { mutableIntStateOf(orig?.budgetOut ?: rgSrc?.budgetOut ?: 0) }
    // 退款：記在「不算收入」分類的收入可以選退的是哪一筆支出（選填，見 Refund.kt）
    var refundOf by rememberSaveable { mutableLongStateOf(orig?.refundOf ?: pend?.let { d.pendRefundOf(it, pendCard)?.id } ?: 0L) }
    // 預估金額（預先授權記的，還沒請款）：只有支出
    var est by rememberSaveable { mutableStateOf(orig?.est ?: (pend?.kind == tw.moneybook.app.PendKind.PREAUTH)) }
    val estChip = type == TxType.EXPENSE && !tplMode && (orig?.est == true || pend?.kind == tw.moneybook.app.PendKind.PREAUTH)
    val refundOn = type == TxType.INCOME && !tplMode && d.catNoIncome(catId)
    val catOut = d.categoryOutOfBudget(catId)
    // 預購（草圖 ci-out/preorder_plan.png ①）：支出、日期選以後才有「預購」；開著就存成預購（不動帳戶、從那個月的預算先扣）
    var pre by rememberSaveable { mutableStateOf(poMode == "new" || poMode == "edit") }
    val preChip = type == TxType.EXPENSE && !tplMode && orig == null && regroup == null && pend == null && !poBuy && (day > todayEp || poMode == "edit" || poMode == "new")
    val preEff = pre && preChip
    val outEff = when (budgetOut) { 1 -> true; 2 -> false; else -> catOut }
    // 外幣消費：一般（非外幣、非投資）帳戶的支出才有，分期不支援
    val fxsAcc = accId?.let { d.accMap[it] }
    // 欠款沒有帳戶，也可以是外幣欠款（朋友先墊外幣）
    val fxsEligible = !tplMode && type == TxType.EXPENSE && plan.mode == FxMode.NONE &&
        (debtAll || (fxsAcc != null && !fxsAcc.isForeign && fxsAcc.type != tw.moneybook.app.AccountType.INVEST)) &&
        inst <= 1 && (orig == null || orig.instTotal <= 1) && !(debtLocked && debtOn)
    val fxsOn = fxsEligible && fxsCur.isNotEmpty() && fxsMinor > 0L
    val targetOk = when (type) {
        TxType.TRANSFER -> accId != null && toAccId != null && accId != toAccId
        else -> catId != null
    }
    val canSave = !divZero && if (tplMode) targetOk else hasValue && targetOk
    // 必填：按「完成」才檢查，照畫面由上到下只標第一個沒填好的（見 Need.kt）
    val tries = rememberNeedTries()
    // 欠款有還款／抵銷紀錄時改了金額：存不進去（saveTxn 會留原本的），「儲存並前往」時不算沒填好
    val lockedAmt = debtLocked && debtOn && amount != orig?.amount
    // 用 === 比對是不是這一個，所以要 remember 同一個物件，不能每次重建
    val lockedNeed = remember { Need("amount", "已有還款或抵銷紀錄，金額不能改；要改請先刪掉那筆紀錄") }
    val need = firstNeed(
        when {
            targetOk -> null
            type == TxType.TRANSFER -> Need("target", if (accs.size < 2) "轉帳需要至少兩個帳戶，可以到「我的 → 帳戶管理」新增" else "請選擇兩個不同的帳戶")
            else -> Need("target", "請選擇分類")
        },
        if (type == TxType.TRANSFER && plan.mode == FxMode.UNSUPPORTED) Need("target", "不同幣別的外幣帳戶之間不能直接轉帳，請先換回台幣，再買另一種外幣") else null,
        if (divZero) Need("amount", "不能除以 0") else null,
        if (tplMode) null else when {
            (plan.mode == FxMode.BUY || plan.mode == FxMode.SELL) && keyVal > 0 && !hasValue ->
                Need("other", if (plan.mode == FxMode.BUY) "請輸入收到的外幣金額" else "請輸入收到的台幣金額")
            (plan.mode == FxMode.SPEND || plan.mode == FxMode.SAME) && keyVal > 0 && rate == null -> Need("rate", "請先設定匯率（點金額下面的字）")
            !hasValue -> Need("amount", if (plan.mode == FxMode.BUY || plan.mode == FxMode.SELL) "請輸入付出的金額" else "請先輸入金額")
            lockedAmt -> lockedNeed
            !debtLocked && debtOn && debtList.sumOf { it.amount } > actual -> Need("amount", "欠款合計 ${formatMoney(debtList.sumOf { it.amount })} 超過實付，請到「報銷／欠款」改小一點")
            else -> null
        },
    )
    // 預購：日期要是明天以後、只能台幣（外幣帳戶的消費等真的買了再記）
    val preNeed = when {
        !preEff -> null
        day <= todayEp -> Need("pre", "預購要選明天以後的日期")
        plan.mode != FxMode.NONE -> Need("pre", "預購只能記台幣，外幣的等真的買了再記")
        else -> null
    }
    val needAll = need ?: preNeed
    val nv = NeedView(needAll, tries.count)

    // 先填欠款、後填金額：只有一個人、金額是 0 時就是整筆
    val debtEff = if (debtList.size == 1 && debtList[0].amount <= 0L && debtList[0].pays.isEmpty()) listOf(debtList[0].copy(amount = actual)) else debtList
    // 選了抵銷、而且現在還是兩邊都有的人（之後改了金額或名單就重新算）
    val offsets = if (type == TxType.EXPENSE && !tplMode && offsetWho.isNotEmpty()) {
        val picked = offsetWho.split('\n').toSet()
        // 報銷照存檔時一樣封頂，預覽的金額才會和實際抵的一樣
        tw.moneybook.app.sameTxnOffsets(tw.moneybook.app.capReimbItems(amount + fee, reimbItems), debtEff).filter { it.who in picked }
    } else emptyList()

    fun draft() = TxnDraft(
        type = type, amount = amount,
        categoryId = if (type == TxType.TRANSFER) null else catId,
        accountId = if (debtAll) null else accId,
        toAccountId = if (type == TxType.TRANSFER) toAccId else null,
        day = day, note = note.trim(), tags = tags, time = if (tplMode) -1 else timeMin,
        installments = if (orig == null && type == TxType.EXPENSE && !debtOn) inst else 1,
        instPaid = if (inst > 1) instPaid else 0,
        fee = fee,
        discount = effDiscount,
        reimbItems = reimbItems,
        fxAmount = fxMinor,
        billMonth = billSet,
        fxSpendAmount = if (fxsOn) fxsMinor else 0L,
        fxSpendCur = if (fxsOn) fxsCur else "",
        fxPending = fxsOn && fxsPending,
        debtItems = debtEff,
        budgetOut = if (type == TxType.EXPENSE) budgetOut else 0,
        offsetWho = offsets.map { it.who },
        noti = if (orig == null) pend?.mainSrc else null,
        refundOf = if (refundOn) refundOf else 0L,
        est = estChip && est,
        shop = if (type == TxType.TRANSFER) "" else shop.trim(),
        bankShop = if (type == TxType.TRANSFER) "" else bankShop,
    )

    val initialDraft = remember { draft() }
    val initialPre = remember { pre }
    val initialName = remember { tplName }
    val initialIcon = remember { tplIcon }
    val dirty = draft() != initialDraft || pre != initialPre || (tplMode && (tplName != initialName || tplIcon != initialIcon))
    // 前往紀錄時算不算有沒存的修改：欠款鎖住時金額本來就存不進去，改了也不算
    // （一人・全額的報銷金額跟著金額走，也不算；存檔時會照原本的金額封頂）
    fun lockedNorm(x: TxnDraft) = if (debtLocked && type == TxType.EXPENSE) {
        x.copy(amount = 0L, offsetWho = emptyList(), reimbItems = if (reimbFull) x.reimbItems.map { it.copy(amount = 0L) } else x.reimbItems)
    } else x
    val goDirty = lockedNorm(draft()) != lockedNorm(initialDraft)
    var goWho by remember { mutableStateOf<String?>(null) }
    var goPending by remember { mutableStateOf<String?>(null) }
    fun goRecords(who: String) {
        if (saved) return
        if (goDirty) goWho = who
        else {
            saved = true
            onGoRecords(who)
        }
    }

    fun applyTemplate(tp: tw.moneybook.app.Template) {
        if (tp.amount > 0) expr = tp.amount.toString()
        tp.categoryId?.let { c -> if (d.catMap[c] != null) catId = c }
        tp.accountId?.let { a -> if (d.accMap[a]?.hidden == false) accId = a }
        if (tp.note.isNotBlank()) note = tp.note
        if (tp.shop.isNotBlank()) shop = tp.shop
        if (tp.tags.isNotEmpty()) tagsText = tp.tags.joinToString("\n")
        showTpl = false
    }

    /** 儲存；成功回傳 true。relearn：事後改卡問過了（true＝以後都記到這張、false＝只改這一筆），null＝還沒問 */
    fun doSave(relearn: Boolean? = null, rgOk: Boolean = false): Boolean {
        // 快速連點時，換頁動畫還沒結束、畫面還能點，不能重複儲存
        if (saved) return true
        if (needAll != null) {
            tries.count++
            return false
        }
        // 預購：存成預購清單的一筆（修改就是改那一筆）
        if (preEff) {
            saved = true
            val dr = draft()
            vm.savePreorder(
                if (poMode == "edit") po?.id else null,
                tw.moneybook.app.Preorder(
                    id = 0L, bookId = 0L, amount = dr.amount, categoryId = dr.categoryId, accountId = dr.accountId, day = dr.day,
                    note = dr.note, shop = dr.shop, tags = dr.tags, created = todayEp,
                ),
            )
            onClose()
            return true
        }
        if (tplMode) {
            if (tplName.isBlank()) {
                dialog = "tplname"
                return false
            }
            saved = true
            vm.saveTemplate(tplId, tplName.trim(), draft(), tplIcon)
            vm.toast("常用記帳已儲存")
        } else if (regroup != null) {
            // 分期整組重新編輯：有期數另外改過，先跳通知逐期列出來（只提醒、不擋；使用者 12/12）
            if (!rgOk) {
                val w = d.instRegroupWarns(rgList, draft())
                if (w.isNotEmpty()) {
                    rgWarns = w
                    dialog = "rgwarn"
                    return false
                }
            }
            // 整組換成照這裡重新拆的（可以復原）
            saved = true
            vm.regroupInst(regroup, draft())
        } else {
            // 刷卡通知記的那一筆改成別張信用卡：先問以後這種通知要不要也記到這張
            val ask = if (relearn == null && orig != null) d.relearnAsk(orig, draft().accountId) else null
            if (ask != null) {
                relearnSrc = ask
                dialog = "relearn"
                return false
            }
            saved = true
            val dr = draft()
            vm.saveTxn(editId, dr)
            if (pendId != null) vm.savedTxnId?.let { vm.pendSaved(pendId, it) }
            // 買了（或修改預購時把「預購」關掉）：記成一般的一筆，那筆預購算買了
            if (po != null && (poBuy || poMode == "edit")) vm.savedTxnId?.let { vm.preorderBought(po.id, it) }
            if (relearn == true) relearnSrc?.let { s -> dr.accountId?.let { vm.relearnCard(s, it) } }
        }
        onClose()
        return true
    }

    fun tryClose() {
        when {
            noteFocused -> focus.clearFocus()
            dirty -> dialog = "unsaved"
            else -> onClose()
        }
    }

    BackHandler { tryClose() }
    SideEffect { reportDirty(dirty && !saved) }

    // 買賣外幣：另一邊的金額沒有手動改過，就依匯率帶入（有輸入付出金額、也有匯率時）
    LaunchedEffect(plan.mode, keyVal, rate) {
        if (!otherTouched && (plan.mode == FxMode.BUY || plan.mode == FxMode.SELL)) {
            if (keyVal <= 0L) otherText = ""
            else if (rate != null) otherText = if (plan.mode == FxMode.BUY) fxPlain(twdToFx(keyVal, dec, rate), dec) else fxToTwd(keyVal, dec, rate).toString()
        }
    }
    // 外幣帳戶轉出／消費：沒有手續費、優惠、分期（報銷可以：金額用換算的台幣）
    LaunchedEffect(fromFx) { if (fromFx) { fee = 0L; discount = 0L } }
    LaunchedEffect(plan.mode) { if (plan.mode == FxMode.SPEND) inst = 1 }

    fun setType(t: TxType) {
        if (t == type) return
        type = t
        offsetWho = ""
        catId = defaultCat(d, t)
        if (t != TxType.EXPENSE) inst = 1
    }

    // 版面：直拿照舊（欄位在上、金額和計算機鍵盤在下）。寬版時記一筆是旁邊的一條面板（見 Wide.kt），
    // 也是同樣的排法；面板矮（橫拿的手機）時鍵盤矮一點，上面的欄位放不下就往上捲（使用者 12/13，草圖 ci-out/land_edit_panel.png ②）
    val editHeader: @Composable ColumnScope.(Boolean) -> Unit = { compact ->
        // 標題列
        Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 0.dp else 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { tryClose() }) { Icon(Icons.Filled.Close, contentDescription = "關閉") }
            Spacer(Modifier.weight(1f))
            // 整組重新編輯：只能是分期的支出，不能換類型
            if (regroup != null) Text("整組重新編輯", style = MaterialTheme.typography.titleMedium)
            else PillSegment(
                listOf("支出", "收入", "轉帳"),
                when (type) { TxType.EXPENSE -> 0; TxType.INCOME -> 1; TxType.TRANSFER -> 2 },
                { i -> setType(listOf(TxType.EXPENSE, TxType.INCOME, TxType.TRANSFER)[i]) },
            )
            Spacer(Modifier.weight(1f))
            // 刷卡通知記的、連過銀行寫的商店：信用卡圖示，點了看通知寫了什麼；商店拿掉了（還沒存）變灰
            if (notiSrc != null || ((bankShop.isNotEmpty() || bankRemoved) && type != TxType.TRANSFER)) {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).background(if (bankRemoved) cute.sub.copy(alpha = 0.15f) else cute.soft)
                        .clickable { focus.clearFocus(); dialog = "noti" }
                        .semantics { contentDescription = "刷卡通知寫的"; if (bankRemoved) stateDescription = "商店已拿掉" },
                    contentAlignment = Alignment.Center,
                ) {
                    CompositionLocalProvider(LocalContentColor provides if (bankRemoved) cute.sub else MaterialTheme.colorScheme.primary) { IconGlyph("vec:card", 20.sp) }
                }
            } else if (orig == null && !(tplMode && tplId != null)) {
                Spacer(Modifier.width(40.dp))
            }
            if (orig != null || (tplMode && tplId != null)) {
                // 刪除是紅色的（記錄和常用記帳都一樣）
                IconButton(onClick = { dialog = "delete" }) { Icon(Icons.Filled.Delete, contentDescription = "刪除", tint = cute.expense) }
                // •••：目前只有「設成固定扣款」（一般的支出才有）
                if (orig != null && orig.type == TxType.EXPENSE && !orig.adjust && orig.instTotal <= 1 && orig.debtItems.isEmpty()) {
                    var more by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { more = true }) { Icon(AppIcons.More, contentDescription = "更多") }
                        androidx.compose.material3.DropdownMenu(more, { more = false }) {
                            DropdownMenuItem(text = { Text("設成固定扣款") }, onClick = { more = false; onMakeSub(orig.id) })
                        }
                    }
                }
            } else {
                Spacer(Modifier.width(8.dp))
            }
        }
    }
    val editFields: @Composable ColumnScope.(Boolean) -> Unit = { compact ->
        // 整組重新編輯：說明整組會換掉、金額是分期總額（草圖 ci-out/inst_manage.png ②）
        if (rgFirst != null) {
            val a = rgList.minOf { it.instIndex }
            val b = rgList.maxOf { maxOf(it.instIndex, it.instTo) }
            val per = tw.moneybook.app.instPerAmount(rgList)
            Column(
                Modifier.fillMaxWidth().padding(bottom = 8.dp).clip(RoundedCornerShape(14.dp)).background(cute.soft)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text("整組 ${rgList.size} 筆（第 $a～$b 期）會照這裡重新拆，存了可以復原", style = MaterialTheme.typography.bodySmall)
                Text(
                    if (a > 1 && per != null) "金額是分期總額（照每期 ${tw.moneybook.app.formatMoney(per)} 推回來的，跟帳單不一樣可以改）；日期是第 $a 期那天"
                    else "金額是分期總額；日期是第 $a 期那天",
                    style = MaterialTheme.typography.bodySmall, color = cute.sub,
                )
            }
        }
        // 備註：放在上面，鍵盤開關時不會跟著移動
        val noteField: @Composable (Modifier) -> Unit = { m ->
            OutlinedTextField(
                value = note,
                onValueChange = { note = it.take(300) },
                placeholder = { Text("備註（選填）") },
                leadingIcon = { IconGlyph("vec:pencil", 18.sp) },
                minLines = 1,
                maxLines = if (noteFocused) 3 else 1,
                shape = RoundedCornerShape(18.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Default),
                trailingIcon = if (noteFocused) {
                    { TextButton(onClick = { focus.clearFocus() }) { Text("完成") } }
                } else null,
                modifier = m.onFocusChanged { noteFocused = it.isFocused },
            )
        }
        if (type != TxType.TRANSFER) {
            // 店家（選填）和備註同一列，店家約 4 成寬；點店家格時店家變一整列、下面是用過的店家，備註到下一列。
            // 店家可以往左收成一個小圓鈕，收起來或打開存在設定裡（記一筆、修改、常用記帳共用）
            val shopOpen = d.prefs.shopOpen
            ShopNoteRow(wide = shopOpen && shopFocused, folded = !shopOpen, modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                if (shopOpen) {
                    ShopBox(
                        shop, { shop = it.replace("\n", "").take(40) }, shopFocused, { shopFocused = it },
                        onDone = { focus.clearFocus() }, onFold = { vm.setShopOpen(false) }, modifier = Modifier.layoutId("shop"),
                    )
                } else {
                    Box(
                        Modifier.layoutId("shop").size(44.dp).clip(CircleShape).background(cute.soft.copy(alpha = 0.6f))
                            .clickable { vm.setShopOpen(true) }.semantics { contentDescription = "打開店家" },
                        contentAlignment = Alignment.Center,
                    ) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph("vec:shop", 18.sp) }
                    }
                }
                // 點店家格：用過的店家，打字時跟著篩選，點一下填上
                if (shopOpen && shopFocused) {
                    // 選了分類：先列這個分類用過的店家，再列同大分類的，最後其他
                    val sugg = remember(d, catId) { d.shopSuggestions(catId) }
                    // 店家是照銀行寫的帶進來的（還沒改過）：不拿它篩選，不然用過的店家全被篩掉（使用者 12/8：刷卡記的不會建議店家）
                    val typed = if (bankShop.isNotEmpty() && shop.trim() == bankShop.trim()) "" else shop
                    SuggestRow("用過的店家", filterSuggestions(sugg, typed).filter { it != shop.trim() }.take(8), shop, { s -> shop = s; focus.clearFocus() }, Modifier.layoutId("sugg"))
                }
                noteField(Modifier.layoutId("note"))
            }
        } else {
            noteField(Modifier.fillMaxWidth().padding(bottom = 8.dp))
        }
        // 點備註時：這個分類用過 2 次以上的備註，打字時跟著篩選，點一下填上
        if (noteFocused) {
            val sugg = remember(d, catId, type) { d.noteSuggestions(if (type == TxType.TRANSFER) null else catId, type) }
            SuggestRow("常用備註", filterSuggestions(sugg, note).take(8), note, { s -> note = s; focus.clearFocus() }, Modifier.padding(bottom = 8.dp))
        }

        // 分類或轉帳帳戶
        Box((if (compact) Modifier.height(140.dp) else Modifier.weight(1f)).fillMaxWidth().needFrame(nv, "target", RoundedCornerShape(16.dp))) {
            if (type == TxType.TRANSFER) {
                // 買賣外幣時多一列「收到」的輸入，各列縮小一點；螢幕還是放不下就可以往下捲
                val tight = (plan.mode == FxMode.BUY || plan.mode == FxMode.SELL) && fxAcc != null
                val tbal = remember(d) { d.balances() }
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(if (tight) 6.dp else 10.dp)) {
                    AccountPick("從", accId?.let { d.accMap[it] }?.let { accLabel(it) } ?: "選擇帳戶", compact = tight,
                        balance = accId?.let { d.accMap[it] }?.let { it.fmt(tbal[it.id] ?: 0L) }) { dialog = "from" }
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides cute.sub) { IconGlyph("vec:down", if (tight) 18.sp else 22.sp) }
                    }
                    AccountPick("轉到", toAccId?.let { d.accMap[it] }?.let { accLabel(it) } ?: "選擇帳戶", compact = tight,
                        balance = toAccId?.let { d.accMap[it] }?.let { it.fmt(tbal[it.id] ?: 0L) }) { dialog = "to" }
                    if (tight && fxAcc != null) {
                        val buy = plan.mode == FxMode.BUY
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 點了跳出小算盤（買＝收到的外幣、可以有小數；賣＝收到的台幣）
                        AmountField(
                            otherText,
                            { v -> otherTouched = true; otherText = v },
                            if (buy) "收到的外幣（${fxAcc.currency}）" else "收到的台幣",
                            if (buy) "收到的外幣（${fxAcc.currency}）" else "收到的台幣",
                            Modifier.weight(1f),
                            prefix = if (buy) fxAcc.cur.symbol.trim() else tw.moneybook.app.Money.twd,
                            dec = if (buy) dec else 0,
                            error = nv.on("other"),
                            maxDigits = if (buy) 11 else 10,
                        )
                        if (rate != null) {
                            SoftButton("依匯率算", { otherTouched = false; focus.clearFocus() }, compact = true)
                        }
                        }
                    }
                    nv.Message("other")
                    if (plan.mode == FxMode.UNSUPPORTED && !nv.on("target")) {
                        Text("不同幣別的外幣帳戶之間不能直接轉帳，請先換回台幣，再買另一種外幣。", style = MaterialTheme.typography.bodySmall, color = cute.expense)
                    }
                    if (accs.size < 2 && !nv.on("target")) {
                        Text("轉帳需要至少兩個帳戶，可以到「我的 → 帳戶管理」新增。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                }
            } else {
                Column {
                    // 大分類：上方的小膠囊；「⭐ 常用」也是一個大分類
                    val tops = d.topCategories(type)
                    val tpls = if (!tplMode && orig == null) d.templates.filter { it.type == type } else emptyList()
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                        if (tpls.isNotEmpty()) {
                            item { CuteChip("常用", showTpl, { showTpl = true }, icon = "vec:star") }
                        }
                        items(tops, key = { it.id }) { c ->
                            CuteChip(iconLabel(c.emoji, c.name), !showTpl && parent?.id == c.id, { catId = c.id; showTpl = false })
                        }
                    }
                    if (showTpl) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(tpls, key = { it.id }) { tp ->
                                val tc = tp.categoryId?.let { d.catMap[it] }
                                Column(
                                    Modifier.clip(RoundedCornerShape(16.dp)).clickable { applyTemplate(tp) }.padding(vertical = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    CatBubble(tp.icon.ifEmpty { tc?.emoji ?: "img:ui_favorite" }, tc?.color ?: 1, 46.dp)
                                    Text(tp.name, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 3.dp))
                                    if (tp.amount > 0) Text(formatMoney(tp.amount), style = MaterialTheme.typography.labelSmall, color = cute.sub)
                                }
                            }
                        }
                    } else {
                    // 子分類：下方的大圖示（第一格代表大分類本身）
                    val kids = parent?.let { d.childrenOf(it.id) } ?: emptyList()
                    val tiles = if (parent != null) listOf(parent) + kids else emptyList()
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(5),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        items(tiles, key = { it.id }) { c ->
                            val on = catId == c.id
                            val isParent = c.id == parent?.id
                            Column(
                                Modifier.clip(RoundedCornerShape(16.dp))
                                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
                                    .clickable { catId = c.id }
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CatBubble(c.emoji, c.color, 46.dp)
                                Text(
                                    if (isParent && kids.isNotEmpty()) "不細分" else c.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (on) cute.ink else cute.sub,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = 3.dp),
                                )
                            }
                        }
                    }
                    }
                }
            }
        }

        nv.Message("target")

        // 不算收入的分類：退的是哪一筆（選填）
        if (refundOn) {
            val r = refundOf.takeIf { it != 0L }?.let { d.txnMap[it] }
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(12.dp)).background(cute.soft)
                    .clickable { dialog = "refund" }.padding(horizontal = 12.dp, vertical = 8.dp)
                    .semantics { contentDescription = "退的是哪一筆" },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("退的是哪一筆（選填）", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                    Text(
                        r?.let { d.refundLabel(it) + (it.categoryId?.let { c -> d.catMap[c]?.name }?.let { n -> "（$n）" } ?: "") } ?: "點這裡選",
                        style = MaterialTheme.typography.bodyMedium, color = if (r != null) cute.ink else cute.sub, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Text("›", style = MaterialTheme.typography.titleMedium, color = cute.sub)
            }
            Text(
                if (r != null) "統計時從${r.categoryId?.let { d.catMap[it]?.name } ?: "那筆的分類"}扣掉這筆退款" else "不選也可以存：只是不算收入，不會從支出扣",
                style = MaterialTheme.typography.labelSmall, color = cute.sub, modifier = Modifier.padding(start = 4.dp, top = 2.dp),
            )
        }

        // 預購：開著時寫清楚會怎麼算；買了：寫原本的預估
        if (preEff) {
            val dt = LocalDate.ofEpochDay(day)
            Text(
                "預購：先從 ${dt.monthValue} 月的預算扣掉，不動帳戶、不出現在明細；${dt.monthValue}/${dt.dayOfMonth} 會問你買了沒",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        } else if (poBuy && po != null) {
            Text(
                "買了預購「${d.preorderName(po)}」（預估 ${formatMoney(po.amount)}）：金額照實際的改，存好後預留的拿掉",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 4.dp, top = 6.dp),
            )
        }
        nv.Message("pre")
        // 附加資訊
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (tplMode) CuteChip("名稱：" + tplName.ifBlank { "未命名" }, tplName.isNotBlank(), { dialog = "tplname" }, icon = "vec:pencil")
            if (tplMode) CuteChip(
                when { tplIcon.isEmpty() -> "圖示：跟分類一樣"; UserPics.isPic(tplIcon) -> "圖示：自己的"; else -> "圖示：換過了" },
                false, { dialog = "tplicon" }, icon = tplIcon.ifEmpty { cat?.emoji ?: "vec:star" },
            )
            if (!tplMode) CuteChip(dayLabel(day), false, { dialog = "date" }, icon = "vec:calendar")
            // 預購：日期選以後才出現，放在日期旁邊
            if (preChip) CuteChip("預購", preEff, { pre = !pre }, icon = "vec:clock")
            if (!tplMode) CuteChip(if (timeMin >= 0) tw.moneybook.app.formatTime(timeMin) else "未設定時間", false, { dialog = "time" }, icon = "vec:clock")
            if (type != TxType.TRANSFER && accs.isNotEmpty()) {
                if (debtAll) {
                    // 全部都是別人先付：不從任何帳戶扣
                    CuteChip("別人先付", false, {}, icon = "vec:wallet")
                } else {
                    val a = accId?.let { d.accMap[it] }
                    CuteChip(a?.let { accLabel(it) } ?: "帳戶", false, { dialog = "from" }, icon = "vec:wallet")
                }
            }
            if (billEff != null) {
                CuteChip(
                    "入帳 " + (if (billEff.year != LocalDate.now().year) "${billEff.year}/" else "") + "${billEff.monthValue}月",
                    billSet != 0, { dialog = "bill" }, icon = "vec:calendar",
                )
            }
            // 預算外：點一下切換；亮著＝這筆不算預算（分類預設不算預算時一進來就是亮的）
            if (type == TxType.EXPENSE && !tplMode) {
                CuteChip("預算外", outEff, {
                    budgetOut = if (outEff) (if (!catOut) 0 else 2) else (if (catOut) 0 else 1)
                }, color = LocalCute.current.out, onColor = LocalCute.current.onOut)
            }
            // 預先授權：金額是預估的，請款後點一下拿掉
            if (estChip) CuteChip(if (est) "預估金額" else "已請款", est, { est = !est })
            if (fxsEligible) {
                CuteChip(
                    if (fxsOn) "外幣 $fxsCur" + (if (fxsPending && !debtAll) "・待請款" else "") else "外幣",
                    fxsOn, { dialog = "fxs" }, icon = fxCoinIcon(if (fxsOn) fxsCur else ""),
                )
            }
            CuteChip(if (tags.isEmpty()) "新增標籤" else tags.joinToString(" ") { "#$it" }.take(16), tags.isNotEmpty(), { dialog = "tags" }, icon = "vec:tag")
            val feeLabel = when {
                fee > 0 && effDiscount > 0 -> "手續費・優惠"
                fee > 0 -> "手續費 ${formatMoney(fee)}"
                effDiscount > 0 -> "優惠 ${formatMoney(effDiscount)}"
                type == TxType.EXPENSE -> "手續費／優惠"
                else -> "手續費"
            }
            if (!fromFx) CuteChip(feeLabel, fee > 0 || effDiscount > 0, { dialog = "fee" }, icon = "vec:fee")
            // 報銷（別人要還我）和欠款（我要還別人）用同一顆按鈕，點進去切換
            if (type == TxType.EXPENSE && !tplMode) {
                val totalReimb = reimbItems.sumOf { it.effective }
                val debtSum = debtList.sumOf { it.amount }
                val reimbWord = if (reimbItems.isNotEmpty() && reimbItems.all { it.closed }) "已報銷" else "待報銷"
                CuteChip(
                    when {
                        reimbItems.isEmpty() && !debtOn -> "報銷／欠款"
                        reimbItems.isNotEmpty() && debtOn -> "$reimbWord ${formatMoney(totalReimb)}＋欠 ${formatMoney(debtSum)}"
                        debtOn -> if (debtList.size == 1 && debtSum >= actual) "欠 ${debtList[0].who}" else "欠款 ${formatMoney(debtSum)}" + if (debtList.size > 1) "・${debtList.size} 人" else ""
                        else -> {
                            val part = if (totalReimb != actual) " ${formatMoney(totalReimb)}" else ""
                            val people = if (reimbItems.size > 1) "・${reimbItems.size} 人" else ""
                            if (reimbItems.all { it.closed }) "已報銷$part" else "待報銷$part$people"
                        }
                    },
                    reimbItems.isNotEmpty() || debtOn,
                    { dialog = "reimb" },
                    icon = if (reimbItems.isNotEmpty() && !debtOn && reimbItems.all { it.closed }) "vec:check" else "vec:receipt",
                )
            }
            if (orig == null && type == TxType.EXPENSE && !tplMode && plan.mode != FxMode.SPEND && !debtOn) {
                CuteChip(if (inst > 1 && instPaid > 0) "分 $inst 期・已繳 $instPaid" else if (inst > 1) "分 $inst 期" else "分期", inst > 1, { dialog = "inst" }, icon = "vec:repeat")
            }
            if (orig == null && regroup == null && !tplMode && plan.mode == FxMode.NONE && !debtOn) CuteChip("存為常用", false, { dialog = "tpl" }, icon = "vec:star")
            // 點了：整組重新編輯／剩下的期數（使用者 12/12，草圖 ci-out/inst_manage.png ①）
            if (orig != null && orig.instTotal > 1) CuteChip(orig.instText() + " ›", false, { focus.clearFocus(); dialog = "instgroup" })
        }
        if (offsets.isNotEmpty()) {
            Text(
                "儲存時互相抵銷：" + offsets.joinToString("、") { "${it.who} ${formatMoney(it.amount)}" },
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
            )
        }

    }
    val editKeys: @Composable ColumnScope.(Boolean) -> Unit = { compact ->
        // 金額（貼在數字鍵盤正上方）
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
        CuteCard(
            Modifier.fillMaxWidth().needFrame(nv, "amount", RoundedCornerShape(24.dp)).needFrame(nv, "rate", RoundedCornerShape(24.dp)),
            padding = PaddingValues(horizontal = 16.dp, vertical = if (compact) 4.dp else 12.dp),
        ) {
            if (pending || fxsOn || (cat == null && type != TxType.TRANSFER)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (cat == null && type != TxType.TRANSFER) "請先選分類"
                        else if (fxsOn) formatFx(fxsMinor, fxsCur) +
                            (impliedRate(amount, fxsMinor, tw.moneybook.app.Currencies.of(fxsCur).decimals)?.let { " @ ${rateText(it)}" } ?: "") +
                            (if (debtAll) "（預估，還款時填實際台幣）" else if (fxsPending) "（預估，待請款）" else "（已請款）")
                        else "",
                        style = MaterialTheme.typography.labelLarge, color = cute.sub, modifier = Modifier.weight(1f),
                    )
                    if (divZero) Text("不能除以 0", style = MaterialTheme.typography.labelLarge, color = cute.expense)
                    else if (pending) Text("= " + (if (keyIsFx && fxAcc != null) formatFx(keyVal, fxAcc.currency) else formatMoney(keyVal)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            }
            Text(
                (if (keyIsFx && fxAcc != null) fxAcc.cur.symbol.trim() else tw.moneybook.app.Money.twd) + (if (expr.isEmpty()) "0" else Calc.pretty(expr)),
                style = if (compact) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.displaySmall,
                color = when (type) {
                    TxType.EXPENSE -> cute.expense
                    TxType.INCOME -> cute.income
                    TxType.TRANSFER -> cute.ink
                },
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth(),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 外幣：換算成台幣（消費）、成交匯率與收到的金額（買賣）
            when (plan.mode) {
                FxMode.SPEND, FxMode.SAME -> Text(
                    if (rate != null) "≈ ${formatMoney(amount)}（匯率 ${rateText(rate)}，點這裡改）" else "還沒有匯率，點這裡設定",
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth().clickable { dialog = "fxrate" }.padding(vertical = 2.dp),
                )
                FxMode.BUY -> if (fxAcc != null) Text(
                    "付出 ${formatMoney(keyVal)}　收到 ${formatFx(fxMinor, fxAcc.currency)}" + (implied?.let { "　匯率 ${rateText(it)}" } ?: rate?.let { "　目前匯率 ${rateText(it)}" } ?: "　還沒有匯率，請輸入收到的金額"),
                    style = MaterialTheme.typography.labelMedium, color = cute.sub, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(),
                )
                FxMode.SELL -> if (fxAcc != null) Text(
                    "賣出 ${formatFx(keyVal, fxAcc.currency)}　收到 ${formatMoney(amount)}" + (implied?.let { "　匯率 ${rateText(it)}" } ?: rate?.let { "　目前匯率 ${rateText(it)}" } ?: "　還沒有匯率，請輸入收到的金額"),
                    style = MaterialTheme.typography.labelMedium, color = cute.sub, textAlign = TextAlign.End, modifier = Modifier.fillMaxWidth(),
                )
                else -> {}
            }
            if (fee > 0 || effDiscount > 0) {
                val parts = ArrayList<String>()
                parts.add(if (type == TxType.TRANSFER) "轉帳 ${formatMoney(amount)}" else "金額 ${formatMoney(amount)}")
                if (effDiscount > 0) parts.add("− 優惠 ${formatMoney(effDiscount)}")
                if (fee > 0) parts.add((if (type == TxType.INCOME) "− " else "+ ") + "手續費 ${formatMoney(fee)}")
                val label = when (type) {
                    TxType.EXPENSE -> "實付"
                    TxType.INCOME -> "實收"
                    TxType.TRANSFER -> "共扣"
                }
                Text(
                    parts.joinToString(" ") + " ＝ $label ${formatMoney(actual)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = cute.sub,
                    textAlign = TextAlign.End,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (nv.on("amount") && need === lockedNeed && lockedWho.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                nv.Message("amount", Modifier.weight(1f))
                Box {
                    var pick by remember { mutableStateOf(false) }
                    TextButton(onClick = { if (lockedWho.size == 1) goRecords(lockedWho[0]) else pick = true }) { Text("前往刪除 ›") }
                    // 好幾個人都有紀錄：先選要看誰的
                    DropdownMenu(expanded = pick, onDismissRequest = { pick = false }) {
                        lockedWho.forEach { w -> DropdownMenuItem(text = { Text("$w 的紀錄") }, onClick = { pick = false; goRecords(w) }) }
                    }
                }
            }
        } else nv.Message("amount")
        nv.Message("rate")
        Spacer(Modifier.height(if (compact) 4.dp else 8.dp))

        Keypad(
            onKey = { k -> expr = Calc.press(expr, k, if (keyIsFx) dec else 0) },
            doneLabel = if (pending) "=" else "完成",
            doneEnabled = true,
            onDone = {
                if (divZero) {
                    // 除以 0：留著算式讓使用者改，不存
                } else if (pending) {
                    expr = if (keyVal > 0) (if (keyIsFx) fxExpr(keyVal, dec) else keyVal.toString()) else ""
                } else {
                    doSave()
                }
            },
            modifier = Modifier.padding(bottom = if (compact) 4.dp else 10.dp),
            keyH = if (compact) 36.dp else 50.dp,
            gap = if (compact) 4.dp else 8.dp,
        )
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
    // 面板放不下直拿的排法（橫拿的手機）：精簡
    val compact = maxHeight < 560.dp
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp),
    ) {
        editHeader(compact)
        if (compact) {
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) { editFields(true) }
        } else {
            editFields(false)
        }
        editKeys(compact)
    }
    }

    // ───── 對話框 ─────
    LaunchedEffect(goPending) { goPending?.let { w -> goPending = null; goRecords(w) } }
    goWho?.let { w ->
        AlertDialog(
            onDismissRequest = { goWho = null },
            title = { Text("修改還沒儲存") },
            text = { Text("要先儲存再前往嗎？" + if (lockedAmt) "金額不能改，會維持原本的 ${formatMoney(orig?.amount ?: 0L)}。" else "") },
            confirmButton = {
                Row {
                    TextButton(onClick = { goWho = null }) { Text("取消") }
                    TextButton(onClick = {
                        goWho = null
                        if (need != null && need !== lockedNeed) tries.count++
                        else {
                            saved = true
                            vm.saveTxn(editId, draft())
                            onGoRecords(w)
                        }
                    }) { Text("儲存並前往") }
                }
            },
            dismissButton = { TextButton(onClick = { goWho = null; saved = true; onGoRecords(w) }) { Text("不儲存", color = cute.expense) } },
        )
    }
    if (tplMode) ItemIconPicker(vm, tplIcon, cat?.emoji ?: "img:ui_favorite", dialog == "tplicon", { if (dialog == "tplicon") dialog = "" }) { tplIcon = it }
    when (dialog) {
        "reimb" -> ReimbEditPage(
            title = "${cat?.name ?: "未分類"}・${shortDate(day)}",
            actual = actual,
            cap = amount + fee,
            origItems = origItems,
            initFull = reimbFull,
            initJson = reimbJson,
            initWho = reimbWho,
            // 外幣：外幣帳戶的消費、或台幣帳戶刷外幣，每個人的金額都用外幣輸入
            fxCur = if (plan.mode == FxMode.SPEND) fxAcc?.currency ?: "" else if (fxsOn) fxsCur else "",
            fxActual = if (plan.mode == FxMode.SPEND) fxMinor else if (fxsOn) fxsMinor else 0L,
            names = d.reimbNames(),
            initDebtJson = debtJson,
            debtNames = d.debtNames(),
            // 欠款：外幣帳戶的消費、分期不能記（帳戶只扣自己付的那一份，外幣帳戶和分期算不出來）
            debtAllowed = !fromFxAcc && inst <= 1 && (orig == null || orig.instTotal <= 1),
            debtNotAllowedWhy = if (fromFxAcc) "外幣帳戶的消費不能記欠款。別人先幫你付外幣的話，帳戶選台幣帳戶（或不選），再用「外幣」按鈕記外幣金額。" else "分期的消費不能記欠款。",
            startOnDebt = debtOn && reimbItems.isEmpty(),
            onDone = { on2, full2, json2, who2, dj2, ow2 ->
                if (ow2 != null) offsetWho = ow2.joinToString("\n")
                reimbOn = on2
                reimbFull = full2
                reimbJson = json2
                reimbWho = who2
                debtJson = dj2
                dialog = ""
            },
            // 報銷／欠款頁剛把名單交回來：等這次重組算好新的內容，才判斷有沒有沒存的修改
            onGo = { w -> goPending = w },
            onClose = { dialog = "" },
        )
        "refund" -> {
            val cands = remember(accId, day) { d.refundCands(accId, day, actual, note.lineSequence().firstOrNull() ?: "").filter { it.id != orig?.id } }
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("退的是哪一筆？") },
                text = {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "${accId?.let { d.accMap[it]?.name } ?: "這個帳戶"} ${tw.moneybook.app.REFUND_DAYS} 天內的支出，金額一樣、同一家店的排上面",
                            style = MaterialTheme.typography.labelSmall, color = cute.sub,
                        )
                        if (cands.isEmpty()) Text("這個帳戶 ${tw.moneybook.app.REFUND_DAYS} 天內沒有支出", style = MaterialTheme.typography.bodyMedium)
                        cands.forEach { t ->
                            val on = t.id == refundOf
                            val done = d.refundedOf(t.id) - (orig?.takeIf { it.refundOf == t.id }?.paid ?: 0L)
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(if (on) cute.income.copy(alpha = 0.22f) else cute.soft.copy(alpha = 0.6f))
                                    .clickable { refundOf = t.id; dialog = "" }.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${t.date.monthValue}/${t.date.dayOfMonth} " + (t.note.lineSequence().firstOrNull()?.takeIf { it.isNotBlank() } ?: t.categoryId?.let { d.catMap[it]?.name } ?: "支出"),
                                        style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        listOfNotNull(t.categoryId?.let { d.catMap[it]?.name }, if (done > 0L) "已退 ${formatMoney(done)}" else null).joinToString("・"),
                                        style = MaterialTheme.typography.labelSmall, color = cute.sub,
                                    )
                                }
                                Text(formatMoney(t.recorded), color = cute.expense)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
                dismissButton = if (refundOf != 0L) ({ TextButton(onClick = { refundOf = 0L; dialog = "" }) { Text("不選") } }) else null,
            )
        }
        "noti" -> {
            // 刷卡通知寫的：原文（收到的通知只留 7 天）、卡號、銀行寫的商店；
            // 「商店對錯了」拿掉銀行寫的（視窗不關），同一個位置變「復原」，存檔前都能改回來
            val raw = remember(notiSrc) { notiSrc?.let { s -> tw.moneybook.app.notify.CardNotiLog.load(context).firstOrNull { it.id == s.notiId } } }
            // 照這筆帶備註、分類要金額一樣（只看台幣）
            val sameAmt = pend?.let { p -> p.amount.takeIf { p.cur.isEmpty() } }
                ?: orig?.takeIf { !it.isFxSpend && it.fxAmount == 0L }?.recorded
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) { IconGlyph("vec:card", 22.sp) }
                        Text("刷卡通知寫的", modifier = Modifier.padding(start = 8.dp))
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (notiSrc != null) {
                            val at = raw?.let {
                                java.time.Instant.ofEpochMilli(it.time).atZone(java.time.ZoneId.systemDefault())
                                    .let { z -> "${z.monthValue}/${z.dayOfMonth} %02d:%02d 收到".format(z.hour, z.minute) }
                            }
                            Text(listOfNotNull(notiSrc.label.ifEmpty { null }, at).joinToString("・"), style = MaterialTheme.typography.labelMedium, color = cute.sub)
                            if (raw != null) {
                                Text(
                                    raw.text.ifBlank { raw.title }, style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cute.soft.copy(alpha = 0.6f)).padding(10.dp),
                                )
                            } else {
                                Text("通知原文只留 7 天，已經看不到了", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                            }
                            if (notiSrc.last4.isNotEmpty()) NotiInfoRow("卡號", "末四碼 ${notiSrc.last4}" + (accId?.let { d.accMap[it] }?.let { "（${it.name}）" } ?: ""))
                        }
                        when {
                            bankShop.isNotEmpty() -> NotiInfoRow("商店", bankShop)
                            bank0.isNotEmpty() -> NotiInfoRow("商店", "$bank0（已拿掉）")
                        }
                        if (bankShop.isNotEmpty()) {
                            val mine = shop.trim().ifEmpty { bankShop }
                            Text(
                                "之後任何一張卡收到「$bankShop」的通知，店家都會帶成「$mine」；" +
                                    (sameAmt?.let { "金額也是 ${formatMoney(it)} 的話" } ?: "金額也一樣的話") + "，連備註和分類也照這筆帶。",
                                style = MaterialTheme.typography.labelMedium, color = cute.sub,
                            )
                        } else if (bankRemoved) {
                            Text("存檔後，之後收到「$bank0」的通知就不會照這筆帶了。", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = "" }) { Text("關閉") } },
                dismissButton = when {
                    bankShop.isNotEmpty() -> ({
                        OutlinedButton(onClick = { bankShop = "" }, border = androidx.compose.foundation.BorderStroke(1.dp, cute.expense)) {
                            Text("商店對錯了", color = cute.expense)
                        }
                    })
                    bankRemoved -> ({
                        OutlinedButton(onClick = { bankShop = bank0 }, border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)) {
                            Text("復原", color = MaterialTheme.colorScheme.primary)
                        }
                    })
                    else -> null
                },
            )
        }
        "relearn" -> {
            val s = relearnSrc
            val newName = d.accMap[accId]?.name ?: ""
            val nowName = s?.let { d.matchCard(it) }?.let { d.accMap[it]?.name }
            val what = s?.let { relearnWhat(it) } ?: ""
            AlertDialog(
                // 按旁邊空白也是只改這一筆
                onDismissRequest = { dialog = ""; doSave(false) },
                title = { Text("以後${what}也記到${newName}嗎？") },
                text = {
                    Text(
                        "這筆是刷卡通知記的" + (s?.last4?.takeIf { it.isNotEmpty() }?.let { "（末四碼 $it）" } ?: "") + "，" +
                            (if (nowName != null) "記帳本現在把${what}記到$nowName。" else "記帳本現在對不到這張卡，每次都會問你。")
                    )
                },
                confirmButton = {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(colors = fillButtonColors(), onClick = { dialog = ""; doSave(true) }, modifier = Modifier.fillMaxWidth()) { Text("以後都記到$newName") }
                        OutlinedButton(onClick = { dialog = ""; doSave(false) }, modifier = Modifier.fillMaxWidth()) { Text("只改這一筆") }
                    }
                },
            )
        }
        "rgwarn" -> InstRegroupWarnDialog(rgWarns, { dialog = "" }) { dialog = ""; doSave(rgOk = true) }
        "unsaved" -> AlertDialog(
            onDismissRequest = { dialog = "" },
            title = { Text("要儲存修改嗎？") },
            text = { Text(if (canSave) "你有還沒儲存的修改。" else "你有還沒儲存的修改，但目前的內容還不能儲存（${if (divZero) "不能除以 0" else if (!tplMode && !hasValue) "沒有金額" else "資料不完整"}）。") },
            confirmButton = {
                Row {
                    TextButton(onClick = { dialog = "" }) { Text("繼續編輯") }
                    if (canSave) TextButton(onClick = { dialog = ""; doSave() }) { Text("儲存") }
                }
            },
            dismissButton = { TextButton(onClick = { dialog = ""; onClose() }) { Text("不儲存", color = cute.expense) } },
        )
        "tplname" -> {
            var text by remember { mutableStateOf(tplName.ifBlank { cat?.name ?: "" }) }
            val nameTries = rememberNeedTries()
            val nameNeed = firstNeed(if (text.isBlank()) Need("name", "請輸入常用記帳的名稱") else null)
            val nameView = NeedView(nameNeed, nameTries.count)
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("常用記帳的名稱") },
                text = {
                    OutlinedTextField(
                        text, { text = it.take(12) }, label = { Text("名稱") }, singleLine = true,
                        isError = nameView.on("name"), supportingText = nameView.supporting("name"),
                        modifier = Modifier.fillMaxWidth(),
                    )
                },
                confirmButton = { TextButton(onClick = { if (nameNeed != null) nameTries.count++ else { tplName = text.trim(); dialog = "" } }) { Text("好") } },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
            )
        }
        "fxs" -> if (fxsEligible) {
            FxSpendDialog(
                vm = vm,
                init = FxSpendInit(
                    cur = fxsCur,
                    amount = if (fxsMinor > 0L && fxsCur.isNotEmpty()) fxPlain(fxsMinor, tw.moneybook.app.Currencies.of(fxsCur).decimals) else "",
                    pending = if (fxsOn) fxsPending || debtAll else true,
                    twd = if (fxsOn) amount else 0L,
                ),
                debt = debtAll,
                hasValue = fxsOn,
                onConfirm = { cur, minor, twd, isPending ->
                    fxsCur = cur
                    fxsMinor = minor
                    fxsPending = isPending
                    expr = twd.toString()
                    dialog = ""
                },
                onClear = { fxsCur = ""; fxsMinor = 0L; fxsPending = false; dialog = "" },
                onDismiss = { dialog = "" },
            )
        }
        "fxrate" -> if (fxAcc != null) {
            var text by remember { mutableStateOf(rate?.let { rateText(it) } ?: "") }
            val rateTries = rememberNeedTries()
            val rateNeed = firstNeed(if (text.toDoubleOrNull()?.let { it > 0.0 } != true) Need("rate", "請輸入匯率（要大於 0）") else null)
            val rateView = NeedView(rateNeed, rateTries.count)
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("${fxAcc.currency} 匯率") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            text, { v -> text = v.filter { c -> c.isDigit() || c == '.' }.take(12) },
                            label = { Text("1 ${fxAcc.currency} = 幾元台幣") }, prefix = { Text(tw.moneybook.app.Money.twd) }, singleLine = true,
                            isError = rateView.on("rate"), supportingText = rateView.supporting("rate"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text("只用在這一筆換算成台幣（統計用）。要改幣別的目前匯率，到帳戶明細的「設定匯率」。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = { if (rateNeed != null) rateTries.count++ else { rateUser = text; rateUserCode = fxAcc.currency; dialog = "" } },
                    ) { Text("好") }
                },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
            )
        }
        "time" -> TimePickerDialog(timeMin, { timeMin = it; dialog = "" }, { dialog = "" })
        "date" -> CuteDatePickerDialog(
            initial = day,
            onPick = { day = it; dialog = "" },
            onDismiss = { dialog = "" },
        )
        "tags" -> {
            var list by remember { mutableStateOf(tags) }
            var input by remember { mutableStateOf("") }
            val known = d.allTags().filter { it !in list }.take(15)
            fun addTag() {
                val t = input.trim().trimStart('#', '＃').trim()
                if (t.isNotEmpty() && t !in list && list.size < 10) list = list + t
                input = ""
            }
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("標籤") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (list.isNotEmpty()) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                list.forEach { t -> CuteChip("#$t  ✕", true, { list = list - t }) }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                input, { input = it.take(12) },
                                placeholder = { Text("輸入一個標籤") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { addTag() }),
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            SoftButton("新增", { if (input.isNotBlank()) addTag() }, compact = true)
                        }
                        if (known.isNotEmpty()) {
                            Text("用過的標籤", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                known.forEach { k -> CuteChip("#$k", false, { if (list.size < 10) list = list + k }) }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val t = input.trim().trimStart('#', '＃').trim()
                        val final = if (t.isNotEmpty() && t !in list) list + t else list
                        tagsText = final.joinToString("\n")
                        dialog = ""
                    }) { Text("完成") }
                },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
            )
        }
        "bill" -> if (billAuto != null) {
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("入帳月份") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "帳單用結帳日所在的月份稱呼（每月 ${cardAcc?.statementDay} 號結帳，這天以前算這個月的帳單，之後算下個月的）。" +
                                "刷卡和銀行實際入帳跨期時（例如結帳日前幾天刷、結帳後才入帳），可以往後挪到下一期。",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        (0..3).forEach { k ->
                            val m = billAuto.plusMonths(k.toLong())
                            val on = (billEff ?: billAuto) == m
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .background(if (on) MaterialTheme.colorScheme.primaryContainer else cute.soft)
                                    .clickable { billMonth = if (k == 0) 0 else tw.moneybook.app.billCode(m); dialog = "" }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${m.year} 年 ${m.monthValue} 月帳單", style = MaterialTheme.typography.bodyLarge)
                                    cardAcc?.let { ca ->
                                        val (rs, re) = tw.moneybook.app.billRange(ca.statementDay, m)
                                        Text("${rs.monthValue}/${rs.dayOfMonth}～${re.monthValue}/${re.dayOfMonth}", style = MaterialTheme.typography.labelSmall, color = cute.sub)
                                    }
                                }
                                if (k == 0) Text("依日期自動", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                                if (on && k != 0) Text("已指定", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
            )
        }
        "fee" -> {
            var feeText by remember { mutableStateOf(if (fee > 0) fee.toString() else "") }
            var discText by remember { mutableStateOf(if (discount > 0) discount.toString() else "") }
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text(if (type == TxType.EXPENSE) "手續費與優惠" else "手續費") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            when (type) {
                                TxType.EXPENSE -> "上面輸入的是原價。優惠會從原價扣掉，手續費會加上去，帳戶扣的是實付金額。"
                                TxType.INCOME -> "手續費會從收到的金額扣掉，例如匯款手續費。"
                                TxType.TRANSFER -> "手續費從轉出帳戶多扣，例如跨行轉帳 $15，會算進支出統計。"
                            },
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        Text("手續費", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                        AmountField(feeText, { feeText = it.filter { c -> c.isDigit() }.take(8) }, "0", "手續費", Modifier.fillMaxWidth(), maxDigits = 8)
                        if (type == TxType.EXPENSE) {
                            Text("優惠／折扣", style = MaterialTheme.typography.labelMedium, color = cute.sub)
                            AmountField(discText, { discText = it.filter { c -> c.isDigit() }.take(8) }, "0", "優惠／折扣", Modifier.fillMaxWidth(), maxDigits = 8)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        fee = feeText.toLongOrNull() ?: 0L
                        discount = discText.toLongOrNull() ?: 0L
                        dialog = ""
                    }) { Text("好") }
                },
                dismissButton = {
                    TextButton(onClick = { fee = 0L; discount = 0L; dialog = "" }) { Text("清除") }
                },
            )
        }
        "inst" -> {
            var text by remember { mutableStateOf(if (inst > 1) inst.toString() else "") }
            var paidText by remember { mutableStateOf(if (inst > 1 && instPaid > 0) instPaid.toString() else "") }
            var paidErr by remember { mutableStateOf(false) }
            var nErr by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("分期付款") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("金額填原本的分期總額，會平均分成每月一筆，從選擇的日期開始。", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(3, 6, 12, 24).forEach { n -> CuteChip("$n 期", text == n.toString(), { text = n.toString() }) }
                        }
                        OutlinedTextField(
                            text, { text = it.filter { c -> c.isDigit() }.take(2); nErr = false },
                            label = { Text("期數") },
                            singleLine = true,
                            isError = nErr,
                            supportingText = if (nErr) ({ Text("整組重新編輯要分 2 期以上；不想分期請刪掉整組再記一筆") }) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        val n = text.toIntOrNull() ?: 1
                        val paid = paidText.toIntOrNull() ?: 0
                        // 已經繳了幾期：只記剩下的（使用者 12/8，草圖 ci-out/loan_inst.png ①）
                        OutlinedTextField(
                            paidText, { paidText = it.filter { c -> c.isDigit() }.take(2); paidErr = false },
                            label = { Text("已經繳了幾期（沒有就空白）") },
                            singleLine = true,
                            isError = paidErr,
                            supportingText = if (paidErr) ({ Text("已經繳的期數要比期數少") }) else null,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (n > 1 && amount > 0 && paid in 1 until n) {
                            val left = n - paid
                            Column(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(cute.soft).padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(if (left == 1) "只記第 $n 期，共 1 筆" else "只記第 ${paid + 1}～$n 期，共 $left 筆", color = MaterialTheme.colorScheme.primary)
                                Text("每期 ${tw.moneybook.app.formatMoney(amount / n)}，還要繳 ${tw.moneybook.app.formatMoney(amount / n * left)}", style = MaterialTheme.typography.bodyMedium)
                                Text("第 ${paid + 1} 期從選的日期開始，之後每月一筆", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                            }
                            // 零頭、手續費、優惠都算第 1 期：已經繳掉了
                            val gone = listOfNotNull("零頭".takeIf { amount % n != 0L }, "手續費".takeIf { fee > 0 }, "優惠".takeIf { effDiscount > 0 })
                            if (gone.isNotEmpty()) Text("${gone.joinToString("、")}算在第 1 期，已經繳掉了，這次不記", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        } else if (n > 1 && amount > 0) {
                            Text(tw.moneybook.app.instSplitText(amount, n), color = MaterialTheme.colorScheme.primary)
                            // 手續費、優惠只算在第 1 期（見 MoneyViewModel.save）
                            val extra = listOfNotNull("加手續費".takeIf { fee > 0 }, "扣優惠".takeIf { effDiscount > 0 })
                            if (extra.isNotEmpty()) Text("第 1 期另外${extra.joinToString("、")}", style = MaterialTheme.typography.bodySmall, color = cute.sub)
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val n = (text.toIntOrNull() ?: 1).coerceIn(1, 60)
                        val paid = paidText.toIntOrNull() ?: 0
                        if (regroup != null && n < 2) { nErr = true; return@TextButton }
                        if (n > 1 && paid >= n) { paidErr = true; return@TextButton }
                        inst = n; instPaid = if (n > 1) paid else 0; dialog = ""
                    }) { Text("好") }
                },
                // 整組重新編輯不能改成不分期（要不分期請刪掉整組再記一筆）
                dismissButton = {
                    if (regroup != null) TextButton(onClick = { dialog = "" }) { Text("取消") }
                    else TextButton(onClick = { inst = 1; instPaid = 0; dialog = "" }) { Text("不分期") }
                },
            )
        }
        "tpl" -> {
            var text by remember { mutableStateOf(cat?.name ?: "") }
            val saveTries = rememberNeedTries()
            val saveNeed = firstNeed(if (text.isBlank()) Need("name", "請輸入常用記帳的名稱") else null)
            val saveView = NeedView(saveNeed, saveTries.count)
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text("存為常用記帳") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            "會記住目前的分類、帳戶、金額、備註和標籤，下次在上方一點就帶入。金額留 0 代表每次自己輸入。",
                            style = MaterialTheme.typography.bodySmall, color = cute.sub,
                        )
                        OutlinedTextField(
                            text, { text = it.take(12) }, label = { Text("名稱") }, singleLine = true,
                            isError = saveView.on("name"), supportingText = saveView.supporting("name"),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        if (saveNeed != null) { saveTries.count++; return@TextButton }
                        vm.addTemplate(text.trim(), draft())
                        dialog = ""
                    }) { Text("儲存") }
                },
                dismissButton = { TextButton(onClick = { dialog = "" }) { Text("取消") } },
            )
        }
        "from", "to" -> {
            val isTo = dialog == "to"
            val bal = remember(d) { d.balances() }
            AlertDialog(
                onDismissRequest = { dialog = "" },
                title = { Text(if (isTo) "轉入帳戶" else "選擇帳戶") },
                text = {
                    // 帳戶多的時候要能往下滑，不然只能選到畫面上看得到的
                    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        fun pick(a: tw.moneybook.app.Account) {
                            if (isTo) toAccId = a.id else accId = a.id
                            dialog = ""
                        }
                        val head: @Composable (String) -> Unit = { t ->
                            Text(t, style = MaterialTheme.typography.labelMedium, color = cute.sub, modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 2.dp))
                        }
                        // 常用帳戶放最上面：手動標星號的固定在前，其餘用最近的使用次數自動補；
                        // 帳戶太少（不到 3 個）又沒有標星號，就不用再分一區
                        val freq = if (accs.size >= 3 || accs.any { it.favorite }) d.frequentAccounts(3) else emptyList()
                        if (freq.isNotEmpty()) {
                            head("常用帳戶")
                            freq.forEach { a -> AccountLine(a, bal[a.id] ?: 0L, if (isTo) toAccId == a.id else accId == a.id, onFavorite = { vm.setFavorite(it.id, !it.favorite) }) { pick(a) } }
                        }
                        // 其餘依帳戶類型分組（現金、銀行、信用卡…）
                        tw.moneybook.app.AccountType.values().forEach { type ->
                            val g = accs.filter { it.type == type }
                            if (g.isNotEmpty()) {
                                head(type.label)
                                g.forEach { a -> AccountLine(a, bal[a.id] ?: 0L, if (isTo) toAccId == a.id else accId == a.id, onFavorite = { vm.setFavorite(it.id, !it.favorite) }) { pick(a) } }
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { dialog = "" }) { Text("關閉") } },
            )
        }
        // 分期整組處理（使用者 12/12，草圖 ci-out/inst_manage.png ①③④）
        "instgroup" -> orig?.let { o ->
            InstGroupDialog(
                vm, o, onReedit = { dialog = ""; onRegroup(o.id) }, onRemain = { dialog = "instremain" }, onDismiss = { dialog = "" },
                onLog = { dialog = ""; o.instGroup?.let(onInstLog) },
            )
        }
        "instremain" -> orig?.let { o -> InstRemainDialog(vm, o, onDismiss = { dialog = "" }, onDone = { onClose() }) }
        "delete" -> {
            if (tplMode && tplId != null) {
                ConfirmDialog(
                    title = "刪除這個常用記帳？",
                    text = "刪除後不會影響已經記好的帳。",
                    confirm = "刪除",
                    onConfirm = { vm.deleteTemplate(tplId); dialog = ""; onClose() },
                    onDismiss = { dialog = "" },
                )
            }
            val o = orig
            if (o != null && o.instGroup != null && o.instTotal > 1) {
                // 只刪這期／整組刪除，都可以復原（使用者 12/12，跟左滑一樣）
                InstDeleteDialog(vm, o, onDismiss = { dialog = "" }, onDone = { onClose() })
            } else if (o != null) {
                ConfirmDialog(
                    title = "刪除這筆記錄？",
                    text = "刪除後無法復原。",
                    confirm = "刪除",
                    onConfirm = { vm.deleteTxn(o.id, false); dialog = ""; onClose() },
                    onDismiss = { dialog = "" },
                )
            }
        }
    }
}

@Composable
private fun AccountPick(label: String, value: String, compact: Boolean = false, balance: String? = null, onClick: () -> Unit) {
    val cute = LocalCute.current
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(cute.card)
            // 深色模式下卡片和背景幾乎同色，加一圈邊框才看得出是可以點的
            .then(if (cute.dark) Modifier.border(1.dp, cute.sub.copy(alpha = 0.5f), shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = if (compact) 10.dp else 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = cute.sub, modifier = Modifier.width(48.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        // 轉帳：帳戶旁邊寫現在的餘額，一眼看得出夠不夠
        if (balance != null) {
            Text(balance, style = MaterialTheme.typography.labelLarge, color = cute.sub, modifier = Modifier.padding(end = 10.dp))
        }
        Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
    }
}

/** 刷卡通知寫的（彈出視窗）的一行：左邊小字標題、右邊內容 */
@Composable
private fun NotiInfoRow(k: String, v: String) {
    Row {
        Text(k, style = MaterialTheme.typography.labelMedium, color = LocalCute.current.sub, modifier = Modifier.width(44.dp).padding(top = 2.dp))
        Text(v, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * 店家和備註排同一列：店家（layoutId "shop"）約 4 成寬、備註（"note"）佔其餘。
 * wide：點店家格時店家變一整列，下面是用過的店家（"sugg"），備註到下一列。
 * folded：店家收起來，只剩一個小圓鈕（照它自己的大小，跟備註第一行對齊）。
 * 用同一個 Layout 換排法，店家格不會因為換位置而失去焦點。
 */
@Composable
private fun ShopNoteRow(wide: Boolean, folded: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Layout(content, modifier) { ms, c ->
        val w = c.maxWidth
        val gap = 8.dp.roundToPx()
        val shop = ms.first { it.layoutId == "shop" }
        val note = ms.first { it.layoutId == "note" }
        val sugg = ms.firstOrNull { it.layoutId == "sugg" }
        val full = Constraints(minWidth = w, maxWidth = w)
        if (wide) {
            val sp = shop.measure(full)
            val gp = sugg?.measure(Constraints(maxWidth = w))
            val np = note.measure(full)
            val h = sp.height + gap + (gp?.let { it.height + gap } ?: 0) + np.height
            layout(w, h) {
                sp.place(0, 0)
                var y = sp.height + gap
                if (gp != null) { gp.place(0, y); y += gp.height + gap }
                np.place(0, y)
            }
        } else {
            val sp = if (folded) shop.measure(Constraints()) else (((w - gap) * 0.4f).toInt()).let { shop.measure(Constraints(minWidth = it, maxWidth = it)) }
            val nw = (w - sp.width - gap).coerceAtLeast(0)
            val np = note.measure(Constraints(minWidth = nw, maxWidth = nw))
            val line = minOf(np.height, 56.dp.roundToPx())
            val sy = if (folded) ((line - sp.height) / 2).coerceAtLeast(0) else 0
            layout(w, maxOf(np.height, sp.height + sy)) {
                sp.place(0, sy)
                np.place(sp.width + gap, 0)
            }
        }
    }
}

/**
 * 店家格：跟備註框一樣的外框和高度，但左右圖示比較窄（只佔 4 成寬時字還放得下）。
 * 沒在打字時店名太長後面變「…」；打字時右邊是「完成」，平常是「<」（往左收起來）。
 */
@Composable
private fun ShopBox(
    value: String, onChange: (String) -> Unit, focused: Boolean, onFocus: (Boolean) -> Unit,
    onDone: () -> Unit, onFold: () -> Unit, modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val style = MaterialTheme.typography.bodyLarge
    Row(
        modifier.heightIn(min = 56.dp).border(if (focused) 2.dp else 1.dp, if (focused) cs.primary else cs.outline, shape).padding(start = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides cs.onSurfaceVariant) { IconGlyph("vec:shop", 18.sp) }
        Box(Modifier.weight(1f).padding(start = 10.dp), contentAlignment = Alignment.CenterStart) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                // 沒在打字時字藏起來，改用下面那個會變「…」的字
                textStyle = style.copy(color = if (focused) cs.onSurface else Color.Transparent),
                cursorBrush = SolidColor(cs.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDone() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { onFocus(it.isFocused) }.semantics { contentDescription = "店家" },
            )
            if (!focused || value.isEmpty()) {
                Text(
                    value.ifEmpty { if (focused) "店家（選填）" else "店家" }, style = style,
                    color = if (value.isEmpty()) cs.onSurfaceVariant else cs.onSurface,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (focused) TextButton(onClick = onDone) { Text("完成") }
        else IconButton(onClick = onFold, modifier = Modifier.size(40.dp)) { Icon(AppIcons.ChevronLeft, contentDescription = "收起店家", tint = cs.onSurfaceVariant) }
    }
}
