package tw.moneybook.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tw.moneybook.app.MoneyViewModel

/** 疊在主畫面上的頁面 */
sealed interface Route {
    data class Edit(
        val id: Long?,
        val presetTo: Long? = null,
        val presetAmount: Long? = null,
        val tplMode: Boolean = false,
        val tplId: Long? = null,
        /** 預設日期（日曆選了日期時，記一筆就預設那一天） */
        val presetDay: Long? = null,
        /** 預設轉出帳戶（賣外幣：從外幣帳戶轉回台幣） */
        val presetFrom: Long? = null,
        /** 預設記在哪個帳戶（從帳戶明細按記一筆：一般的支出／收入，帳戶自動帶入） */
        val presetAcc: Long? = null,
        /** 刷卡待確認按「改一下」：那一筆的 id */
        val pendId: Long? = null,
        /** 預購（見 Preorder.kt）：new＝新增預購、edit:<id>＝修改那筆預購、buy:<id>＝買了，照那筆帶好記一筆 */
        val preorder: String? = null,
        /** 一開始的類型（自組小工具的「＋ 記收入／記轉帳」） */
        val presetType: tw.moneybook.app.TxType? = null,
        /** 分期整組重新編輯：點進來的那一期 id（使用者 12/12，草圖 ci-out/inst_manage.png ②） */
        val regroup: Long? = null,
    ) : Route
    data class Page(val name: String) : Route
}

/**
 * 寬版記一筆面板開著時，底下那一頁換成 base（切功能頁、進出別頁），記一筆留在最上面、不關掉（使用者 12/13）。
 * 面板沒開著就只換 base
 */
fun keepPanel(stack: List<Route>, base: List<Route>): List<Route> = base + listOfNotNull(stack.lastOrNull() as? Route.Edit)

/** 一頁存成一段文字（頁面堆疊存檔用，也當成記住那一頁狀態的 key） */
private fun encodeRoute(r: Route): String = when (r) {
    is Route.Edit -> "E|${r.id ?: ""}|${r.presetTo ?: ""}|${r.presetAmount ?: ""}|${r.tplMode}|${r.tplId ?: ""}|${r.presetDay ?: ""}|${r.presetFrom ?: ""}|${r.presetAcc ?: ""}|${r.pendId ?: ""}|${r.preorder ?: ""}|${r.presetType ?: ""}|${r.regroup ?: ""}"
    is Route.Page -> "P|${r.name}"
}

/** 頁面堆疊要能撐過螢幕旋轉（Activity 重建）：每一頁存成一段文字 */
private val RouteStackSaver = Saver<List<Route>, ArrayList<String>>(
    save = { list -> ArrayList(list.map { encodeRoute(it) }) },
    restore = { saved ->
        saved.mapNotNull { s ->
            val p = s.split("|", limit = 13)
            when (p.firstOrNull()) {
                "E" -> if (p.size >= 6) Route.Edit(
                    id = p[1].toLongOrNull(),
                    presetTo = p[2].toLongOrNull(),
                    presetAmount = p[3].toLongOrNull(),
                    tplMode = p[4] == "true",
                    tplId = p[5].toLongOrNull(),
                    presetDay = p.getOrNull(6)?.toLongOrNull(),
                    presetFrom = p.getOrNull(7)?.toLongOrNull(),
                    presetAcc = p.getOrNull(8)?.toLongOrNull(),
                    pendId = p.getOrNull(9)?.toLongOrNull(),
                    preorder = p.getOrNull(10)?.takeIf { it.isNotEmpty() },
                    presetType = p.getOrNull(11)?.let { t -> runCatching { tw.moneybook.app.TxType.valueOf(t) }.getOrNull() },
                    regroup = p.getOrNull(12)?.toLongOrNull(),
                ) else null
                "P" -> if (p.size >= 2) Route.Page(s.substring(2)) else null
                else -> null
            }
        }
    },
)

internal data class TabItem(val label: String, val icon: ImageVector)

internal val Tabs = listOf(
    TabItem("明細", AppIcons.ListAlt),
    TabItem("帳戶", AppIcons.Wallet),
    TabItem("統計", AppIcons.PieChart),
    TabItem("我的", AppIcons.Person),
)

@Composable
fun MoneyApp(vm: MoneyViewModel, openRequest: String? = null, onOpenHandled: () -> Unit = {}) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var stack by rememberSaveable(stateSaver = RouteStackSaver) { mutableStateOf(listOf<Route>()) }
    val snackbar = remember { SnackbarHostState() }

    // 打開 App：今天還沒抓過價就抓一次（有同意上網抓價才會）
    LaunchedEffect(Unit) { vm.autoFetchOnOpen() }

    LaunchedEffect(Unit) {
        vm.messages.collectLatest { m ->
            // 有「復原」的訊息也只停 4 秒，避免擋住最下面的項目；新訊息會直接取代舊的
            val r = withTimeoutOrNull(4000L) {
                snackbar.showSnackbar(
                    message = m.text,
                    actionLabel = m.action,
                    withDismissAction = true,
                    duration = SnackbarDuration.Indefinite,
                )
            }
            if (r == SnackbarResult.ActionPerformed) m.onAction?.invoke()
        }
    }

    fun push(r: Route) {
        stack = stack + r
    }

    // 桌面小工具點下去：直接開記一筆、報銷、常用記帳
    LaunchedEffect(openRequest) {
        // 鎖著的時候：記一筆不用解鎖（只開記一筆，記完回到鎖住的畫面），其他的打開後還是鎖著
        if (openRequest != null) vm.lockBypass = vm.locked && tw.moneybook.app.isQuickAdd(openRequest)
        when (openRequest) {
            "add" -> { stack = emptyList(); push(Route.Edit(null)) }
            // 訂閱到期通知：回到首頁（最上面是到期提醒卡）
            "home" -> { stack = emptyList(); tab = 0 }
            // 預估放太久的通知：回到首頁、展開「試刷」那張提醒
            "est" -> { stack = emptyList(); tab = 0; vm.remindAsk = "est" }
            "reimb" -> { stack = emptyList(); push(Route.Page("reimb")) }
            // 別人用 LINE 等分享過來的欠款（見 DebtShare.kt）：打開匯入畫面
            // 報銷頁記著的人也清掉，之後打開報銷頁從總覽開始
            "share-import" -> { stack = emptyList(); vm.reimbPerson = null; push(Route.Page("shareimport")) }
            "templates" -> { stack = emptyList(); push(Route.Page("templates")) }
            // 預購的「買了嗎？」通知：點通知本身打開預購清單
            "preorders" -> { stack = emptyList(); vm.preorderMonth = null; push(Route.Page("preorders")) }
            // 自組小工具的區塊（見 widgetOpen）
            "add:INCOME" -> { stack = emptyList(); push(Route.Edit(null, presetType = tw.moneybook.app.TxType.INCOME)) }
            "add:TRANSFER" -> { stack = emptyList(); push(Route.Edit(null, presetType = tw.moneybook.app.TxType.TRANSFER)) }
            "rank", "budget" -> { stack = emptyList(); tab = 0; vm.rankAsk = true }
            "pend-home" -> { stack = emptyList(); tab = 0; vm.remindAsk = "pend" }
            "accounts" -> { stack = emptyList(); tab = 1 }
            "stats" -> { stack = emptyList(); tab = 2 }
            "subs" -> { stack = emptyList(); push(Route.Page("subs")) }
            "search" -> { stack = emptyList(); push(Route.Page("search")) }
            "widgets" -> { stack = emptyList(); tab = 3; push(Route.Page("widgets")) }
            else -> {
                // 自組小工具的預購預留：這個月的預購清單
                openRequest?.takeIf { it.startsWith("po-month:") }?.let {
                    stack = emptyList()
                    vm.preorderMonth = runCatching { java.time.YearMonth.parse(it.removePrefix("po-month:")) }.getOrNull()
                    push(Route.Page("preorders"))
                }
                // 放自組小工具時還沒有排版、或選了「＋ 新增一份」：wnew:<小工具 id>[:寬:高] → 新增範例排版、綁好、打開排版頁
                openRequest?.takeIf { it.startsWith("wnew:") }?.let {
                    val parts = it.split(":")
                    val wid = parts.getOrNull(1)?.toIntOrNull() ?: 0
                    val lid = vm.newWidgetLayout()
                    if (wid != 0) {
                        tw.moneybook.app.widget.WidgetBinds.bind(ctx, wid, lid)
                        tw.moneybook.app.widget.WidgetConfigActivity.refresh(ctx.applicationContext)
                    }
                    // 返回先回到排版清單
                    stack = listOf(Route.Page("widgets")); tab = 3
                    push(Route.Page("wlayout:$lid" + if (parts.size >= 4) ":${parts[2]}:${parts[3]}" else ""))
                }
                // 放到桌面時選了「改這份排版」、或長按小工具 → 設定：打開那一份的排版頁（帶小工具的大小）
                openRequest?.takeIf { it.startsWith("wlayout:") }?.let { stack = listOf(Route.Page("widgets")); tab = 3; push(Route.Page(it)) }
                // 通知上的「買了」：記一筆帶好那筆預購；「延後」：預購清單先問延後到哪天
                openRequest?.takeIf { it.startsWith("po-buy:") }?.removePrefix("po-buy:")?.toLongOrNull()?.let {
                    stack = emptyList(); push(Route.Edit(null, preorder = "buy:$it"))
                }
                openRequest?.takeIf { it.startsWith("po-later:") }?.removePrefix("po-later:")?.toLongOrNull()?.let {
                    stack = emptyList(); vm.preorderLater = it; push(Route.Page("preorders"))
                }
                // 常用記帳小工具：tpl:<id> → 記一筆帶好那個常用記帳的內容，按完成才記
                val tid = openRequest?.takeIf { it.startsWith("tpl:") }?.removePrefix("tpl:")?.toLongOrNull()
                if (tid != null) { stack = emptyList(); push(Route.Edit(null, tplId = tid)) }
            }
        }
        if (openRequest != null) onOpenHandled()
    }

    fun pop() {
        stack = stack.dropLast(1)
    }

    // 寬版（手機橫拿、平板，見 Wide.kt）：只換 Modifier、不換組合結構，轉方向時各頁記住的東西才不會不見
    val wide = isWide()

    // 寬版的記一筆是旁邊的面板（使用者 12/13）：面板開著時還能點底下那一頁。
    // 改過還沒存就先問（editDirty：每一個記一筆回報的，key 是 encodeRoute）
    val editDirty = remember { HashMap<String, Boolean>() }
    var leaveAsk by remember { mutableStateOf<Pair<Boolean, () -> Unit>?>(null) }
    fun guard(switching: Boolean, action: () -> Unit) {
        val e = stack.lastOrNull() as? Route.Edit
        if (e != null && editDirty[encodeRoute(e)] == true) leaveAsk = switching to action else action()
    }
    // 打開記一筆：面板已經開著就換成這一筆（同一筆就不動）
    fun openEdit(r: Route.Edit) {
        val top = stack.lastOrNull()
        if (wide && top is Route.Edit) {
            if (top != r) guard(true) { stack = stack.dropLast(1) + r }
        } else push(r)
    }
    // 底下那一頁要開別頁、或按返回：面板開著就留著（使用者 12/13：記一筆持續開著），只換底下那一頁
    fun pushBase(r: Route) {
        if (wide && stack.lastOrNull() is Route.Edit) stack = keepPanel(stack, stack.dropLast(1) + r) else push(r)
    }
    fun popBase() {
        if (wide && stack.lastOrNull() is Route.Edit) stack = keepPanel(stack, stack.dropLast(2)) else pop()
    }

    // 點某一筆記錄修改：買賣連動的轉帳不能直接改（要到投資帳戶改那一筆買賣），先彈出提示
    fun editTxn(id: Long) {
        if (vm.linkedTradeOf(id) != null || vm.linkedDivOf(id) != null) vm.linkedEditAsk = id else openEdit(Route.Edit(id))
    }

    // 點明細裡的一次收款／還款（使用者 12/26，草圖 ci-out/records.png ④）：打開那個人的紀錄、展開這一次。
    // 報銷頁只看目前這本帳本的，記在別本的（帳戶明細會列所有帳本）先提醒
    fun inThisBook(bookId: Long): Boolean {
        if (bookId == vm.data.currentBook.id) return true
        vm.toast("這筆記在「${vm.data.books.firstOrNull { it.id == bookId }?.name ?: "別本"}」帳本，切換到那本才看得到")
        return false
    }
    fun goRecs(r: ReimbRecv) {
        if (!inThisBook(r.t.bookId)) return
        val who = r.who.trim()
        vm.reimbPerson = who
        vm.reimbPersonTab[who] = 2
        vm.reimbPersonLists.remove("$who:2")
        vm.reimbGoto = who to r.t.id
        vm.reimbGotoKey = r.groupKey
        vm.reimbOpenRecs = setOf(r.groupKey)
        pushBase(Route.Page("reimb"))
    }
    fun goSettle(s: tw.moneybook.app.Settle) {
        if (!inThisBook(s.bookId)) return
        vm.reimbPerson = null
        vm.reimbTab = 2
        vm.reimbShowSettle = s.id
        pushBase(Route.Page("reimb"))
    }

    // 每一頁的狀態（捲動位置、輸入的字…）記在這裡：點進下一頁再返回時還原，不會跳回最上面；
    // 那一頁離開堆疊（按返回退出）後才清掉，下次進來從頭開始
    val pageStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val liveKeys = remember { HashSet<String>() }
    LaunchedEffect(stack) {
        val now = stack.map { encodeRoute(it) }.toSet()
        (liveKeys - now).forEach { pageStates.removeState(it); editDirty.remove(it) }
        liveKeys.clear()
        liveKeys.addAll(now)
    }

    // 把金額蓋起來（首頁的眼睛）：記一筆畫面照常顯示；鎖著從小工具記一筆時，選帳戶看到的餘額也蓋起來
    val topNow = stack.lastOrNull()
    tw.moneybook.app.Money.hidden = if (vm.locked) true else vm.data.prefs.hideAmounts && topNow !is Route.Edit

    // 記一筆放在 AppFrame 的 panel 那一格（直的蓋住整個畫面、寬版是旁邊的面板），底下那一頁放 base 那一格
    val editTop = topNow as? Route.Edit
    val baseTop = if (editTop != null) stack.dropLast(1).lastOrNull { it !is Route.Edit } else topNow
    val railRight = wide && vm.data.prefs.railRight
    val panelAnim = animateFloatAsState(if (editTop != null) 1f else 0f, tween(if (wide) 450 else 260), label = "panel")
    // 關掉時還要畫著滑出去：記住最後一個
    val lastEdit = remember { mutableStateOf<Route.Edit?>(null) }
    if (editTop != null && lastEdit.value != editTop) lastEdit.value = editTop
    val panelShown by remember { derivedStateOf { panelAnim.value > 0f } }
    val shownEdit = editTop ?: lastEdit.value?.takeIf { panelShown }
    // 直的：記一筆完全蓋住之後底下那一頁先拿掉（不用跟著重畫；記住的東西由 pageStates 存著，回來時還原）
    val wideNow by rememberUpdatedState(wide)
    val railRightNow by rememberUpdatedState(railRight)
    val openNow by rememberUpdatedState(editTop != null)
    val baseCovered by remember { derivedStateOf { !wideNow && openNow && panelAnim.value >= 1f } }
    // 橫拿時記一筆旁邊的那一頁可能填到一半：轉成直的只蓋住、不拿掉，轉回來才會還在（使用者 12/25）；記一筆關掉就不用再留
    val baseKept = remember { mutableStateOf(false) }
    if (editTop == null) { if (baseKept.value) baseKept.value = false } else if (wide && !baseKept.value) baseKept.value = true
    val baseHidden = baseCovered && baseKept.value
    // 正在底下那一頁打字時轉成直的：那一頁被蓋住了，收起鍵盤，不要打進看不到的格子
    var baseFocused by remember { mutableStateOf(false) }
    val focusMgr = androidx.compose.ui.platform.LocalFocusManager.current
    LaunchedEffect(baseHidden) { if (baseHidden && baseFocused) focusMgr.clearFocus() }
    val panelP = remember { { if (wideNow) panelAnim.value else 0f } }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CompositionLocalProvider(
            LocalPanelP provides panelP,
            LocalEditingId provides (if (wide) editTop?.id else null),
            LocalRailRight provides railRight,
            LocalGoRecs provides { goRecs(it) },
            LocalGoSettle provides { goSettle(it) },
        ) {
        AppFrame(
            wide = wide,
            right = railRight,
            p = { panelAnim.value },
            modifier = Modifier.wideSideInsets(wide),
            base = {
        if (!baseCovered || baseKept.value) AnimatedContent(
            targetState = baseTop,
            modifier = Modifier.fillMaxSize().onFocusChanged { baseFocused = it.hasFocus }
                // 蓋住的時候不畫，TalkBack 也不念
                .then(if (baseHidden) Modifier.drawWithContent {}.then(Modifier.clearAndSetSemantics {}) else Modifier),
            transitionSpec = {
                // 返回（原本那頁已不在堆疊裡）往右退場；其他頁從右邊滑入（記一筆在 panel 那一格，有自己的動畫）
                val popping = initialState != null && initialState !in stack
                // 不切邊：橫拿統計頁另一欄往下沉時會超出這一格（被記一筆面板蓋住）
                (if (popping) (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { -it / 8 }) togetherWith
                    (fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { it / 8 })
                else (fadeIn(tween(200)) + slideInHorizontally(tween(240)) { it / 8 }) togetherWith fadeOut(tween(160))) using SizeTransform(clip = false)
            },
            label = "route",
        ) { top ->
        pageStates.SaveableStateProvider(top?.let { encodeRoute(it) } ?: "tabs") {
        // 寬版：一般頁面置中、最寬 600dp（主畫面用整個寬度）
        Box(Modifier.fillMaxSize(), contentAlignment = if (wide) Alignment.TopCenter else Alignment.TopStart) {
        Box(Modifier.fillMaxHeight().pageMax(wide && top is Route.Page).fillMaxWidth()) {
        when (top) {
            null -> MainTabs(
                vm = vm,
                tab = tab,
                // 已經在「明細」分頁時再點一下「明細」：切換列表和日曆
                onTab = { if (it == tab && it == 0) vm.homeCalendar = !vm.homeCalendar else tab = it },
                // 在日曆上選了日期再按記一筆，就預設那一天
                onAdd = { openEdit(Route.Edit(null, presetDay = if (tab == 0 && vm.homeCalendar) vm.calSelected else null)) },
                onEdit = { editTxn(it) },
                // 「我的 → 帳戶管理」直接切到帳戶分頁
                open = {
                    when {
                        it == "accounts" -> tab = 1
                        // 刷卡待確認的「改一下」：打開記一筆，內容帶好
                        // 試刷填了實際金額：pend:<id>:<金額>，記一筆的金額帶那個
                        it.startsWith("pend:") -> it.removePrefix("pend:").split(":").let { p ->
                            openEdit(Route.Edit(null, presetAmount = p.getOrNull(1)?.toLongOrNull(), pendId = p[0].toLongOrNull()))
                        }
                        // 首頁「買好了嗎」：買了 → 記一筆帶好那筆預購；延後 → 預購清單選日期
                        it.startsWith("po-buy:") -> openEdit(Route.Edit(null, preorder = "buy:" + it.removePrefix("po-buy:")))
                        it.startsWith("po-later:") -> { vm.preorderLater = it.removePrefix("po-later:").toLongOrNull(); pushBase(Route.Page("preorders")) }
                        // 首頁預算「其中預留給預購」：預購清單只列那個月；從「我的」進去看全部
                        it.startsWith("po-month:") -> { vm.preorderMonth = runCatching { java.time.YearMonth.parse(it.removePrefix("po-month:")) }.getOrNull(); pushBase(Route.Page("preorders")) }
                        it == "preorders" -> { vm.preorderMonth = null; pushBase(Route.Page("preorders")) }
                        else -> pushBase(Route.Page(it))
                    }
                },
            )
            // 記一筆不會在這一格（在 panel 那一格）
            is Route.Edit -> {}
            is Route.Page -> when (top.name) {
                "books" -> BooksScreen(vm) { popBase() }
                "categories" -> CategoriesScreen(vm) { popBase() }
                "templates" -> TemplatesScreen(vm, onOpen = { openEdit(Route.Edit(null, tplMode = true, tplId = it)) }) { popBase() }
                "appearance" -> AppearanceScreen(vm, onCustom = { pushBase(Route.Page("palette")) }) { popBase() }
                // 自訂配色（使用者 12/17）
                "palette" -> PaletteEditScreen(vm) { popBase() }
                "data" -> DataScreen(vm) { popBase() }
                "about" -> AboutScreen(vm) { popBase() }
                "reimb" -> ReimbScreen(vm, onEdit = { editTxn(it) }, onImport = { vm.shareText = null; pushBase(Route.Page("shareimport")) }) { popBase() }
                // 匯入別人分享的帳：匯入好了到報銷頁那個人的頁面（從報銷頁進來的就回去）
                "shareimport" -> ShareImportScreen(vm, onDone = { who ->
                    vm.reimbPerson = who
                    val rest = stack.dropLast(1)
                    stack = if (rest.lastOrNull() == Route.Page("reimb")) rest else rest + Route.Page("reimb")
                }) { popBase() }
                "fxpending" -> FxPendingScreen(vm) { popBase() }
                "cardnoti" -> CardNotifyScreen(vm) { popBase() }
                "preorders" -> PreorderScreen(
                    vm,
                    onNew = { openEdit(Route.Edit(null, preorder = "new")) },
                    onEdit = { openEdit(Route.Edit(null, preorder = "edit:$it")) },
                    onBuy = { openEdit(Route.Edit(null, preorder = "buy:$it")) },
                    onOpenTxn = { editTxn(it) },
                ) { popBase() }
                "subs" -> SubsScreen(vm, onOpen = { id ->
                    // 貸款每月還款用自己的設定頁（見 LoanUi.kt）
                    val loanAcc = id?.let { i -> vm.data.subs.firstOrNull { it.id == i }?.loanAcc }
                    pushBase(Route.Page(if (loanAcc != null) "loan:$loanAcc" else if (id == null) "sub:new" else "sub:$id"))
                }) { popBase() }
                "search" -> SearchScreen(vm, onEdit = { editTxn(it) }) { popBase() }
                "drill" -> DrillScreen(vm, onEdit = { editTxn(it) }) { popBase() }
                "asset" -> AssetScreen(vm, onLayout = { pushBase(Route.Page("layout:$it")) }) { popBase() }
                "widgets" -> WidgetLayoutsScreen(vm, onOpen = { pushBase(Route.Page("wlayout:$it")) }) { popBase() }
                "invest" -> InvestAllScreen(vm, onOpen = { vm.accMonths.remove(it); pushBase(Route.Page("account:$it")) }) { popBase() }
                // 最近分期紀錄（使用者 12/12）：全部（一組一列）、instlog:<分組 id> 那組的紀錄
                // 每天提醒記帳（使用者 12/12）
                "remind" -> RemindScreen(vm) { popBase() }
                // 隱私與安全：開 App 要解鎖、把金額蓋起來（使用者 12/12）
                "privacy" -> PrivacyScreen(vm) { popBase() }
                // 預算沒花完的留到下個月：每個月怎麼滾過來（使用者 12/12）
                "budgetroll" -> BudgetRollScreen(vm) { popBase() }
                // 存錢目標（使用者 12/12）：清單、goal:<id> 一個目標、goal:new 新增、goal:edit:<id> 修改
                "goals" -> GoalsScreen(vm, onOpen = { pushBase(Route.Page(if (it == null) "goal:new" else "goal:$it")) }) { popBase() }
                "goal:new" -> GoalEditScreen(vm, null, onSaved = { g -> stack = stack.map { r -> if (r == Route.Page("goal:new")) Route.Page("goal:$g") else r } }) { popBase() }
                "instlogs" -> InstLogScreen(vm, null, onOpen = { pushBase(Route.Page("instlog:$it")) }) { popBase() }
                else -> {
                    // 調整卡片排版：layout:<CardPage.key>
                    val cardPage = if (top.name.startsWith("layout:")) tw.moneybook.app.CardPages.of(top.name.removePrefix("layout:")) else null
                    if (cardPage != null) CardLayoutScreen(vm, cardPage) { popBase() }
                    // 那一天的明細（統計的每天熱度點進來）：day:<epochDay>
                    val dayEp = top.name.removePrefix("day:").toLongOrNull()
                    if (top.name.startsWith("day:") && dayEp != null) DayScreen(vm, dayEp, onEdit = { editTxn(it) }) { popBase() }
                    // 年度回顧（使用者 12/12）：review:<年>
                    if (top.name.startsWith("review:")) top.name.removePrefix("review:").toIntOrNull()?.let { y ->
                        YearReviewScreen(vm, y) { popBase() }
                    }
                    // 存錢目標：goal:<id>、goal:edit:<id>
                    if (top.name.startsWith("goal:edit:")) top.name.removePrefix("goal:edit:").toLongOrNull()?.let { gid ->
                        GoalEditScreen(vm, gid, onSaved = { popBase() }) { popBase() }
                    } else if (top.name.startsWith("goal:")) top.name.removePrefix("goal:").toLongOrNull()?.let { gid ->
                        GoalScreen(vm, gid, onEdit = { pushBase(Route.Page("goal:edit:$it")) }) { popBase() }
                    }
                    // 訂閱：sub:new 新增、sub:<id> 修改、sub:from:<記錄 id> 用那筆記錄新增
                    if (top.name.startsWith("sub:")) {
                        val rest = top.name.removePrefix("sub:")
                        SubEditScreen(vm, rest.toLongOrNull(), rest.removePrefix("from:").takeIf { rest.startsWith("from:") }?.toLongOrNull()) { popBase() }
                    }
                    // 貸款每月還款：loan:<貸款帳戶 id>
                    if (top.name.startsWith("loan:")) top.name.removePrefix("loan:").toLongOrNull()?.let { LoanPlanScreen(vm, it) { popBase() } }
                    // 那組的最近分期紀錄：instlog:<分組 id>
                    if (top.name.startsWith("instlog:")) top.name.removePrefix("instlog:").toLongOrNull()?.let { InstLogScreen(vm, it, onOpen = {}) { popBase() } }
                    val accId = top.name.removePrefix("account:").toLongOrNull()
                    if (cardPage == null && top.name.startsWith("account:") && accId != null) {
                        AccountDetailScreen(
                            vm, accId,
                            onEdit = { editTxn(it) },
                            onAdd = { acc -> openEdit(Route.Edit(null, presetAcc = acc)) },
                            onPayCard = { acc, amt -> openEdit(Route.Edit(null, presetTo = acc, presetAmount = amt)) },
                            onFxTrade = { acc, buy -> openEdit(if (buy) Route.Edit(null, presetTo = acc) else Route.Edit(null, presetFrom = acc)) },
                            onFxPending = { pushBase(Route.Page("fxpending")) },
                            onHolding = { acc, sym -> pushBase(Route.Page("holding:$acc:$sym")) },
                            onLoanPlan = { acc -> pushBase(Route.Page("loan:$acc")) },
                        ) { popBase() }
                    }
                    // 一檔持股：holding:<帳戶 id>:<代號>
                    // 自組小工具的排版頁：wlayout:<排版 id>[:寬:高]（從桌面上的小工具打開時帶那個小工具的大小）
                    if (top.name.startsWith("wlayout:")) {
                        val parts = top.name.split(":")
                        parts.getOrNull(1)?.toLongOrNull()?.let { wid ->
                            WidgetEditScreen(vm, wid, parts.getOrNull(2)?.toIntOrNull(), parts.getOrNull(3)?.toIntOrNull()) { popBase() }
                        }
                    }
                    if (top.name.startsWith("holding:")) {
                        val parts = top.name.split(":", limit = 3)
                        val hAcc = parts.getOrNull(1)?.toLongOrNull()
                        if (hAcc != null && parts.size == 3) HoldingScreen(vm, hAcc, parts[2]) { popBase() }
                    }
                }
            }
        }
        }
        }
        }
        }
            },
            panel = {
                if (shownEdit != null) Box(
                    Modifier.fillMaxSize()
                        // 直的：從下面滑上來、淡入；寬版：從桌子裡浮上來（由小變大、淡入，從外側滑一點到定位，使用者 12/13 草圖 ci-out/land_sink.png），
                        // 底下那一頁讓位在 AppFrame 排版時做
                        .graphicsLayer {
                            val v = panelAnim.value
                            alpha = v
                            if (!wideNow) {
                                translationY = (1f - v) * size.height / 8f
                            } else {
                                val sc = 0.78f + 0.22f * v
                                scaleX = sc
                                scaleY = sc
                                translationX = (if (railRightNow) -1f else 1f) * 30.dp.toPx() * (1f - v)
                            }
                        }
                        .then(if (wide) Modifier.shadow(10.dp) else Modifier)
                        .background(MaterialTheme.colorScheme.background)
                        // 擋住點擊，不要穿到底下那一頁
                        .pointerInput(Unit) {},
                ) {
                    // 面板開著時換一筆：淡出淡入
                    AnimatedContent(
                        targetState = shownEdit,
                        transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
                        label = "edit",
                    ) { top ->
                    pageStates.SaveableStateProvider(encodeRoute(top)) {
            EditScreen(
                vm, top.id, top.presetTo, top.presetAmount, top.tplMode, top.tplId, presetDay = top.presetDay, presetFrom = top.presetFrom, presetAcc = top.presetAcc, pendId = top.pendId,
                preorder = top.preorder,
                presetType = top.presetType,
                regroup = top.regroup,
                // 分期整組重新編輯：關掉修改頁，換成整組重新編輯
                onRegroup = { id -> stack = stack.dropLast(1) + Route.Edit(null, regroup = id) },
                // 這組的紀錄：關掉修改頁（改回去可能會換掉這一期），換成那組的最近分期紀錄
                onInstLog = { g -> stack = stack.dropLast(1) + Route.Page("instlog:$g") },
                onMakeSub = { push(Route.Page("sub:from:$it")) },
                onGoRecords = { who ->
                    // 關掉記一筆，打開這個人的紀錄分頁；本來就是從報銷頁過來的就不再疊一層
                    vm.reimbPerson = who
                    vm.reimbPersonTab[who] = 2
                    vm.reimbPersonLists.remove("$who:2")
                    vm.reimbGoto = who to (top.id ?: 0L)
                    vm.reimbGotoKey = null
                    val rest = stack.dropLast(1)
                    stack = if (rest.lastOrNull() == Route.Page("reimb")) rest else rest + Route.Page("reimb")
                },
                reportDirty = { editDirty[encodeRoute(top)] = it },
                onClose = { pop() },
                covering = baseHidden,
            )
                    }
                    }
                }
            },
            rail = {
                if (wide) SideRail(
                    tab,
                    onTab = { i ->
                        // 已經在「明細」分頁時再點一下「明細」：切換列表和日曆
                        if (stack.all { it is Route.Edit } && i == tab && i == 0) vm.homeCalendar = !vm.homeCalendar
                        // 記一筆面板開著就留著，只換底下的功能頁（使用者 12/13）
                        else { stack = keepPanel(stack, emptyList()); tab = i }
                    },
                    // 在日曆上選了日期再按記一筆，就預設那一天
                    // 在帳戶明細按：帳戶自動帶入（帳戶明細頁橫拿時沒有自己的 ＋，使用者 12/24）
                    onAdd = {
                        val onTabs = stack.none { it !is Route.Edit }
                        val accPage = (stack.lastOrNull { it !is Route.Edit } as? Route.Page)?.name
                            ?.takeIf { it.startsWith("account:") }?.removePrefix("account:")?.toLongOrNull()
                        openEdit(Route.Edit(null, presetDay = if (onTabs && tab == 0 && vm.homeCalendar) vm.calSelected else null, presetAcc = accPage))
                    },
                    right = railRight,
                )
            },
        )
        }
        // 寬版面板開著時點明細的另一筆、點導覽列：改過還沒存先問（使用者 12/13，草圖 ci-out/land_edit_anim.png ②）
        leaveAsk?.let { (switching, act) ->
            AlertDialog(
                onDismissRequest = { leaveAsk = null },
                title = { Text("這一筆改過還沒存") },
                text = { Text(if (switching) "要放棄修改、換成那一筆嗎？" else "要放棄修改嗎？") },
                confirmButton = {
                    TextButton(onClick = { leaveAsk = null; act() }) {
                        Text(if (switching) "放棄並換過去" else "放棄修改", color = LocalCute.current.expense)
                    }
                },
                dismissButton = { TextButton(onClick = { leaveAsk = null }) { Text("繼續改") } },
            )
        }
        // 買賣連動的轉帳：點進去改 → 提示去改買賣；左滑刪除 → 問要不要連買賣一起刪
        vm.linkedEditAsk?.let { tid ->
            val tr = vm.linkedTradeOf(tid)
            val dv = vm.linkedDivOf(tid)
            if (dv != null) {
                AlertDialog(
                    onDismissRequest = { vm.linkedEditAsk = null },
                    title = { Text("股利的收入") },
                    text = { Text("這筆收入是記「${dv.symbol} 股利」時一起記的。\n金額、日期、帳戶都跟著股利走，要修改請到投資帳戶的買賣與股利記錄。") },
                    confirmButton = {
                        TextButton(onClick = {
                            vm.linkedEditAsk = null
                            vm.openDivEdit = dv.id
                            val route = Route.Page("account:${dv.accountId}")
                            if (stack.lastOrNull { it !is Route.Edit } != route) pushBase(route)
                        }) { Text("前往修改") }
                    },
                    dismissButton = { TextButton(onClick = { vm.linkedEditAsk = null }) { Text("取消") } },
                )
            } else if (tr == null) {
                vm.linkedEditAsk = null
            } else {
                // 用投資帳戶自己的現金買賣時，連動的不是轉帳
                val what = if (vm.data.txnMap[tid]?.adjust == true) "記錄" else "轉帳"
                AlertDialog(
                    onDismissRequest = { vm.linkedEditAsk = null },
                    title = { Text("買賣連動的$what") },
                    text = {
                        Text("這筆${what}是「${if (tr.buy) "買進" else "賣出"} ${tr.symbol}」時一起記的。\n金額、手續費、日期、帳戶都跟著買賣走，要修改請到投資帳戶的買賣與股利記錄。")
                    },
                    confirmButton = {
                        TextButton(onClick = {
                            vm.linkedEditAsk = null
                            vm.openTradeEdit = tr.id
                            // 已經在那個投資帳戶的頁面就不用再開一層
                            val route = Route.Page("account:${tr.accountId}")
                            // 寬版記一筆面板開著就留著（使用者 12/13）
                            if (stack.lastOrNull { it !is Route.Edit } != route) pushBase(route)
                        }) { Text("前往修改") }
                    },
                    dismissButton = { TextButton(onClick = { vm.linkedEditAsk = null }) { Text("取消") } },
                )
            }
        }
        vm.linkedDeleteAsk?.let { tid ->
            val tr = vm.linkedTradeOf(tid)
            val dv = vm.linkedDivOf(tid)
            if (dv != null) {
                AlertDialog(
                    onDismissRequest = { vm.linkedDeleteAsk = null },
                    title = { Text("股利的收入") },
                    text = { Text("這筆收入是記「${dv.symbol} 股利」時一起記的。\n刪除會連同那筆股利一起刪掉，已領股利、含股利的報酬率會跟著變（可以復原）。") },
                    confirmButton = {
                        TextButton(onClick = { vm.linkedDeleteAsk = null; vm.deleteDividend(dv.id) }) {
                            Text("一起刪除", color = LocalCute.current.expense)
                        }
                    },
                    dismissButton = { TextButton(onClick = { vm.linkedDeleteAsk = null }) { Text("取消") } },
                )
            } else if (tr == null) {
                vm.linkedDeleteAsk = null
            } else {
                // 用投資帳戶自己的現金買賣時，連動的不是轉帳
                val what = if (vm.data.txnMap[tid]?.adjust == true) "記錄" else "轉帳"
                AlertDialog(
                    onDismissRequest = { vm.linkedDeleteAsk = null },
                    title = { Text("買賣連動的$what") },
                    text = {
                        Text("這筆${what}是「${if (tr.buy) "買進" else "賣出"} ${tr.symbol}」時一起記的。\n刪除會連同這筆買賣一起刪掉，持股、成本會跟著變（可以復原）。")
                    },
                    confirmButton = {
                        TextButton(onClick = { vm.linkedDeleteAsk = null; vm.deleteTrade(tr.id) }) {
                            Text("一起刪除", color = LocalCute.current.expense)
                        }
                    },
                    dismissButton = { TextButton(onClick = { vm.linkedDeleteAsk = null }) { Text("取消") } },
                )
            }
        }
        // 左滑刪分期：只刪這期／整組刪除（使用者 12/12）
        vm.instDeleteAsk?.let { tid ->
            val t = vm.data.txns.firstOrNull { it.id == tid }
            if (t == null) vm.instDeleteAsk = null
            else InstDeleteDialog(vm, t, onDismiss = { vm.instDeleteAsk = null })
        }
        ConfettiOverlay(vm)
        SnackbarHost(
            snackbar,
            // 寬版沒有底部導覽列
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = if (wide) 16.dp else 90.dp),
        )
        // 開 App 要解鎖（使用者 12/12）：鎖著就蓋上鎖住的畫面；從小工具記一筆的那一頁不蓋，記完（離開記一筆）又蓋回來、不自動跳解鎖
        val quickOpen = tw.moneybook.app.isQuickAdd(openRequest)
        if (vm.locked && !quickOpen && !(vm.lockBypass && topNow is Route.Edit)) LockScreen(vm, auto = !vm.lockBypass)
    }
}

@Composable
private fun MainTabs(
    vm: MoneyViewModel,
    tab: Int,
    onTab: (Int) -> Unit,
    onAdd: () -> Unit,
    onEdit: (Long) -> Unit,
    open: (String) -> Unit,
) {
    // 寬版：導覽列在旁邊（App 最外面）；帳戶、我的置中最寬 600dp，首頁（摘要＋明細）、日曆（日曆＋當天明細）、統計（兩欄）用整個寬度
    val wide = isWide()
    val center = wide && (tab == 1 || tab == 3)
    // 明細多選（使用者 12/25）：換到別的分頁、日曆就結束；直拿時下面一排按鈕放在導覽列的位置，寬版浮在下面
    LaunchedEffect(tab, vm.homeCalendar) { if (tab != 0 || vm.homeCalendar) vm.homePick = null }
    val pick = vm.homePick.takeIf { tab == 0 && !vm.homeCalendar }
    // 直拿、橫拿那一排按鈕在不同位置：開著的視窗記在這裡、畫在最下面，轉方向才不會不見（使用者 12/25）
    val pickSt = remember(pick == null) { PickState() }
    NavFrame(wide, content = {
        Box(
            Modifier.fillMaxSize().statusBarsPadding().then(if (wide) Modifier.navigationBarsPadding() else Modifier),
            contentAlignment = Alignment.TopCenter,
        ) {
            Box(Modifier.fillMaxHeight().pageMax(center).fillMaxWidth()) {
            when (tab) {
                0 -> if (vm.homeCalendar) CalendarScreen(vm, onEdit) else HomeScreen(
                    vm, onEdit,
                    onManageBooks = { open("books") },
                    onReimb = { open("reimb") },
                    onFxPending = { open("fxpending") },
                    onDrill = { open("drill") },
                    onEditPend = { id, amt -> open(if (amt != null) "pend:$id:$amt" else "pend:$id") },
                    onPreorder = { open(it) },
                )
                1 -> AccountsScreen(vm, onOpen = { vm.accMonths.remove(it); open("account:$it") }, onAsset = { open("asset") }, onInvest = { open("invest") })
                2 -> StatsScreen(vm, onSearch = { open("search") }, onDrill = { open("drill") }, onLayout = { open("layout:$it") }, onAsset = { open("asset") }, onDay = { open("day:$it") }, onReview = { open("review:$it") })
                else -> MeScreen(vm, open)
            }
            }
            if (wide && pick != null) PickActions(vm, pick, { vm.homePick = null }, Modifier.align(Alignment.BottomCenter).widthIn(max = 600.dp), host = pickSt)
        }
    }, bar = {
        // 寬版的導覽列在 App 最外面（每一頁都有，見 MoneyApp 的 AppFrame）
        if (!wide) {
            if (pick != null) PickActions(vm, pick, { vm.homePick = null }, navPad = true, host = pickSt) else BottomBar(tab, onTab, onAdd)
        }
    })
    if (pick != null) PickDialogs(vm, pick, pickSt) { vm.homePick = null }
}

/** 分頁（明細、日曆、帳戶、統計、我的）捲到最底要留的空間：直拿時記一筆的 ＋ 會往上凸出 22dp，再留一點縫隙；寬版的 ＋ 在旁邊，不用多留 */
internal fun tabBottom(wide: Boolean) = if (wide) 24.dp else 48.dp

@Composable
private fun BottomBar(tab: Int, onTab: (Int) -> Unit, onAdd: () -> Unit) {
    val cute = LocalCute.current
    val primary = MaterialTheme.colorScheme.primary
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(12.dp, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp), clip = false)
            .background(cute.card, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            Tabs.forEachIndexed { i, t ->
                if (i == 2) Spacer(Modifier.size(64.dp))
                val on = i == tab
                // 選取時整顆（圖示加文字）一起變色
                Column(
                    Modifier.weight(1f).padding(horizontal = 3.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (on) cute.soft else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { onTab(i) }
                        .padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(t.icon, contentDescription = t.label, tint = if (on) primary else cute.sub, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(t.label, fontSize = 11.sp, color = if (on) primary else cute.sub)
                }
            }
        }
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .offset(y = (-22).dp)
                .size(62.dp)
                .shadow(8.dp, RoundedCornerShape(22.dp), clip = false)
                .clip(RoundedCornerShape(22.dp))
                .background(cute.btn)
                .clickable(onClick = onAdd),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                androidx.compose.material.icons.Icons.Filled.Add,
                contentDescription = "記一筆",
                tint = cute.onBtn,
                modifier = Modifier.size(34.dp),
            )
        }
    }
}
