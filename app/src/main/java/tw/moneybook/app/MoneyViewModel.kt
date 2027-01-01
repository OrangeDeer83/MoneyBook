package tw.moneybook.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.SharedFlow
import kotlin.math.roundToLong
import java.time.LocalDate
import java.time.YearMonth

/** 統計頁點進某個分類/標籤時要列出的記錄 */
class Drill(
    val title: String,
    val mode: Int,
    val pred: (Txn) -> Boolean,
    val amt: (Txn) -> Long,
    /** 從支出分類點進來時是那個分類（上面畫近 12 個月走勢）；標籤、未細分、手續費這些是 null */
    val catId: Long? = null,
)

/** 畫面下方的提示訊息，可以附一個動作按鈕（例如復原） */
class UiMsg(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null)

/** 記一筆畫面送出的內容 */
data class TxnDraft(
    val type: TxType,
    val amount: Long,
    val categoryId: Long?,
    val accountId: Long?,
    val toAccountId: Long?,
    val day: Long,
    val note: String,
    val tags: List<String>,
    val installments: Int,
    /** 分期已經繳了幾期：只記第 instPaid+1 期以後，第一筆落在 day（下一期要繳的那天） */
    val instPaid: Int = 0,
    val fee: Long = 0L,
    val discount: Long = 0L,
    /** 報銷明細（每個對象一項），空的代表不報銷 */
    val reimbItems: List<ReimbItem> = emptyList(),
    /** 當天的幾點幾分（分鐘數），-1 是沒有時間 */
    val time: Int = -1,
    /** 外幣金額（最小單位）：動到外幣帳戶時外幣帳戶實際增減的金額，0 = 沒有外幣 */
    val fxAmount: Long = 0L,
    /** 信用卡的入帳月份（202611）；0 = 依日期自動 */
    val billMonth: Int = 0,
    /** 台幣帳戶刷外幣：外幣金額（最小單位）、幣別、是否還沒請款（amount 是預估或實際請款的台幣） */
    val fxSpendAmount: Long = 0L,
    val fxSpendCur: String = "",
    val fxPending: Boolean = false,
    /** 欠款：別人先幫我付的部分，每個人一項（空的＝沒有欠款）；帳戶只扣剩下我自己付的那一份（見 Debt.kt） */
    val debtItems: List<DebtItem> = emptyList(),
    /** 預算外：0＝跟著分類、1＝預算外、2＝算預算（只有支出有意義，見 Budget.kt） */
    val budgetOut: Int = 0,
    /** 存好後這一筆裡要互相抵銷的人（同一個人兩邊都有，在「報銷／欠款」頁按完成時選的，見 withSameTxnOffset） */
    val offsetWho: List<String> = emptyList(),
    /** 從刷卡通知「改一下」記的：是哪則通知（只有新增時用；修改時留著原本的） */
    val noti: NotiSrc? = null,
    /** 退款：退的是哪一筆支出（只有記在「不算收入」分類的收入有用；0＝沒選，見 Refund.kt） */
    val refundOf: Long = 0L,
    /** 預估金額（預先授權記的，還沒請款；只有支出） */
    val est: Boolean = false,
    /** 店家（選填，轉帳沒有） */
    val shop: String = "",
    /** 銀行寫的商店（刷卡通知連起來的才有；按「商店對錯了」清掉） */
    val bankShop: String = "",
)

/** 一次收款：第 index 個報銷對象收到 amount；chase = 收得比剩下的少時，是否繼續追 */
class ReimbReceipt(val txnId: Long, val index: Int, val amount: Long, val chase: Boolean, val fx: Long = 0L, val accountId: Long? = null)

/**
 * 套用欠款名單（新的、或還沒有還款記錄的）：自己付的 = 總額 − 欠款合計；全部都欠別人時沒有帳戶；
 * 外幣消費依金額比例把外幣分給每個人；自己付的是 0 時沒有東西要請款。
 */
private fun withDebt(t: Txn, items: List<DebtItem>): Txn {
    val list = items.filter { it.who.isNotBlank() && it.amount > 0L }.map { it.copy(who = it.who.trim(), pays = emptyList(), done = false) }
    if (t.type != TxType.EXPENSE || list.isEmpty()) return t.copy(debtItems = emptyList(), debtSelf = 0L)
    val self = (t.recorded - list.sumOf { it.amount }).coerceAtLeast(0L)
    val withUnits = if (t.isFxSpend) splitDebtUnits(list, t.recorded, t.fxSpendAmount) else list
    return t.copy(debtItems = withUnits, debtSelf = self, accountId = if (self > 0L) t.accountId else null, fxPending = t.fxPending && self > 0L)
}

private fun capItems(t: Txn, items: List<ReimbItem>): List<ReimbItem> = capReimbItems(t.reimbCap, items)

/** 報銷總額不能超過 cap（原價 + 手續費）；沒有收款紀錄又是 0 元的對象直接拿掉。記一筆畫面預覽抵銷金額也用這個 */
internal fun capReimbItems(cap: Long, items: List<ReimbItem>): List<ReimbItem> {
    var left = cap
    val out = ArrayList<ReimbItem>()
    for (i in items) {
        if (i.closed || i.pays.isNotEmpty()) {
            left -= i.effective
            out.add(i)
        } else {
            val a = i.amount.coerceIn(0L, left.coerceAtLeast(0L))
            if (a > 0L) {
                left -= a
                out.add(i.copy(amount = a))
            }
        }
    }
    return out
}

class MoneyViewModel(app: Application) : AndroidViewModel(app) {
    companion object {
        /** 目前開著的畫面（通知上的按鈕、定時檢查要用同一份資料，免得兩邊各存一份互相蓋掉） */
        @Volatile
        var live: java.lang.ref.WeakReference<MoneyViewModel>? = null
    }

    private val store = Store(app.filesDir)

    var data by mutableStateOf(store.load().also { Money.sync(it) })
        private set
    var month by mutableStateOf(YearMonth.now())

    /** 帳戶明細各自看到哪個月：點進某一筆再返回，要留在原本看的月份（從帳戶清單重新點進來才回到本月） */
    val accMonths = HashMap<Long, YearMonth>()

    /** 統計頁：0 月, 1 年, 2 區間, 3 趨勢 */
    var statMode by mutableIntStateOf(0)

    // 統計頁其他狀態也放在這裡：點進明細再返回時，要回到原本的收入／支出、展開的項目和捲動位置
    var statKind by mutableIntStateOf(0)
    var statGroup by mutableIntStateOf(0)
    /** 趨勢分頁的期間：近 6、12 個月，0 是全部，-1 是自訂（statTrendFrom～statTrendTo，不存檔） */
    var statTrendN by mutableIntStateOf(6)
    var statTrendFrom by mutableStateOf<YearMonth?>(null)
    var statTrendTo by mutableStateOf<YearMonth?>(null)
    var statGross by mutableStateOf(false)
    var statExpanded by mutableStateOf(setOf<String>())
    var statSelected by mutableIntStateOf(-1)
    val statListState = androidx.compose.foundation.lazy.LazyListState()
    /** 橫拿統計頁的另一欄 */
    val statListState2 = androidx.compose.foundation.lazy.LazyListState()
    // 首頁、日曆、我的的捲動位置：進到子頁再回來時要停在原處
    val homeListState = androidx.compose.foundation.lazy.LazyListState()
    val calListState = androidx.compose.foundation.lazy.LazyListState()
    // 寬版（橫拿、平板）首頁：左邊摘要、右邊明細各自的捲動位置；homeWasWide 記上一次是哪一種，轉方向時把明細的位置對過去
    val homeLeftState = androidx.compose.foundation.lazy.LazyListState()
    val homeWideState = androidx.compose.foundation.lazy.LazyListState()
    var homeWasWide: Boolean? = null
    // 明細與日曆合併成同一個分頁：true 顯示日曆，false 顯示明細列表
    var homeCalendar by mutableStateOf(false)
    /** 明細多選中選到的記錄（使用者 12/25）；null＝沒有在多選 */
    var homePick by mutableStateOf<Set<Long>?>(null)
    // 日曆選到的日期：切到別的分頁再回來要還在
    var calSelected by mutableLongStateOf(LocalDate.now().toEpochDay())
    /** 別人分享的帳（從 LINE 等分享給記帳本、或在報銷頁貼上的文字）：匯入畫面讀它，見 DebtShare.kt */
    var shareText by mutableStateOf<String?>(null)
    // 報銷／欠款頁：正在看誰的頁面、總覽在哪個分頁；從那裡點帳單去記一筆修改，回來要停在原處
    var reimbPerson by mutableStateOf<String?>(null)
    /**
     * 從記一筆「前往」某人的紀錄（那個人、哪一筆帳）：在那個人的頁面上動到這筆帳的紀錄亮底色、返回直接離開報銷頁。
     * 換到別頁或離開報銷頁就清掉；從那裡點帳單去修改，回來也不算前往了（就是一般的人頁，返回回總覽）。
     */
    var reimbGoto by mutableStateOf<Pair<String, Long>?>(null)
    /** 從明細點一列收款／還款過來的：是哪一次（見 payGroupKey），只亮那一次；從記一筆前往的是 null，動到那筆帳的都亮 */
    var reimbGotoKey: String? = null
    /** 紀錄裡展開了哪幾次（見 ui/Reimb.kt 的 Rec.key）；離開報銷／欠款才清掉 */
    var reimbOpenRecs by mutableStateOf<Set<String>>(emptySet())
    /** 總覽正在看哪一次分帳結清（從明細點過來也用它） */
    var reimbShowSettle by mutableStateOf<Long?>(null)
    var reimbTab by mutableIntStateOf(0)
    // 報銷／欠款頁的捲動位置：總覽每個分頁一個、每個人的頁面一個；回到這一頁時停在原本的位置，離開報銷／欠款才清掉
    val reimbLists = HashMap<Int, androidx.compose.foundation.lazy.LazyListState>()
    val reimbScrolls = HashMap<String, androidx.compose.foundation.ScrollState>()
    // 某個人的頁面：在看哪個分頁（0 欠我、1 我欠、2 紀錄）、哪些「已結清的 N 筆」展開了；離開報銷／欠款才清掉
    val reimbPersonTab = HashMap<String, Int>()
    val reimbPersonLists = HashMap<String, androidx.compose.foundation.lazy.LazyListState>()
    val reimbOpenFolds = HashSet<String>()
    val meListState = androidx.compose.foundation.lazy.LazyListState()
    val accListState = androidx.compose.foundation.lazy.LazyListState()
    // 帳戶分頁：是否顯示已隱藏的帳戶（每次開 App 都先隱藏）
    var accShowHidden by mutableStateOf(false)

    /** 記一筆的店家格打開或收起來；存在設定裡，重開 App 後保留 */
    /** 寬版導覽列放右邊（記一筆開在左邊）；false＝左邊 */
    fun setRailRight(right: Boolean) {
        if (data.prefs.railRight != right) update { d -> d.copy(prefs = d.prefs.copy(railRight = right)) }
    }

    fun setShopOpen(open: Boolean) {
        if (data.prefs.shopOpen != open) update { d -> d.copy(prefs = d.prefs.copy(shopOpen = open)) }
    }

    /** 收折或展開帳戶分頁的某個類型；狀態存在設定裡，重開 App 後保留 */
    fun toggleAccGroup(type: AccountType) {
        update { d ->
            val cur = d.prefs.collapsedAccTypes
            d.copy(prefs = d.prefs.copy(collapsedAccTypes = if (type.name in cur) cur - type.name else cur + type.name))
        }
    }
    /** 某一頁目前的卡片排版（沒調整過是預設排版） */
    fun cardLayout(page: CardPage): CardLayout =
        page.normalize(data.prefs.cardLayouts[page.key]?.let { CardLayout.decode(it) })

    /** 趨勢頁「分類走勢」挑的分類（空的＝回到預設） */
    fun setTrendCats(ids: List<Long>) {
        update { d -> d.copy(prefs = d.prefs.copy(trendCats = ids.distinct().take(3))) }
    }

    fun setCardLayout(page: CardPage, l: CardLayout) {
        update { d -> d.copy(prefs = d.prefs.copy(cardLayouts = d.prefs.cardLayouts + (page.key to l.encode()))) }
    }

    /** 統計頁卡片的「隱藏這張」：跳提示可以復原 */
    fun hideCard(page: CardPage, id: String) {
        val before = cardLayout(page)
        setCardLayout(page, page.hide(before, id))
        _messages.tryEmit(UiMsg("已隱藏「${page.name(id)}」", "復原") { setCardLayout(page, before) })
    }

    /** 編輯頁的「恢復預設」：跳提示可以復原 */
    fun resetCardLayout(page: CardPage) {
        val before = cardLayout(page)
        update { d -> d.copy(prefs = d.prefs.copy(cardLayouts = d.prefs.cardLayouts - page.key)) }
        _messages.tryEmit(UiMsg("已恢復預設排版", "復原") { setCardLayout(page, before) })
    }

    // ───────── 自組桌面小工具（見 WidgetLayout.kt） ─────────

    /** 新增一份排版（範例排版），回傳 id */
    fun newWidgetLayout(): Long {
        val d = data
        val id = d.nextId
        val n = d.widgetLayouts.size + 1
        val name = if (n == 1) "每天看" else "排版 $n"
        commit(d.copy(widgetLayouts = d.widgetLayouts + WBlocks.example(id, name, d), nextId = id + 1))
        return id
    }

    /** 改一份排版（排版頁每改一下就存；桌面上的小工具跟著更新） */
    fun saveWidgetLayout(l: WLayout) {
        val d = data
        if (d.widgetLayouts.firstOrNull { it.id == l.id } == l) return
        commit(d.copy(widgetLayouts = d.widgetLayouts.map { if (it.id == l.id) l else it }))
    }

    /** 刪掉一份排版，可以復原（放回原本的位置） */
    fun deleteWidgetLayout(id: Long) {
        val d = data
        val i = d.widgetLayouts.indexOfFirst { it.id == id }
        if (i < 0) return
        val l = d.widgetLayouts[i]
        commit(d.copy(widgetLayouts = d.widgetLayouts.filter { it.id != id }))
        _messages.tryEmit(UiMsg("已刪除排版「${l.name}」", "復原") {
            val now = data
            if (now.widgetLayouts.none { it.id == id }) {
                val list = now.widgetLayouts.toMutableList()
                list.add(i.coerceAtMost(list.size), l)
                commit(now.copy(widgetLayouts = list))
            }
        })
    }

    /** 排版頁的「恢復範例」：區塊回到範例的樣子（名字、外觀不動），可以復原 */
    fun resetWidgetLayout(id: Long) {
        val l = data.widgetLayouts.firstOrNull { it.id == id } ?: return
        val ex = WBlocks.example(l.id, l.name, data)
        saveWidgetLayout(l.copy(layout = ex.layout, opts = ex.opts))
        _messages.tryEmit(UiMsg("已恢復範例排版", "復原") { saveWidgetLayout(l) })
    }

    /** 首頁預算的「錢花在哪」：小工具點預算的區塊進來時打開（首頁用掉就清掉） */
    var rankAsk by mutableStateOf(false)

    /** 總資產頁的期間：近 6、12 個月，0 是全部，-1 是自訂（assetFrom～assetTo，不存檔；跟趨勢分頁分開記） */
    var assetRange by mutableIntStateOf(12)
    var assetFrom by mutableStateOf<YearMonth?>(null)
    var assetTo by mutableStateOf<YearMonth?>(null)
    var statYear by mutableIntStateOf(LocalDate.now().year)
    var rangeStart by mutableLongStateOf(LocalDate.now().withDayOfMonth(1).toEpochDay())
    var rangeEnd by mutableLongStateOf(LocalDate.now().toEpochDay())

    var drill by mutableStateOf<Drill?>(null)

    fun setRange(a: Long, b: Long) {
        rangeStart = minOf(a, b)
        rangeEnd = maxOf(a, b)
    }
    var celebrateTick by mutableIntStateOf(0)
        private set

    // ───── 開 App 要解鎖（見 Lock.kt） ─────

    /** 鎖著：畫面蓋上鎖住的畫面。打開 App（這個畫面建立）時，有開解鎖就先鎖著 */
    var locked by mutableStateOf(data.prefs.lockOn)
        private set

    /** 鎖著的時候從桌面小工具或通知「記一筆」：只開記一筆，記完回到鎖住的畫面 */
    var lockBypass by mutableStateOf(false)

    /** 正在叫手機的解鎖視窗（舊手機會開另一個畫面，離開、回來不算） */
    var authing = false

    private var leftAt = 0L

    /** 離開 App（回到桌面、切到別的 App） */
    fun onLeave(now: Long) {
        if (!authing) leftAt = now
    }

    /** 回到 App：離開超過設定的時間就鎖起來 */
    fun onReturn(now: Long) {
        if (!authing && shouldRelock(data.prefs.lockOn, data.prefs.lockAfter, leftAt, now)) {
            locked = true
            lockBypass = false
        }
        leftAt = 0L
    }

    fun unlocked() {
        locked = false
        lockBypass = false
    }

    /** 隱私與安全的設定；打開解鎖時不會馬上鎖（人就在 App 裡） */
    fun setLock(on: Boolean? = null, after: Int? = null, secure: Boolean? = null, widgets: Boolean? = null) {
        update { d ->
            d.copy(prefs = d.prefs.copy(
                lockOn = on ?: d.prefs.lockOn,
                lockAfter = after ?: d.prefs.lockAfter,
                lockSecure = secure ?: d.prefs.lockSecure,
                lockWidgets = widgets ?: d.prefs.lockWidgets,
            ))
        }
        if (on == false) unlocked()
        if (on != null) toast(if (on) "已打開：開記帳本要解鎖" else "已關掉解鎖")
    }

    /** 把金額蓋起來（首頁的眼睛、隱私與安全） */
    fun setHideAmounts(on: Boolean) = update { it.copy(prefs = it.prefs.copy(hideAmounts = on)) }

    /** 年度回顧的首頁泡泡：點了或關掉，這一年就不再冒 */
    fun setReviewSeen(year: Int) { if (data.prefs.reviewSeen < year) update { it.copy(prefs = it.prefs.copy(reviewSeen = year)) } }

    private val _messages = MutableSharedFlow<UiMsg>(extraBufferCapacity = 8)
    val messages: SharedFlow<UiMsg> = _messages

    fun toast(msg: String) {
        _messages.tryEmit(UiMsg(msg))
    }

    /**
     * 買賣連動的轉帳（買賣時一起記的銀行 ⇄ 投資帳戶轉帳）歸買賣管：不能直接改或單獨刪。
     * linkedEditAsk／linkedDeleteAsk 是要詢問的那筆轉帳 id（畫面彈出提示）；openTradeEdit 是要開修改視窗的買賣 id。
     */
    var linkedEditAsk by mutableStateOf<Long?>(null)
    var linkedDeleteAsk by mutableStateOf<Long?>(null)
    /** 刪分期的某一期要問：只刪這期／整組刪除（左滑、修改頁的垃圾桶都問；使用者 12/12，草圖 ci-out/inst_regroup.png ①） */
    var instDeleteAsk by mutableStateOf<Long?>(null)
    var openTradeEdit by mutableStateOf<Long?>(null)

    /** 這筆轉帳連動的買賣；不是連動的轉帳回傳 null */
    fun linkedTradeOf(txnId: Long): Trade? = data.trades.firstOrNull { it.txnId == txnId }

    /** 這筆收入是記現金股利時一起記的（一樣歸股利管，不能直接改或單獨刪）；openDivEdit 是要開修改視窗的股利 id */
    fun linkedDivOf(txnId: Long): Dividend? = data.divByTxn[txnId]
    var openDivEdit by mutableStateOf<Long?>(null)

    /** 剛存好（新增或修改）的那一筆：列表頁回來時把它捲到畫面中間，捲完就清掉 */
    var savedTxnId by mutableStateOf<Long?>(null)

    /** 撒花：只在新增記錄時觸發，播過就不再重播 */
    var celebratePlayed = 0

    private val appContext = app.applicationContext

    init {
        live = java.lang.ref.WeakReference(this)
        // 自己的圖片：沒有帳本、帳戶、分類用到的（換掉或刪掉的）在打開 App 時清掉；刪除後按「復原」還找得回來。
        // 當作貼紙貼在別張圖上的也算有用到（下次還要能修改）
        val used = data.usedPicIds()
        if (data.pics.keys.any { it !in used }) data = data.copy(pics = data.pics.filterKeys { it in used })
        // 最近分期紀錄只留 30 天
        val now = System.currentTimeMillis()
        if (data.instLogs.any { now - it.at >= INST_LOG_KEEP_MS }) data = data.copy(instLogs = data.instLogs.filter { now - it.at < INST_LOG_KEEP_MS })
        // 舊版刪掉「不追了」的收款後卡住的報銷（結案卻沒有收款）：恢復成還沒收
        data = data.withStuckReimbReopened()
        tw.moneybook.app.ui.UserPics.sync(data.pics)
        // 訂閱到期通知：每次打開 App 重排一次定時檢查（換時區、改時間後也對得上）
        try {
            tw.moneybook.app.notify.SubNotifier.schedule(appContext, data.prefs)
        } catch (_: Exception) {
        }
        // 更新到會讀刷卡通知的版本後補一次：之前「收到的通知」裡的刷卡也放進待確認（等畫面接上提示再說）
        viewModelScope.launch {
            val n = try {
                tw.moneybook.app.notify.CardPendLog.backfillOnce(appContext, data)
            } catch (_: Exception) {
                0
            }
            if (n > 0) {
                // 等畫面開始接提示再送（沒人接的提示會被丟掉；手機慢的時候畫面還沒好）
                kotlinx.coroutines.withTimeoutOrNull(15_000) { _messages.subscriptionCount.first { it > 0 } }
                kotlinx.coroutines.delay(1500)
                toast("之前收到的 $n 筆刷卡放進待確認了")
            }
        }
    }

    override fun onCleared() {
        if (live?.get() === this) live = null
        super.onCleared()
    }

    private fun commit(d0: AppData) {
        // 原本那筆刪掉了：退款的連結拿掉（變成只是不算收入）
        val d = d0.dropDanglingRefunds()
        Money.sync(d)
        tw.moneybook.app.ui.UserPics.sync(d.pics)
        data = d
        try {
            store.save(d)
            // 訂閱到期通知還掛在手機上：記了、略過了就跟著更新或收掉
            try {
                tw.moneybook.app.notify.SubNotifier.refreshShown(appContext, d)
            } catch (_: Exception) {
            }
            // 預購的「買了嗎？」通知也一樣
            try {
                tw.moneybook.app.notify.PreorderNotifier.refreshShown(appContext, d)
            } catch (_: Exception) {
            }
            // 預估放太久的提醒：都填好、刪掉了就收掉
            try {
                tw.moneybook.app.notify.EstNotifier.refreshShown(appContext, d)
            } catch (_: Exception) {
            }
            // 提醒記帳：今天記了一筆就收掉
            try {
                tw.moneybook.app.notify.RemindNotifier.refreshShown(appContext, d)
            } catch (_: Exception) {
            }
            // 讓桌面上的小工具跟著更新
            viewModelScope.launch {
                try {
                    tw.moneybook.app.widget.updateAllWidgets(appContext)
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
            toast("存檔失敗，請確認手機空間")
        }
    }

    private inline fun update(f: (AppData) -> AppData) = commit(f(data))

    // ───────── 記錄 ─────────

    fun saveTxn(editId: Long?, dr: TxnDraft) {
        val d = data
        if (editId != null) {
            val old = d.txns.firstOrNull { it.id == editId } ?: return
            // 欠款已經有還款記錄：金額、手續費／優惠、帳戶、外幣、欠款名單都不動（畫面也不讓改），只改分類、日期、備註、標籤
            val locked = old.debtItems.any { it.pays.isNotEmpty() || it.done } && dr.type == TxType.EXPENSE
            var t = old.copy(
                type = dr.type, amount = dr.amount, categoryId = dr.categoryId,
                accountId = dr.accountId, toAccountId = dr.toAccountId, day = dr.day,
                note = dr.note, tags = dr.tags,
                fee = dr.fee, discount = if (dr.type == TxType.EXPENSE) dr.discount else 0L,
                adjust = old.adjust && dr.type != TxType.TRANSFER,
                time = dr.time,
                fxAmount = dr.fxAmount,
                billMonth = dr.billMonth,
                fxSpendAmount = dr.fxSpendAmount, fxSpendCur = dr.fxSpendCur, fxPending = dr.fxPending && dr.fxSpendAmount > 0L,
                budgetOut = if (dr.type == TxType.EXPENSE) dr.budgetOut else 0,
                shop = if (dr.type == TxType.TRANSFER) "" else dr.shop, bankShop = if (dr.type == TxType.TRANSFER) "" else dr.bankShop,
            ).withRefund(d, dr.refundOf).copy(est = dr.est && dr.type == TxType.EXPENSE)
            t = if (locked) {
                t.copy(
                    amount = old.amount, fee = old.fee, discount = old.discount, accountId = old.accountId,
                    fxSpendAmount = old.fxSpendAmount, fxSpendCur = old.fxSpendCur, fxPending = old.fxPending,
                    debtItems = old.debtItems, debtSelf = old.debtSelf,
                )
            } else withDebt(t, dr.debtItems)
            t = t.withItems(if (dr.type == TxType.EXPENSE) capItems(t, dr.reimbItems) else emptyList())
            val saved = d.copy(txns = sortTxns(d.txns.map { if (it.id == editId) t else it }))
            // 分期的某一期：記到最近分期紀錄（同一期同一天併成一筆）
            commitWithOffsets(if (old.instGroup != null) saved.withInstEdit(old, t, System.currentTimeMillis()) else saved, editId, dr.offsetWho)
            savedTxnId = editId
            return
        }
        var next = d.nextId
        val bookId = d.currentBook.id
        val debt = dr.type == TxType.EXPENSE && dr.debtItems.isNotEmpty()
        // 欠款不分期
        val n = if (dr.type == TxType.EXPENSE && !debt) dr.installments.coerceIn(1, 60) else 1
        val list = ArrayList<Txn>()
        if (n == 1) {
            list.add(singleTxn(d, dr, next++, bookId))
        } else {
            list.addAll(buildInst(dr, n, next, bookId))
            next += list.size
        }
        commitWithOffsets(d.copy(txns = sortTxns(d.txns + list), nextId = next), list.first().id, if (n == 1) dr.offsetWho else emptyList())
        savedTxnId = list.first().id
        if (d.prefs.celebrate) celebrateTick++
        if (n > 1) toast(
            if (dr.instPaid > 0) "已建立 ${list.size} 期分期（已繳 ${n - list.size} 期），${instPaidText(dr.amount, n, n - list.size)}"
            else "已建立 $n 期分期，${instSplitText(dr.amount, n)}"
        )
    }

    /** 新增一筆（不分期）：記一筆和匯入別人分享的帳共用 */
    private fun singleTxn(d: AppData, dr: TxnDraft, id: Long, bookId: Long): Txn =
        Txn(
            id = id, bookId = bookId, type = dr.type, amount = dr.amount,
            categoryId = dr.categoryId, accountId = dr.accountId, toAccountId = dr.toAccountId,
            day = dr.day, note = dr.note, tags = dr.tags, time = dr.time,
            fee = dr.fee, discount = if (dr.type == TxType.EXPENSE) dr.discount else 0L,
            fxAmount = dr.fxAmount,
            billMonth = dr.billMonth,
            // 分期（n > 1）不支援外幣消費：這裡只有單筆
            fxSpendAmount = dr.fxSpendAmount, fxSpendCur = dr.fxSpendCur, fxPending = dr.fxPending && dr.fxSpendAmount > 0L,
            budgetOut = if (dr.type == TxType.EXPENSE) dr.budgetOut else 0,
            noti = dr.noti,
            shop = if (dr.type == TxType.TRANSFER) "" else dr.shop, bankShop = if (dr.type == TxType.TRANSFER) "" else dr.bankShop,
        ).withRefund(d, dr.refundOf).copy(est = dr.est && dr.type == TxType.EXPENSE).let { withDebt(it, dr.debtItems) }.let {
            it.withItems(
                if (dr.type == TxType.EXPENSE) capItems(it, dr.reimbItems.map { i -> i.copy(pays = emptyList(), closed = false) })
                else emptyList()
            )
        }

    /**
     * 匯入別人分享的帳（見 DebtShare.kt）：每一筆是 (草稿, 對方那筆的代號)，一次記好，可以復原。
     */
    fun importShared(list: List<Pair<TxnDraft, String>>, msgName: String = "", who: String = "") {
        if (list.isEmpty()) return
        // 記住訊息裡的名字記成誰，下次匯入直接填好、分享時訊息裡也寫這個名字（使用者 12/24）
        val d0 = data
        val al = if (msgName.isBlank()) d0.prefs.shareAlias else d0.prefs.shareAlias.withAlias(who, msgName)
        val d = if (al == d0.prefs.shareAlias) d0 else d0.copy(prefs = d0.prefs.copy(shareAlias = al))
        var next = d.nextId
        val bookId = d.currentBook.id
        val added = list.map { (dr, key) -> singleTxn(d, dr, next++, bookId).copy(shareKey = key) }
        val ids = added.map { it.id }.toSet()
        commit(d.copy(txns = sortTxns(d.txns + added), nextId = next))
        _messages.tryEmit(UiMsg("已匯入 ${added.size} 筆", "復原") {
            val now = data
            // 名字對照也改回去（之後沒再改過的話）
            val p = if (now.prefs.shareAlias == al) now.prefs.copy(shareAlias = d0.prefs.shareAlias) else now.prefs
            commit(now.copy(txns = now.txns.filter { it.id !in ids }, prefs = p))
        })
    }

    /**
     * 分享欠款：記住自己在對方那邊的名字、訊息裡寫的對方名字（who 是這邊記的名字，alias 跟它一樣就不用記）；
     * 第一次分享時產生代號；code 是要不要附代碼，每個人分開記。回傳代號
     */
    fun prepareShare(myName: String, who: String = "", alias: String = "", code: Boolean = false): String {
        val p = data.prefs
        val id = p.shareId.ifEmpty { newShareId() }
        val w = who.trim()
        val a = alias.trim()
        val al = if (w.isEmpty()) p.shareAlias else if (a.isEmpty()) p.shareAlias - w else p.shareAlias.withAlias(w, a)
        val cs = if (w.isEmpty()) p.shareCode else if (code) p.shareCode + w else p.shareCode - w
        if (p.myName != myName.trim() || p.shareId != id || al != p.shareAlias || cs != p.shareCode) {
            update { it.copy(prefs = it.prefs.copy(myName = myName.trim(), shareId = id, shareAlias = al, shareCode = cs)) }
        }
        return id
    }

    /** 照 dr 拆成 n 期分期的記錄，id 從 startId 開始（也是分組 id）；記一筆和整組重新編輯共用 */
    private fun buildInst(dr: TxnDraft, n: Int, startId: Long, bookId: Long, group: Long = startId): List<Txn> {
        var next = startId
        val list = ArrayList<Txn>()
        run {
            // 已經繳了 paid 期：只記第 paid+1 期以後，第 paid+1 期落在選的日期（下一期要繳的那天）
            val paid = dr.instPaid.coerceIn(0, n - 1)
            val amounts = instAmounts(dr.amount, n, paid)
            val start = LocalDate.ofEpochDay(dr.day)
            for (i in paid until n) {
                val k = (i - paid).toLong()
                list.add(
                    Txn(
                        id = next++, bookId = bookId, type = dr.type,
                        amount = amounts[i - paid],
                        categoryId = dr.categoryId, accountId = dr.accountId, toAccountId = null,
                        day = start.plusMonths(k).toEpochDay(),
                        note = dr.note, tags = dr.tags, time = dr.time,
                        instGroup = group, instIndex = i + 1, instTotal = n,
                        // 分期：每一期的入帳月份依序往後一個月
                        billMonth = billMonthFromCode(dr.billMonth)?.let { m -> billCode(m.plusMonths(k)) } ?: 0,
                        // 手續費、優惠算第 1 期：已經繳過第 1 期就不記
                        fee = if (i == 0) dr.fee else 0L,
                        discount = if (i == 0) dr.discount else 0L,
                        budgetOut = if (dr.type == TxType.EXPENSE) dr.budgetOut else 0,
                        noti = dr.noti,
                        shop = dr.shop, bankShop = dr.bankShop,
                    ).let {
                        // 每個報銷對象的金額也平均分到每一期
                        val shares = dr.reimbItems.map { r ->
                            r.copy(amount = r.amount / n + if (i == 0) r.amount % n else 0L, pays = emptyList(), closed = false)
                        }
                        it.withItems(capItems(it, shares))
                    }
                )
            }
        }
        return list
    }

    /**
     * 把 old 這幾筆換成 added（整組刪除、整組重新編輯、剩下的期數），提示可以復原；
     * log 記到最近分期紀錄（按提示的「復原」就把那筆紀錄拿掉）
     */
    private fun replaceTxns(old: List<Txn>, added: List<Txn>, text: String, nextId: Long? = null, log: InstLog? = null) {
        val d = data
        val oldIds = old.map { it.id }.toSet()
        val addIds = added.map { it.id }.toSet()
        var nd = d.copy(txns = sortTxns(d.txns.filter { it.id !in oldIds } + added), nextId = nextId ?: d.nextId)
        val logId = nd.nextId
        if (log != null) nd = nd.withInstLog(log, System.currentTimeMillis())
        commit(nd)
        _messages.tryEmit(UiMsg(text, "復原") {
            val now = data
            val have = now.txns.map { it.id }.toSet()
            commit(now.copy(
                txns = sortTxns(now.txns.filter { it.id !in addIds } + old.filter { it.id !in have }),
                instLogs = if (log != null) now.instLogs.filter { it.id != logId } else now.instLogs,
            ))
        })
    }

    /** 整組的分期紀錄（id、時間在記的時候才給） */
    private fun groupLog(d: AppData, g: Long, kind: Int, title: String, line: String) =
        InstLog(0L, g, 0L, kind, d.instGroupTxns(g).firstOrNull()?.let { d.instName(it) } ?: "分期", title, listOf(line), before = d.instGroupTxns(g))

    /** 整組分期一起刪（可以復原；使用者 12/12） */
    fun deleteInstGroup(id: Long) { Money.shown {
        val d = data
        val t = d.txns.firstOrNull { it.id == id } ?: return
        val g = t.instGroup ?: return deleteWithUndo(id, askInst = false)
        val old = d.instGroupTxns(g)
        replaceTxns(
            old, emptyList(), "已刪除整組分期「${d.instName(t)}」（${old.size} 筆）",
            log = groupLog(d, g, INST_DEL_GROUP, "整組刪除", instSummary(old)),
        )
    } }

    /** 整組重新編輯：srcId 那組分期換成照 dr 重新拆的（使用者 12/12，草圖 ci-out/inst_manage.png ②） */
    fun regroupInst(srcId: Long, dr: TxnDraft) { Money.shown {
        val d = data
        val g = d.txns.firstOrNull { it.id == srcId }?.instGroup ?: return
        val old = d.instGroupTxns(g)
        if (old.isEmpty()) return
        val n = dr.installments.coerceIn(2, 60)
        // 分組 id 不變：最近分期紀錄才接得起來
        val list = buildInst(dr, n, d.nextId, old.first().bookId, group = g)
        val paid = dr.instPaid.coerceIn(0, n - 1)
        replaceTxns(
            old, list,
            "已重新記好分期：$n 期" + (if (paid > 0) "已繳 $paid 期" else "") + "，共 ${list.size} 筆",
            d.nextId + list.size,
            log = groupLog(d, g, INST_REGROUP, "整組重新編輯", "${instSummary(old)} → ${instSummary(list)}"),
        )
        savedTxnId = list.first().id
    } }

    /**
     * 剩下的期數（使用者 12/12，草圖 ci-out/inst_manage.png ③④）：第 from 期（含）以後刪掉；
     * payoff＝一次付清，改記一筆 amount 在 day（「分期 9～12/12」，還在同一組）
     */
    fun instRemain(srcId: Long, from: Int, payoff: Boolean, amount: Long, day: Long) { Money.shown {
        val d = data
        val g = d.txns.firstOrNull { it.id == srcId }?.instGroup ?: return
        val gone = instFrom(d.instGroupTxns(g), from)
        if (gone.isEmpty()) return
        val base = gone.first()
        val last = base.instTotal
        if (payoff) {
            val t = instSettleTxn(base, d.nextId, from, amount, day)
            val md = LocalDate.ofEpochDay(day).let { "${it.monthValue}/${it.dayOfMonth}" }
            replaceTxns(
                gone, listOf(t), "已提前結清：第 $from～$last 期改成一筆 ${formatMoney(amount)}", d.nextId + 1,
                log = groupLog(d, g, INST_SETTLE, "提前結清", "第 $from～$last 期改成一筆 ${formatMoney(amount)}（$md）"),
            )
        } else {
            replaceTxns(
                gone, emptyList(), "已刪掉第 $from～$last 期（${gone.size} 筆）",
                log = groupLog(d, g, INST_DROP, "不用付了", "刪掉第 $from～$last 期（${gone.size} 筆）"),
            )
        }
    } }

    /**
     * 最近分期紀錄按「改回去」（使用者 12/12，草圖 ci-out/inst_history2.png）：
     * 這組最後一筆就是「改回」→ 直接拿掉那筆、回到改回之前（不另外記）；
     * 其他 → 改回那次之前，另外記一筆「改回」。都有 4 秒的「復原」
     */
    fun restoreInstLog(id: Long) { Money.shown {
        val d = data
        val e = d.instLogs.firstOrNull { it.id == id } ?: return
        if (d.isLastRestore(e)) {
            val cur = d.instScope(e)
            commit(d.dropInstLog(e))
            _messages.tryEmit(UiMsg("已${instRestoreTitle(e)}", "復原") {
                val now = data
                if (now.instLogs.none { it.id == e.id }) commit(now.applyInstScope(e.copy(before = cur)).copy(instLogs = now.instLogs + e))
            })
            return
        }
        val nd = d.restoreInstLog(e, System.currentTimeMillis()) ?: return
        val x = nd.instLogs.last()
        commit(nd)
        _messages.tryEmit(UiMsg("已${x.title}", "復原") {
            val now = data
            now.instLogs.firstOrNull { it.id == x.id }?.let { commit(now.dropInstLog(it)) }
        })
    } }

    /** 存檔：再把這一筆裡 who 的報銷和欠款互相抵銷（見 withSameTxnOffset）；提示寫實際抵了多少，「復原」只拿掉這幾次抵銷、這筆還在 */
    private fun commitWithOffsets(saved: AppData, txnId: Long, who: List<String>) {
        var after = saved
        val ids = ArrayList<Long>()
        val parts = ArrayList<String>()
        val missed = ArrayList<String>()
        for (w in who) {
            val oid = after.nextId
            val next = after.withSameTxnOffset(txnId, w)
            if (next == null) {
                missed.add(w.trim())
                continue
            }
            after = next
            ids.add(oid)
            val amt = next.txns.first { it.id == txnId }.debtItems.sumOf { i -> i.pays.filter { it.offsetId == oid }.sumOf { it.amount } }
            parts.add("${w.trim()} ${formatMoney(amt)}")
        }
        commit(after)
        if (who.isNotEmpty() && ids.isEmpty()) {
            toast("這筆已經沒有可以互相抵銷的金額，照原本的存")
            return
        }
        if (ids.isEmpty()) return
        val miss = if (missed.isEmpty()) "" else "（${missed.joinToString("、")} 沒有可抵的金額）"
        _messages.tryEmit(UiMsg("已互相抵銷：${parts.joinToString("、")}$miss", "復原") {
            var now = data
            for (id in ids) now = now.withOffsetRemoved(id) ?: now
            commit(now)
        })
    }

    /** 刪除一筆，並提供「復原」 */
    fun deleteWithUndo(id: Long, askInst: Boolean = true) { Money.shown {
        // 連動的轉帳要和買賣一起刪：先問
        if (linkedTradeOf(id) != null || linkedDivOf(id) != null) {
            linkedDeleteAsk = id
            return
        }
        val d = data
        val t = d.txns.firstOrNull { it.id == id } ?: return
        // 分期（這組還有別期）：先問只刪這期還是整組（使用者 12/12）
        if (askInst && t.instGroup != null && t.instTotal > 1 && d.txns.count { it.instGroup == t.instGroup } > 1) {
            instDeleteAsk = id
            return
        }
        // 退這筆的退款：刪掉時連結會拿掉，復原時接回去
        val refunds = d.txns.filter { it.refundOf == id }.map { it.id }.toSet()
        var nd = d.copy(txns = d.txns.filter { it.id != id })
        // 分期的某一期：記到最近分期紀錄（按「復原」就拿掉那筆紀錄）
        val logId = nd.nextId
        val g = t.instGroup
        if (g != null) nd = nd.withInstLog(
            InstLog(0L, g, 0L, INST_DEL_ONE, d.instName(t), "只刪${t.instPeriod()}", listOf("刪掉的：${t.instBrief()}"), txnId = t.id, before = listOf(t)),
            System.currentTimeMillis(),
        )
        commit(nd)
        _messages.tryEmit(UiMsg("已刪除「${if (t.adjust) "餘額調整" else t.categoryId?.let { d.catMap[it]?.name } ?: "轉帳"}」", "復原") {
            val now = data
            if (now.txns.none { it.id == t.id }) commit(now.copy(txns = sortTxns(now.txns.map { r ->
                if (r.id in refunds && r.refundOf == 0L && r.noIncome) r.copy(refundOf = t.id) else r
            } + t), instLogs = if (g != null) now.instLogs.filter { it.id != logId } else now.instLogs))
        })
    } }

    /** 更新餘額：把帳戶餘額改成實際的數字，差額記成一筆不算收支的「餘額調整」（漏記帳時補平用） */
    /** 更新餘額：target 是那個時間點（day、time）帳戶實際的餘額，和記錄的差額記成一筆「餘額調整」放在那個時間 */
    fun adjustBalance(accountId: Long, target: Long, day: Long = LocalDate.now().toEpochDay(), time: Int = -1) {
        val d = data
        val acc = d.accMap[accountId] ?: return
        val diff = target - (if (time >= 0) d.balanceAt(accountId, day, time) else d.balances()[accountId] ?: 0L)
        if (diff == 0L) {
            toast("餘額一樣，不用調整")
            return
        }
        val t = Txn(
            id = d.nextId, bookId = d.currentBook.id,
            type = if (diff > 0) TxType.INCOME else TxType.EXPENSE,
            // 外幣帳戶：fxAmount 是外幣差額，amount 放約當台幣（沒有匯率就是 0，餘額調整不算收支）
            amount = if (acc.isForeign) d.twdValue(acc, kotlin.math.abs(diff)) ?: 0L else if (diff > 0) diff else -diff,
            categoryId = null, accountId = accountId, toAccountId = null,
            day = day, note = "", tags = emptyList(), adjust = true, time = time,
            fxAmount = if (acc.isForeign) kotlin.math.abs(diff) else 0L,
        )
        commit(d.copy(txns = sortTxns(d.txns + t), nextId = d.nextId + 1))
        savedTxnId = t.id
        _messages.tryEmit(UiMsg("已更新餘額，${if (diff > 0) "增加" else "減少"} ${acc.fmt(kotlin.math.abs(diff))}", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.filter { it.id != t.id }))
        })
    }

    // ───────── 投資 ─────────

    /**
     * 記一筆買賣。cashAccountId 不是 null 時，同時記一筆銀行 ⇄ 投資帳戶的轉帳：
     * 買進＝銀行轉到投資帳戶（手續費算在轉帳上，會算進支出）；賣出＝投資帳戶轉回銀行（收入扣掉手續費）。
     * cashAccountId 是投資帳戶自己＝用帳戶裡的現金。
     */
    fun saveTrade(
        accountId: Long, symbol: String, name: String, day: Long,
        buy: Boolean, qty: Double, price: Double, fee: Long, cashAccountId: Long?, market: String = "",
        /** 單價的幣別（空白＝台幣）與匯率（1 單位外幣 = 幾元台幣）；用外幣記時成本與損益用這個匯率換成台幣 */
        currency: String = "", rate: Double = 0.0,
        /** 用「同幣別的外幣帳戶」付款／收款時，手續費用外幣記（fee 不用填）；其他情況手續費是台幣 fee */
        feeNative: Double = 0.0,
    ) {
        val d = data
        val sym = symbol.trim().uppercase()
        if (d.accMap[accountId] == null || sym.isEmpty() || qty <= 0.0 || price <= 0.0) return
        val fxTrade = currency.isNotEmpty() && rate > 0.0
        var next = d.nextId
        val (linked, feeTwd) = d.buildTradeLink(next, accountId, sym, day, buy, qty, price, fee, cashAccountId, currency, rate, feeNative)
        if (linked != null) next++
        val trade = Trade(next++, accountId, sym, name.trim(), day, buy, qty, price, feeTwd, linked?.id, market, if (fxTrade) currency else "", if (fxTrade) rate else 0.0)
        commit(
            d.copy(
                txns = if (linked != null) sortTxns(d.txns + linked) else d.txns,
                trades = d.trades + trade,
                nextId = next,
            )
        )
        toast("已記錄${if (buy) "買進" else "賣出"} $sym")
    }

    /** 快速加入庫存（見 withQuickHoldings），可以復原；有開上網抓價就順便抓一次現價，沒有的話現價先用成本價 */
    fun addQuickHoldings(accountId: Long, day: Long, items: List<QuickHolding>, rates: Map<String, Double>): Boolean {
        val d = data
        val after = d.withQuickHoldings(accountId, day, items, rates) ?: return false
        val ids = after.trades.map { it.id }.toSet() - d.trades.map { it.id }.toSet()
        commit(after)
        _messages.tryEmit(UiMsg("已加入 ${items.size} 檔持股", "復原") {
            val now = data
            commit(now.copy(trades = now.trades.filter { it.id !in ids }))
        })
        if (data.prefs.priceFetch) refreshPrices(silent = true, accountId = accountId)
        return true
    }

    /** 還欠款，一次可以還好幾種幣別（見 withDebtsRepaid），一起復原；成功回傳 true */
    fun repayDebts(
        who: String, parts: List<DebtRepayPart>, day: Long, time: Int,
        claimKeys: Set<Pair<Long, Int>> = emptySet(), debtKeys: Set<Pair<Long, Int>> = emptySet(),
    ): Boolean {
        val d = data
        // 勾了他欠我的：先互相抵銷再還（見 withRepayAndOffset）
        val after = d.withRepayAndOffset(who, parts, day, time, claimKeys, debtKeys) ?: run {
            toast("還款的金額或帳戶不對")
            return false
        }
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        val off = offsetTotal(d, after)
        val text = when {
            parts.isEmpty() -> "已和 $who 互相抵銷 ${formatMoney(off)}"
            off > 0L -> "已還款給 $who，互相抵銷 ${formatMoney(off)}"
            else -> "已還款給 $who"
        }
        _messages.tryEmit(UiMsg(text, "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
        })
        return true
    }

    /** 刪掉某一項欠款的某一筆還款，那一項重新變成還欠著（見 withDebtPayRemoved），可以復原 */
    fun deleteDebtPay(txnId: Long, itemIndex: Int, payIndex: Int) {
        val d = data
        val old = d.txns.firstOrNull { it.id == txnId } ?: return
        val after = d.withDebtPayRemoved(txnId, itemIndex, payIndex) ?: return
        commit(after)
        _messages.tryEmit(UiMsg("已刪除這筆還款", "復原") {
            val now = data
            if (now.txns.any { it.id == txnId }) commit(now.copy(txns = now.txns.map { if (it.id == txnId) old else it }))
        })
    }

    /** 互相抵銷（見 withOffset），可以復原；成功回傳 true */
    fun offsetDebts(who: String, reimbKeys: Set<Pair<Long, Int>>, debtKeys: Set<Pair<Long, Int>>, day: Long, time: Int, fxUnits: Map<String, Long> = emptyMap()): Boolean {
        val d = data
        val after = d.withOffset(who, reimbKeys, debtKeys, day, time, fxUnits) ?: run {
            toast("兩邊都要勾選還沒結清的帳才能抵銷，外幣不能抵得比還欠的多")
            return false
        }
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已和 $who 互相抵銷", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
        })
        return true
    }

    /** 刪掉一次互相抵銷（兩邊一起），可以復原 */
    /** 信用卡多選：一次改好幾筆的入帳月份（target null＝依消費日期自動），可以復原；不會跳到那一期 */
    fun setBillMonths(accountId: Long, ids: Set<Long>, target: YearMonth?) {
        val d = data
        val a = d.accMap[accountId] ?: return
        val before = d.txns.filter { it.id in ids }.associateBy { it.id }
        commit(d.withBillMonths(a, ids, target))
        _messages.tryEmit(UiMsg(if (target == null) "${ids.size} 筆改回依消費日期" else "${ids.size} 筆改到 ${target.monthValue} 月帳單", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
        })
    }

    /** 依分帳結論結清（見 withSettle）；成功回傳 true，跳提示可以復原 */
    fun settleUp(
        reimbKeys: List<ItemKey>, debtKeys: List<ItemKey>, moves: List<SettleMove>, day: Long, time: Int,
        mode: SettleDiff, keep: Map<ItemKey, Long>,
    ): Boolean {
        val after = data.withSettle(reimbKeys, debtKeys, moves, day, time, mode, keep) ?: return false
        commit(after)
        val id = after.settles.last().id
        _messages.tryEmit(UiMsg("已結清 ${reimbKeys.size + debtKeys.size} 筆", "復原") {
            data.withSettleRemoved(id)?.let { commit(it) }
        })
        return true
    }

    /** 修改一次分帳結清（見 withSettleReplaced），可以復原；成功回傳 true */
    fun replaceSettle(
        oldId: Long, reimbKeys: List<ItemKey>, debtKeys: List<ItemKey>, moves: List<SettleMove>, day: Long, time: Int,
        mode: SettleDiff, keep: Map<ItemKey, Long>,
    ): Boolean {
        val d = data
        val old = d.settles.firstOrNull { it.id == oldId } ?: return false
        val after = d.withSettleReplaced(oldId, reimbKeys, debtKeys, moves, day, time, mode, keep) ?: run {
            toast("存不了：請確認錢進出的帳戶還在、勾的帳都還沒結清")
            return false
        }
        val newId = after.settles.last().id
        val am = after.txns.associateBy { it.id }
        val before = d.txns.filter { t -> am[t.id].let { a -> a != null && a != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已修改分帳結清", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }, settles = now.settles.filter { it.id != newId } + old))
        })
        return true
    }

    /** 刪掉一次分帳結清：那幾筆恢復成沒結清，帳戶跟著回去；可以復原 */
    fun deleteSettle(id: Long) {
        val d = data
        val s = d.settles.firstOrNull { it.id == id } ?: return
        val after = d.withSettleRemoved(id) ?: return
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已刪除這次分帳結清", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }, settles = now.settles + s))
        })
    }

    /**
     * 免除：owedToMe＝true 是別人不用還我（那幾項報銷不追了，算自己的支出），false 是我不用還別人（那幾項欠款算還清，從支出扣掉）。
     * 不動帳戶；可以復原。成功回傳 true。
     */
    fun waive(who: String, owedToMe: Boolean, keys: List<String>, note: String): Boolean {
        val d = data
        val now = java.time.LocalDateTime.now()
        val after = d.withWaive(who, owedToMe, keys, now.toLocalDate().toEpochDay(), now.hour * 60 + now.minute, note) ?: run {
            toast("免除不了：勾的帳可能已經結清了")
            return false
        }
        val w = after.waives.last()
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        val name = if (who.isBlank()) "沒填對象" else who
        _messages.tryEmit(UiMsg((if (owedToMe) "已免除：$name 不用還 " else "已免除：不用還$name ") + formatMoney(after.waiveTwd(w)), "復原") {
            val n = data
            commit(n.copy(txns = n.txns.map { before[it.id] ?: it }, waives = n.waives.filter { it.id != w.id }))
        })
        return true
    }

    /** 刪掉一次免除：那幾項恢復成沒結清；可以復原 */
    // ───────── 預購清單（見 Preorder.kt）─────────

    /** 預購清單只看哪個月（首頁預算「其中預留給預購」點進來的）；null＝全部 */
    var preorderMonth by mutableStateOf<java.time.YearMonth?>(null)

    /** 通知按「延後」打開 App：預購清單那頁要先問延後到哪一天的那一筆 */
    var preorderLater by mutableStateOf<Long?>(null)

    private fun md(day: Long) = java.time.LocalDate.ofEpochDay(day).let { "${it.monthValue}/${it.dayOfMonth}" }

    /** 新增或修改預購；新增的可以復原 */
    fun savePreorder(id: Long?, p: Preorder) {
        val (after, pid) = data.withPreorder(id, p)
        commit(after)
        if (id != null) {
            toast("預購已儲存")
            return
        }
        val name = after.preorderName(after.preorders.first { it.id == pid })
        _messages.tryEmit(UiMsg("已加入預購清單：$name ${formatMoney(p.amount)}（${md(p.day)}）", "復原") { commit(data.withPreorderRemoved(pid)) })
    }

    private fun restorePreorder(before: Preorder) {
        val n = data
        commit(n.copy(preorders = if (n.preorders.any { it.id == before.id }) n.preorders.map { if (it.id == before.id) before else it } else n.preorders + before))
    }

    /** 買了：記成的那一筆是 txnId（記一筆存好後呼叫） */
    fun preorderBought(id: Long, txnId: Long) {
        val before = data.preorders.firstOrNull { it.id == id } ?: return
        update { it.withPreorderBought(id, txnId, todayEpoch()) }
        toast("${data.preorderName(before)} 買好了，預留的拿掉、照實際的算")
    }

    /** 沒買：預留的錢放回預算（可以復原） */
    fun skipPreorder(id: Long) {
        val before = data.preorders.firstOrNull { it.id == id } ?: return
        update { it.withPreorderSkipped(id, todayEpoch()) }
        _messages.tryEmit(UiMsg("沒買：${data.preorderName(before)} 預留的 ${formatMoney(before.amount)} 放回預算了", "復原") { restorePreorder(before) })
    }

    /** 延後到 day（可以復原） */
    fun postponePreorder(id: Long, day: Long) {
        val before = data.preorders.firstOrNull { it.id == id } ?: return
        update { it.withPreorderDay(id, day) }
        _messages.tryEmit(UiMsg("${data.preorderName(before)} 延後到 ${md(day)}", "復原") { restorePreorder(before) })
    }

    /** 沒買的放回等著買 */
    fun unskipPreorder(id: Long) {
        update { it.withPreorderWaiting(id) }
        toast("放回等著買了")
    }

    /** 刪掉一筆預購（可以復原） */
    fun deletePreorder(id: Long) {
        val before = data.preorders.firstOrNull { it.id == id } ?: return
        update { it.withPreorderRemoved(id) }
        _messages.tryEmit(UiMsg("已刪除預購：${data.preorderName(before)}", "復原") { restorePreorder(before) })
    }

    fun setPreorderNotify(on: Boolean) {
        update { it.copy(prefs = it.prefs.copy(preorderNotify = on)) }
        try {
            tw.moneybook.app.notify.SubNotifier.schedule(appContext, data.prefs)
        } catch (_: Exception) {
        }
    }

    fun deleteWaive(id: Long) {
        val d = data
        val w = d.waives.firstOrNull { it.id == id } ?: return
        val after = d.withWaiveRemoved(id) ?: return
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已刪除這次免除", "復原") {
            val n = data
            commit(n.copy(txns = n.txns.map { before[it.id] ?: it }, waives = n.waives + w))
        })
    }

    fun deleteOffset(offsetId: Long) {
        val d = data
        val after = d.withOffsetRemoved(offsetId) ?: return
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已刪除這次抵銷", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
        })
    }

    /** 修改一筆買賣（見 withTradeUpdated）；成功回傳 true */
    fun updateTrade(id: Long, day: Long, qty: Double, price: Double, fee: Long, cashAccountId: Long?, rate: Double = 0.0, feeNative: Double = 0.0): Boolean {
        val old = data.trades.firstOrNull { it.id == id } ?: return false
        val after = data.withTradeUpdated(id, day, qty, price, fee, cashAccountId, rate, feeNative)
        if (after == null) {
            toast("改完持股會變成負的，或數值不對")
            return false
        }
        commit(after)
        toast("已修改這筆${if (old.buy) "買進" else "賣出"}")
        return true
    }

    /** 外幣消費請款：填銀行實際請款的台幣金額（見 withFxSettled），可以復原 */
    fun settleFx(id: Long, actualTwd: Long): Boolean {
        val old = data.txns.firstOrNull { it.id == id } ?: return false
        val after = data.withFxSettled(id, actualTwd) ?: return false
        commit(after)
        val rate = after.txns.first { it.id == id }.fxSpendRate()
        _messages.tryEmit(UiMsg("已請款${rate?.let { "，實際匯率 ${rateText(it)}" } ?: ""}", "復原") {
            val now = data
            if (now.txns.any { it.id == id }) commit(now.copy(txns = now.txns.map { if (it.id == id) old else it }))
        })
        return true
    }

    /** 上網抓一個幣別的目前匯率（要先同意上網）；抓到就存起來並回傳，抓不到回傳 null */
    fun fetchRateOf(code: String, onDone: (Double?) -> Unit = {}) {
        if (!data.prefs.priceFetch) return onDone(null)
        viewModelScope.launch {
            val r = try { PriceFetcher.fetchRate(code) } catch (_: Exception) { null }
            if (r != null) update { d -> d.copy(rates = d.rates.filter { it.code != code.uppercase() } + FxRate(code.uppercase(), r, LocalDate.now().toEpochDay())) }
            else toast("抓不到 $code 的匯率，請手動輸入")
            onDone(r)
        }
    }

    /** 修改一檔持股的代號、名稱、市場（見 renameHolding）；改錯了再改回來就好 */
    fun editHolding(accountId: Long, symbol: String, newSymbol: String, newName: String, newMarket: String, newRate: Double = 0.0) {
        val after = data.renameHolding(accountId, symbol, newSymbol, newName, newMarket, newRate)
        if (after == data) return
        commit(after)
        toast("已修改持股")
    }

    /** 刪除一筆買賣（連動的轉帳一起刪），可以復原 */
    fun deleteTrade(id: Long) {
        val d = data
        val t = d.trades.firstOrNull { it.id == id } ?: return
        val linked = t.txnId?.let { tid -> d.txns.firstOrNull { it.id == tid } }
        commit(d.copy(trades = d.trades.filter { it.id != id }, txns = if (linked != null) d.txns.filter { it.id != linked.id } else d.txns))
        _messages.tryEmit(UiMsg("已刪除這筆${if (t.buy) "買進" else "賣出"}", "復原") {
            val now = data
            if (now.trades.none { it.id == t.id }) {
                commit(
                    now.copy(
                        trades = now.trades + t,
                        txns = if (linked != null && now.txns.none { it.id == linked.id }) sortTxns(now.txns + linked) else now.txns,
                    )
                )
            }
        })
    }

    /** 記一筆股利，或修改（v.id 不是 0）；cashId 是現金股利存進的帳戶（見 withDividendSaved）。成功回傳 true */
    fun saveDividend(v: Dividend, cashId: Long?): Boolean {
        val after = data.withDividendSaved(v, cashId)
        if (after == null) {
            toast("改完持股會變成負的，或數值不對")
            return false
        }
        commit(after)
        toast(
            if (v.id != 0L) "已修改這筆股利"
            else if (v.stock) "已記錄 ${v.symbol} 股票股利 +${qtyText(v.qty)} 股"
            else "已記錄 ${v.symbol} 股利 ${formatMoney(v.netTwd)}"
        )
        return true
    }

    /** 刪除一筆股利（一起記的收入也刪），可以復原 */
    fun deleteDividend(id: Long) {
        val d = data
        val v = d.dividends.firstOrNull { it.id == id } ?: return
        val linked = v.txnId?.let { d.txnMap[it] }
        commit(d.withDividendRemoved(id) ?: return)
        _messages.tryEmit(UiMsg("已刪除這筆股利", "復原") {
            val now = data
            if (now.dividends.none { it.id == v.id }) commit(now.copy(
                dividends = now.dividends + v,
                txns = if (linked != null && now.txns.none { it.id == linked.id }) sortTxns(now.txns + linked) else now.txns,
            ))
        })
    }

    /** 手動輸入某個代號今天的價格（同一天同代號只留最後一筆） */
    fun setPrice(symbol: String, price: Double, day: Long = LocalDate.now().toEpochDay(), currency: String = "") {
        if (price <= 0.0) return
        update { d -> d.copy(prices = d.prices.filterNot { it.symbol == symbol && it.day == day } + PriceSnap(symbol, day, price, currency)) }
    }

    var fetching by mutableStateOf(false)
        private set

    /** 最近一次抓價的結果；不是 null 就由畫面顯示「抓價結果」，使用者關閉後清掉 */
    var fetchReport by mutableStateOf<List<FetchResult>?>(null)

    /** 最近一次抓價沒抓到的代號（持股那一列會標示） */
    var priceFailed by mutableStateOf(setOf<String>())
        private set

    fun setPriceFetch(on: Boolean) {
        update { d -> d.copy(prefs = d.prefs.copy(priceFetch = on)) }
    }

    /** 正在上網更新匯率 */
    var ratesFetching by mutableStateOf(false)
        private set

    /** 上網更新所有外幣帳戶用到的幣別匯率（按了才連網；結果用提示說明，抓不到的幣別保留原本的匯率） */
    fun refreshRates() {
        if (ratesFetching) return
        val codes = data.accounts.filter { it.isForeign }.map { it.currency }.distinct()
        if (codes.isEmpty()) return
        ratesFetching = true
        viewModelScope.launch {
            val today = LocalDate.now().toEpochDay()
            val got = ArrayList<FxRate>()
            val failed = ArrayList<String>()
            for (c in codes) {
                val r = try { PriceFetcher.fetchRate(c) } catch (_: Exception) { null }
                if (r != null) got.add(FxRate(c, r, today)) else failed.add(c)
            }
            ratesFetching = false
            if (got.isNotEmpty()) update { d -> d.copy(rates = d.rates.filter { r -> got.none { it.code == r.code } } + got) }
            toast(
                when {
                    failed.isEmpty() -> "已更新匯率：" + got.joinToString("、") { "${it.code} ${rateText(it.rate)}" }
                    got.isEmpty() -> "抓不到匯率（${failed.joinToString("、")}），請稍後再試，或手動輸入"
                    else -> "已更新 ${got.joinToString("、") { it.code }}；${failed.joinToString("、")} 抓不到，沿用原本的匯率"
                }
            )
        }
    }

    /** 投資成效卡片選的範圍、是不是看報酬率（key 是卡片，到關掉 App 為止） */
    val investRanges = HashMap<String, Int>()
    val investPct = HashMap<String, Boolean>()

    /** 這次開 App 已經自動抓過價的投資帳戶（不用每次進去都抓） */
    val autoFetched = HashSet<Long>()

    /**
     * 上網抓持股的最新價格，順便補抓歷史收盤價與歷史匯率（投資成效的折線用）；accountId 有填就只抓那個投資帳戶的，
     * 空白是所有投資帳戶一起抓；silent 時全部成功就不顯示提示。
     * 歷史只補還沒有的那一段（見 histFrom）：隔幾天沒開 App，一次就把中間每天的收盤價補齊；已經賣光、也補齊的代號不再連網。
     */
    fun refreshPrices(silent: Boolean = false, accountId: Long? = null) {
        if (fetching) return
        val all = data.portfolio(accountId).positions
        val positions = all.distinctBy { it.symbol }
        // 價格的日期記「抓取當天」，不是市場的交易日：休市（例如週末）時抓到的是上一個交易日的最後成交價，
        // 如果記成交易日，會比使用者今天記的持股還舊而被當成舊價格丟掉，看起來像沒更新
        val fetchDay = LocalDate.now().toEpochDay()
        val targets = data.priceTargets(fetchDay, accountId)
        if (targets.isEmpty()) return
        // 抓之前最近一次記下的價格（比較變動大不大）、每一檔用新價格算的市值合計（結果只列市值最大的幾檔）
        val before = data.prices
        fun prevOf(p: tw.moneybook.app.Position) = before.filter { it.symbol == p.symbol && it.currency == p.currency }.maxByOrNull { it.day }
        fun valueOf(p: tw.moneybook.app.Position, price: Double?) = all.filter { it.symbol == p.symbol }.sumOf { kotlin.math.round(it.qty * (price ?: it.price) * it.rate).toLong() }
        // 已經補到的收盤價、歷史匯率日期
        val closeDays = before.filter { it.close }.groupBy { it.symbol to it.currency }.mapValues { (_, v) -> v.map { it.day } }
        val rateDays = data.rateHist.groupBy { it.code }.mapValues { (_, v) -> v.map { it.day } }
        fetching = true
        viewModelScope.launch {
            val got = ArrayList<PriceSnap>()
            val results = ArrayList<FetchResult>()
            for (t in targets) {
                // 持有中的才要最新價格與抓價結果；賣光的只補歷史
                val p = positions.firstOrNull { it.symbol == t.symbol }
                val from = histFrom(closeDays[t.symbol to t.currency].orEmpty(), t.start, t.end, fetchDay)
                if (p == null && from == null) continue
                // 一檔一檔抓，中間稍微停一下，免得一次太多被 Yahoo 擋
                if (t !== targets.first()) kotlinx.coroutines.delay(150L)
                PriceFetcher.lastError = null
                val h = try { PriceFetcher.history(t.symbol, t.market, from ?: (fetchDay - 7)) } catch (_: Exception) { null }
                // 幣別要對得上（台股是 TWD；美股是 USD），舊的台幣價格不能當美金用
                val match = h != null && (if (t.currency.isEmpty()) h.currency == "TWD" || h.currency.isEmpty() else h.currency.equals(t.currency, ignoreCase = true))
                var latest: Double? = null
                if (match) {
                    // 今天的收盤還沒定：今天用最新價格，收盤價只收到昨天
                    h!!.closes.filter { it.first < fetchDay }.forEach { (day, c) -> got.add(PriceSnap(t.symbol, day, c, t.currency, close = true)) }
                    latest = h.price
                } else if (h != null && t.currency.isNotEmpty()) {
                    PriceFetcher.lastError = "幣別對不上（Yahoo 是 ${h.currency.ifEmpty { "未知" }}，持股是 ${t.currency}），請確認市場"
                }
                if (latest == null && p != null && (h == null || t.currency.isEmpty())) {
                    // 歷史抓不到（或舊資料：沒選市場、Yahoo 用外幣報價的）：照以前的方式只抓最新價格
                    latest = try {
                        if (t.currency.isEmpty()) PriceFetcher.fetch(t.symbol, t.market)?.price
                        else PriceFetcher.fetchNative(t.symbol, t.market)?.takeIf { it.currency.equals(t.currency, ignoreCase = true) }?.price
                    } catch (_: Exception) { null }
                }
                if (p != null) {
                    if (latest != null) got.add(PriceSnap(t.symbol, fetchDay, latest, t.currency))
                    results.add(
                        FetchResult(
                            p.symbol, p.name, p.market, latest, p.currency, prevOf(p)?.price, prevOf(p)?.day ?: 0L, valueOf(p, latest),
                            reason = if (latest == null) PriceFetcher.lastError.orEmpty() else "",
                        )
                    )
                }
            }
            // 外幣：持有中的順便更新目前匯率（市值才跟得上），也補歷史匯率
            val newRates = ArrayList<FxRate>()
            val hist = ArrayList<FxRate>()
            val heldCur = positions.map { it.currency }.filter { it.isNotEmpty() }.toSet()
            for ((c, ts) in targets.filter { it.currency.isNotEmpty() }.groupBy { it.currency }) {
                val from = histFrom(rateDays[c].orEmpty(), ts.minOf { it.start }, ts.maxOf { it.end }, fetchDay)
                if (from == null && c !in heldCur) continue
                val h = try { PriceFetcher.rateHistory(c, from ?: (fetchDay - 7)) } catch (_: Exception) { null } ?: continue
                h.closes.filter { it.first < fetchDay }.forEach { (day, r) -> hist.add(FxRate(c, r, day)) }
                if (c in heldCur && h.price != null) newRates.add(FxRate(c, h.price, fetchDay))
            }
            val fail = results.count { !it.ok }
            // 只抓某個帳戶時，其他帳戶上次沒抓到的標示保留
            priceFailed = (if (accountId == null) emptySet() else priceFailed - positions.map { it.symbol }.toSet()) + results.filter { !it.ok }.map { it.symbol }.toSet()
            fetching = false
            if (got.isNotEmpty() || newRates.isNotEmpty() || hist.isNotEmpty()) {
                update { d ->
                    d.copy(
                        prices = mergePrices(d.prices, got),
                        rates = d.rates.filter { r -> newRates.none { it.code == r.code } } + newRates,
                        rateHist = mergeRates(d.rateHist, hist),
                        prefs = d.prefs.copy(priceFetchDay = fetchDay),
                    )
                }
            }
            // 有沒抓到、或價格變動很大的一定要列出是哪幾檔；全部正常時，自動抓價就不打擾
            if (results.isNotEmpty() && (fail > 0 || results.any { it.bigMove } || !silent)) fetchReport = results
        }
    }

    /** 打開 App 時：已同意上網抓價、而且今天還沒抓過，就抓一次全部持股（順便補齊沒開 App 那幾天的收盤價） */
    fun autoFetchOnOpen() {
        val d = data
        if (d.prefs.priceFetch && d.prefs.priceFetchDay < LocalDate.now().toEpochDay() && d.trades.isNotEmpty()) refreshPrices(silent = true)
    }

    /**
     * 多筆一起改（使用者 12/25）：ids 每一筆照 f 改（回傳一樣的或 null 就不改），連動的買賣日期跟著移。
     * 存好提示 msg(改了幾筆)，按「復原」改回原本的樣子（之後又被改過的那幾筆不動）。回傳改了幾筆；一筆都沒改提示 none
     */
    fun editMany(ids: Set<Long>, none: String, msg: (Int) -> String, f: (Txn) -> Txn?): Int {
        val d = data
        val olds = d.txns.filter { it.id in ids }
        val news = olds.mapNotNull { o -> f(o)?.takeIf { it != o } }
        if (news.isEmpty()) {
            toast(none)
            return 0
        }
        val map = news.associateBy { it.id }
        val oldMap = olds.associateBy { it.id }
        commit(d.copy(
            txns = sortTxns(d.txns.map { map[it.id] ?: it }),
            trades = d.trades.map { tr -> tr.txnId?.let { map[it] }?.let { n -> if (n.day != tr.day) tr.copy(day = n.day) else tr } ?: tr },
            dividends = d.dividends.map { v -> v.txnId?.let { map[it] }?.let { n -> if (n.day != v.day) v.copy(day = n.day) else v } ?: v },
        ))
        _messages.tryEmit(UiMsg(msg(news.size), "復原") {
            val now = data
            val back = news.filter { n -> now.txnMap[n.id] == n }.associate { it.id to oldMap.getValue(it.id) }
            if (back.isNotEmpty()) commit(now.copy(
                txns = sortTxns(now.txns.map { back[it.id] ?: it }),
                trades = now.trades.map { tr -> tr.txnId?.let { back[it] }?.let { o -> tr.copy(day = o.day) } ?: tr },
                dividends = now.dividends.map { v -> v.txnId?.let { back[it] }?.let { o -> v.copy(day = o.day) } ?: v },
            ))
        })
        return news.size
    }

    /** 多筆一起刪（使用者 12/25）：買賣、股利一起記的要和它們一起刪，不在這裡刪；分期只刪選到的那幾期。可以復原 */
    fun deleteMany(ids: Set<Long>): Int {
        val d = data
        val linked = (d.trades.mapNotNull { it.txnId } + d.dividends.mapNotNull { it.txnId }).toSet()
        val all = d.txns.filter { it.id in ids }
        val del = all.filter { it.id !in linked }
        val skip = skippedNote(all.size - del.size, "買賣股票、股利一起記的要一筆一筆刪")
        if (del.isEmpty()) {
            toast("選的都是買賣股票、股利一起記的，要一筆一筆刪")
            return 0
        }
        val delIds = del.map { it.id }.toSet()
        // 退這幾筆的退款：刪掉時連結會拿掉，復原時接回去
        val refunds = d.txns.filter { it.refundOf in delIds }.associate { it.id to it.refundOf }
        commit(d.copy(txns = d.txns.filter { it.id !in delIds }))
        _messages.tryEmit(UiMsg("已刪除 ${del.size} 筆$skip", "復原") {
            val now = data
            val have = now.txns.map { it.id }.toSet()
            val back = del.filter { it.id !in have }
            if (back.isNotEmpty()) commit(now.copy(txns = sortTxns(now.txns.map { r ->
                val of = refunds[r.id]
                if (of != null && r.refundOf == 0L && r.noIncome) r.copy(refundOf = of) else r
            } + back)))
        })
        return del.size
    }

    fun moveTxnDay(id: Long, day: Long) {
        val t = data.txns.firstOrNull { it.id == id } ?: return
        if (t.day == day) return
        val old = t.day
        // 連動的轉帳移到別天，買賣的日期跟著移（兩邊要一致）
        fun moveTo(to: Long) = update { d ->
            d.copy(
                txns = sortTxns(d.txns.map { if (it.id == id) it.copy(day = to) else it }),
                trades = d.trades.map { if (it.txnId == id) it.copy(day = to) else it },
                dividends = d.dividends.map { if (it.txnId == id) it.copy(day = to) else it },
            )
        }
        moveTo(day)
        val nd = LocalDate.ofEpochDay(day)
        _messages.tryEmit(UiMsg("已移到 ${nd.monthValue}/${nd.dayOfMonth}", "復原") { moveTo(old) })
    }

    fun deleteTxn(id: Long, allInstallments: Boolean) {
        update { d ->
            val t = d.txns.firstOrNull { it.id == id } ?: return@update d
            val g = t.instGroup
            val keep = if (allInstallments && g != null) d.txns.filter { it.instGroup != g } else d.txns.filter { it.id != id }
            d.copy(txns = keep)
        }
    }

    // ───────── 報銷 ─────────

    /**
     * 收到報銷款（見 withReimbReceived）；debtKeys 有勾我欠他的就先和 claimKeys 互相抵銷（見 withReceiveAndOffset）。
     * 有抵銷時可以復原。成功回傳 true
     */
    fun receiveReimb(
        list: List<ReimbReceipt>, accountId: Long?, day: Long, time: Int = -1,
        who: String = "", claimKeys: Set<Pair<Long, Int>> = emptySet(), debtKeys: Set<Pair<Long, Int>> = emptySet(),
    ): Boolean {
        val d = data
        val after = d.withReceiveAndOffset(who, list, accountId, day, time, claimKeys, debtKeys) ?: run {
            toast("收不了：勾的帳可能已經結清了")
            return false
        }
        commit(after)
        val off = offsetTotal(d, after)
        val got = list.filter { it.amount > 0L }
        val text = when {
            got.isEmpty() -> "已和 $who 互相抵銷 ${formatMoney(off)}"
            off > 0L -> "已收到 ${formatMoney(got.sumOf { it.amount })}，和 $who 互相抵銷 ${formatMoney(off)}"
            else -> "已收到 ${got.map { it.txnId to it.index }.distinct().size} 筆報銷，共 ${formatMoney(got.sumOf { it.amount })}"
        }
        if (off > 0L) {
            val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
            _messages.tryEmit(UiMsg(text, "復原") {
                val now = data
                commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
            })
        } else toast(text)
        return true
    }

    /** 這次新增的互相抵銷抵了多少台幣（報銷那邊；編號從 before 的 nextId 起） */
    private fun offsetTotal(before: AppData, after: AppData): Long =
        if (after.nextId == before.nextId) 0L
        else after.txns.sumOf { t -> t.items.sumOf { i -> i.pays.filter { it.offsetId >= before.nextId }.sumOf { it.amount } } }

    /** 修改一筆收款（金額、帳戶、日期） */
    fun editReimbPay(txnId: Long, itemIndex: Int, payIndex: Int, pay: ReimbPay) {
        update { it.withReimbPays(txnId, itemIndex, deleting = false) { list -> list.toMutableList().also { l -> if (payIndex in l.indices) l[payIndex] = pay } } }
        toast("已修改這筆收款")
    }

    /** 刪除一筆收款，並提供「復原」 */
    fun deleteReimbPay(txnId: Long, itemIndex: Int, payIndex: Int) {
        val old = data.txns.firstOrNull { it.id == txnId } ?: return
        update { it.withReimbPays(txnId, itemIndex, deleting = true) { list -> list.filterIndexed { i, _ -> i != payIndex } } }
        _messages.tryEmit(UiMsg("已刪除這筆收款", "復原") {
            val now = data
            if (now.txns.any { it.id == txnId }) commit(now.copy(txns = now.txns.map { if (it.id == txnId) old else it }))
        })
    }

    /** 刪掉同一次的好幾筆收款／還款（見 withPaysRemoved），可以復原；what 是「收款」或「還款」 */
    fun deletePays(refs: List<PayRef>, what: String) {
        val d = data
        val after = d.withPaysRemoved(refs) ?: return
        val before = d.txns.filter { t -> after.txns.any { it.id == t.id && it != t } }.associateBy { it.id }
        commit(after)
        _messages.tryEmit(UiMsg("已刪除這次$what", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { before[it.id] ?: it }))
        })
    }

    /** 清掉這筆的收款紀錄，全部改回待報銷 */
    fun resetReimb(id: Long) {
        update { d ->
            d.copy(txns = d.txns.map {
                if (it.id == id && it.reimb != 0) it.withItems(it.items.map { i -> i.copy(pays = emptyList(), closed = false) }) else it
            })
        }
    }

    // ───────── 帳本 ─────────

    fun switchBook(id: Long) = update { it.copy(prefs = it.prefs.copy(bookId = id)) }

    fun saveBook(id: Long?, name: String, emoji: String, budget: Long) {
        update { d ->
            if (id == null) {
                val b = Book(d.nextId, name, emoji, budget)
                d.copy(books = d.books + b, nextId = d.nextId + 1, prefs = d.prefs.copy(bookId = b.id))
            } else {
                d.copy(books = d.books.map { if (it.id == id) it.copy(name = name, emoji = emoji, budget = budget) else it })
            }
        }
    }

    fun deleteBook(id: Long) {
        if (data.books.size <= 1) {
            toast("至少要保留一本帳本")
            return
        }
        update { d ->
            val books = d.books.filter { it.id != id }
            d.copy(
                books = books,
                txns = d.txns.filter { it.bookId != id },
                subs = d.subs.filter { it.bookId != id },
                waives = d.waives.filter { it.bookId != id },
                preorders = d.preorders.filter { it.bookId != id },
                prefs = if (d.prefs.bookId == id) d.prefs.copy(bookId = books.first().id) else d.prefs,
            )
        }
    }

    /** month = null 代表設定每個月的預設預算；v < 0 代表清除該月份的個別設定 */
    /** 預算沒花完的留到下個月（見 BudgetRoll.kt）：打開時從這個月開始算（關掉再打開也重新開始） */
    fun setBudgetRoll(on: Boolean, neg: Boolean) {
        val bid = data.currentBook.id
        val now = YearMonth.now().toString()
        update { d ->
            d.copy(books = d.books.map { b ->
                if (b.id != bid) b
                else b.copy(rollover = on, rolloverNeg = neg, rolloverFrom = if (on && (!b.rollover || b.rolloverFrom.isEmpty())) now else if (on) b.rolloverFrom else "")
            })
        }
    }

    fun setBudget(v: Long, month: YearMonth?) {
        val bid = data.currentBook.id
        update { d ->
            d.copy(books = d.books.map { b ->
                if (b.id != bid) b
                else if (month == null) b.copy(budget = v.coerceAtLeast(0L))
                else if (v < 0) b.copy(monthBudgets = b.monthBudgets - month.toString())
                else b.copy(monthBudgets = b.monthBudgets + (month.toString() to v))
            })
        }
    }

    // ───────── 帳戶 ─────────

    /**
     * a 的 id 與 order 會被忽略（新增時自動產生）。
     * 卡號末四碼同一組只能在一張卡：這張卡有的，從別張卡拿掉（編輯頁已經問過「要不要移過來」）。
     */
    fun saveAccount(id: Long?, a: Account) {
        update { d -> saveAccountTo(d, id, a) }
    }

    /** 設定某個外幣的目前匯率（1 單位外幣換多少台幣）；rate 是 null 或 0 代表清掉手動匯率，改用最近一次買賣的匯率 */
    fun setRate(code: String, rate: Double?) {
        val c = code.trim().uppercase()
        update { d ->
            val rest = d.rates.filter { it.code != c }
            d.copy(rates = if (rate != null && rate > 0.0) rest + FxRate(c, rate, LocalDate.now().toEpochDay()) else rest)
        }
        toast(if (rate != null && rate > 0.0) "已設定 $c 匯率 ${rateText(rate)}" else "已清除 $c 的手動匯率")
    }

    /** 標星號／取消星號（常用帳戶） */
    fun setFavorite(id: Long, on: Boolean) {
        update { d -> d.copy(accounts = d.accounts.map { if (it.id == id) it.copy(favorite = on) else it }) }
    }

    /** 一次改多張信用卡的共用額度主卡：帳戶 id → 主卡 id（0 = 不共用） */
    fun setSharedLimits(updates: Map<Long, Long>) {
        if (updates.isEmpty()) return
        update { d -> d.copy(accounts = d.accounts.map { a -> updates[a.id]?.let { a.copy(sharedLimitOf = it) } ?: a }) }
    }

    /** 有記錄在用的帳戶不能刪，改成隱藏 */
    fun deleteAccount(id: Long) {
        val used = data.txns.any { it.accountId == id || it.toAccountId == id } || data.trades.any { it.accountId == id } || data.dividends.any { it.accountId == id } || data.subs.any { it.accountId == id }
        if (used) {
            update { d -> d.copy(accounts = d.accounts.map { if (it.id == id) it.copy(hidden = true) else it }) }
            toast("這個帳戶還有記錄，已改為隱藏")
            return
        }
        if (data.accounts.size <= 1) {
            toast("至少要保留一個帳戶")
            return
        }
        update { d -> d.copy(accounts = d.accounts.filter { it.id != id }).withGoalAccountGone(id) }
    }

    // ───── 存錢目標（見 Goal.kt） ─────

    /** 新增或修改目標（id 是 null＝新增）；回傳目標的 id */
    fun saveGoal(id: Long?, name: String, emoji: String, color: Int, target: Long, deadline: Long?): Long {
        val nid = id ?: data.nextId
        update { d ->
            if (id == null) d.copy(
                goals = d.goals + Goal(nid, name.trim(), emoji, color, target, deadline, createdDay = todayEpoch()),
                nextId = d.nextId + 1,
            ) else d.copy(goals = d.goals.map { if (it.id == id) it.copy(name = name.trim(), emoji = emoji, color = color, target = target, deadline = deadline) else it })
        }
        toast(if (id == null) "已新增存錢目標：${name.trim()}" else "已儲存")
        return nid
    }

    /** 存進去：錢留在帳戶裡、標記給目標；剛好達成就撒花 */
    fun goalSave(goalId: Long, accountId: Long, amount: Long, day: Long) {
        val before = data.goals.firstOrNull { it.id == goalId } ?: return
        val nd = data.withGoalSaved(goalId, accountId, amount, day) ?: return
        val snap = data.goals
        update { nd }
        val after = data.goals.first { it.id == goalId }
        val acc = data.accMap[accountId]?.name ?: ""
        if (!before.reached && after.reached) {
            if (data.prefs.celebrate) celebrateTick++
            _messages.tryEmit(UiMsg("「${after.name}」達成了！存了 ${formatMoney(after.saved)}", "復原") { update { it.copy(goals = snap) } })
        } else {
            _messages.tryEmit(UiMsg("已從 $acc 存進去 ${formatMoney(amount)}", "復原") { update { it.copy(goals = snap) } })
        }
    }

    /** 拿出來：取消一部分標記（帳戶的錢本來就在，不動） */
    fun goalTake(goalId: Long, accountId: Long, amount: Long, day: Long) {
        val nd = data.withGoalTaken(goalId, accountId, amount, day) ?: return
        val snap = data.goals
        update { nd }
        val acc = data.accMap[accountId]?.name ?: ""
        _messages.tryEmit(UiMsg("已從目標拿出 ${formatMoney(amount)}（$acc）", "復原") { update { it.copy(goals = snap) } })
    }

    fun goalMoveDelete(goalId: Long, moveId: Long) {
        val snap = data.goals
        update { it.withGoalMoveRemoved(goalId, moveId) }
        _messages.tryEmit(UiMsg("已刪除這筆紀錄", "復原") { update { it.copy(goals = snap) } })
    }

    /** 封存（不再佔帳戶的錢）或拿回來 */
    fun goalArchive(goalId: Long, archived: Boolean) {
        val snap = data.goals
        update { d -> d.copy(goals = d.goals.map { if (it.id == goalId) it.copy(archived = archived) else it }) }
        val name = data.goals.firstOrNull { it.id == goalId }?.name ?: ""
        _messages.tryEmit(UiMsg(if (archived) "已封存「$name」，帳戶不再標記它的錢" else "已把「$name」拿回來", "復原") { update { it.copy(goals = snap) } })
    }

    fun goalDelete(goalId: Long) {
        val snap = data.goals
        val name = data.goals.firstOrNull { it.id == goalId }?.name ?: ""
        update { d -> d.copy(goals = d.goals.filter { it.id != goalId }) }
        _messages.tryEmit(UiMsg("已刪除存錢目標：$name", "復原") { update { it.copy(goals = snap) } })
    }

    fun reorderAccounts(ids: List<Long>) {
        val pos = ids.withIndex().associate { it.value to it.index }
        update { d -> d.copy(accounts = d.accounts.map { a -> pos[a.id]?.let { a.copy(order = it) } ?: a }) }
    }

    fun reorderCategories(ids: List<Long>) {
        val pos = ids.withIndex().associate { it.value to it.index }
        update { d -> d.copy(categories = d.categories.map { c -> pos[c.id]?.let { c.copy(order = it) } ?: c }) }
    }

    fun moveAccount(id: Long, up: Boolean) {
        update { d ->
            val list = d.accounts.sortedBy { it.order }.toMutableList()
            val i = list.indexOfFirst { it.id == id }
            val j = if (up) i - 1 else i + 1
            if (i < 0 || j < 0 || j >= list.size) return@update d
            val a = list[i]; list[i] = list[j]; list[j] = a
            d.copy(accounts = list.mapIndexed { idx, acc -> acc.copy(order = idx) })
        }
    }

    // ───────── 分類 ─────────

    /** noIncome：收入分類「不算收入」（改了的話，記在這個分類的收入跟著改，見 Refund.kt） */
    fun saveCategory(id: Long?, name: String, emoji: String, color: Int, kind: TxType, parentId: Long?, budgetMode: Int = 0, noIncome: Boolean = false) {
        val ni = noIncome && kind == TxType.INCOME
        update { d ->
            if (id == null) {
                val order = d.categories.count { it.kind == kind && it.parentId == parentId }
                val c = Category(d.nextId, name, emoji, color, kind, parentId, order, budgetMode = budgetMode, noIncome = ni)
                d.copy(categories = d.categories + c, nextId = d.nextId + 1)
            } else {
                val was = d.catMap[id]?.noIncome ?: false
                val nd = d.copy(categories = d.categories.map {
                    if (it.id == id) it.copy(name = name, emoji = emoji, color = color, budgetMode = budgetMode)
                    else if (it.parentId == id) it.copy(color = color) else it
                })
                if (was != ni) nd.withCatNoIncome(id, ni) else nd
            }
        }
    }

    /** 子分類刪除後，記錄移回上層分類；上層分類有記錄時不能刪 */
    fun deleteCategory(id: Long): Boolean {
        val d = data
        val c = d.catMap[id] ?: return false
        if (c.parentId != null) {
            val pid = c.parentId
            commit(
                d.copy(
                    categories = d.categories.filter { it.id != id },
                    txns = d.txns.map { if (it.categoryId == id) it.copy(categoryId = pid) else it },
                    templates = d.templates.map { if (it.categoryId == id) it.copy(categoryId = pid) else it },
                    subs = d.subs.map { if (it.categoryId == id) it.copy(categoryId = pid) else it },
                )
            )
            return true
        }
        val ids = setOf(id) + d.childrenOf(id).map { it.id }
        val used = d.txns.count { it.categoryId in ids }
        if (used > 0) {
            toast("還有 $used 筆記錄使用這個分類，請先把它們改到別的分類")
            return false
        }
        d.subs.firstOrNull { it.categoryId in ids }?.let { s ->
            toast("訂閱「${s.name}」使用這個分類，請先把它改到別的分類")
            return false
        }
        if (d.topCategories(c.kind).size <= 1) {
            toast("至少要保留一個分類")
            return false
        }
        commit(
            d.copy(
                categories = d.categories.filter { it.id !in ids },
                templates = d.templates.filter { it.categoryId !in ids },
            )
        )
        return true
    }

    fun moveCategory(id: Long, up: Boolean) {
        update { d ->
            val c = d.catMap[id] ?: return@update d
            val siblings = d.categories.filter { it.kind == c.kind && it.parentId == c.parentId }.sortedBy { it.order }.toMutableList()
            val i = siblings.indexOfFirst { it.id == id }
            val j = if (up) i - 1 else i + 1
            if (i < 0 || j < 0 || j >= siblings.size) return@update d
            val a = siblings[i]; siblings[i] = siblings[j]; siblings[j] = a
            val newOrder = siblings.mapIndexed { idx, s -> s.id to idx }.toMap()
            d.copy(categories = d.categories.map { cat -> newOrder[cat.id]?.let { cat.copy(order = it) } ?: cat })
        }
    }

    // ───────── 訂閱／固定扣款（見 Subs.kt） ─────────

    /**
     * 新增（s.id = 0）或修改訂閱。新增的從今天開始提醒（開始日在以前的，以前那幾次不提醒）；
     * recordedDay：從某一筆記錄「設成固定扣款」時那筆的日期，那一次已經記了，不再提醒
     */
    fun saveSub(s: Sub, recordedDay: Long? = null) {
        update { d ->
            if (s.id == 0L) {
                val today = LocalDate.now().toEpochDay()
                val du = maxOf(newDoneUntil(s.start, today), recordedDay ?: Long.MIN_VALUE)
                d.copy(subs = d.subs + s.copy(id = d.nextId, bookId = d.currentBook.id, doneUntil = du, doneDays = emptyList()), nextId = d.nextId + 1)
            } else {
                // 改了扣款日期（頻率、間隔、哪幾天、開始日）：今天以前的照新的算會冒出沒處理的，當作都處理過了，從今天開始照新的提醒
                val today = LocalDate.now().toEpochDay()
                d.copy(subs = d.subs.map {
                    if (it.id != s.id) it
                    else {
                        val ruleChanged = it.freq != s.freq || it.every != s.every || it.days != s.days || it.start != s.start
                        val du = if (ruleChanged) maxOf(it.doneUntil, today - 1) else it.doneUntil
                        s.copy(bookId = it.bookId, doneUntil = du, doneDays = it.doneDays.filter { x -> x > du })
                    }
                })
            }
        }
        toast(if (s.id == 0L) "已新增訂閱「${s.name}」" else "訂閱已儲存")
    }

    fun setSubPaused(id: Long, paused: Boolean) =
        update { d -> d.copy(subs = d.subs.map { if (it.id == id) it.copy(paused = paused) else it }) }

    /** 刪除訂閱（已經記好的記錄不動），可以復原 */
    fun deleteSubWithUndo(id: Long) {
        val d = data
        val i = d.subs.indexOfFirst { it.id == id }
        if (i < 0) return
        val s = d.subs[i]
        commit(d.copy(subs = d.subs.filter { it.id != id }))
        _messages.tryEmit(UiMsg("已刪除訂閱「${s.name}」", "復原") {
            val now = data
            if (now.subs.none { it.id == id }) commit(now.copy(subs = now.subs.toMutableList().apply { add(i.coerceAtMost(size), s) }))
        })
    }

    /**
     * 存貸款每月還款（見 Loan.kt；s.id = 0 新增）：從 s.start（下一期）開始提醒，以前的都算處理過；
     * 利息分類沒選時用「利息」支出分類，沒有就新增一個
     */
    fun saveLoan(s: Sub) {
        var d = data
        var cat = s.categoryId?.takeIf { d.catMap[it] != null } ?: d.interestCatId()
        if (cat == null) {
            val c = Category(d.nextId, INTEREST_CAT, "img:cat_interest", 8, TxType.EXPENSE, null, d.categories.count { it.kind == TxType.EXPENSE && it.parentId == null })
            d = d.copy(categories = d.categories + c, nextId = d.nextId + 1)
            cat = c.id
        }
        val today = LocalDate.now().toEpochDay()
        val du = maxOf(s.start, today) - 1
        val isNew = s.id == 0L || d.subs.none { it.id == s.id }
        d = if (isNew) {
            d.copy(subs = d.subs + s.copy(id = d.nextId, bookId = d.currentBook.id, categoryId = cat, doneUntil = du, doneDays = emptyList()), nextId = d.nextId + 1)
        } else {
            d.copy(subs = d.subs.map { if (it.id == s.id) s.copy(bookId = it.bookId, categoryId = cat, doneUntil = du, doneDays = emptyList()) else it })
        }
        commit(d)
        toast(if (isNew) "已設定每月還款" else "每月還款已儲存")
    }

    /**
     * 記下訂閱 id 在 day 的這次扣款（twd：台幣金額；外幣扣台幣帳戶時 pending＝待請款）。
     * 可以復原：刪掉那一筆、這一次回到還沒處理。外幣沒有給 twd 時用目前匯率，沒有匯率就不記、回傳 false。
     */
    fun recordSub(id: Long, day: Long, twd: Long? = null, pending: Boolean = true, fxMinor: Long? = null): Boolean {
        val d = data
        val orig = d.subs.firstOrNull { it.id == id } ?: return false
        // 外幣這一次的金額可以和設定的不同（確認視窗裡改了）；訂閱本身不動
        val s = if (fxMinor != null && orig.isForeign) orig.copy(amount = fxMinor) else orig
        val amt = twd ?: d.subTwd(s) ?: run { toast("還沒有 ${s.cur} 的匯率，請先設定匯率"); return false }
        // 貸款還款記成兩筆（還本金的轉帳＋利息），見 Loan.kt
        val ts = d.subTxns(s, day, d.nextId, amt, pending)
        commit(d.copy(txns = sortTxns(d.txns + ts), subs = d.subs.map { if (it.id == id) it.markDone(day) else it }, nextId = d.nextId + ts.size))
        val shown = if (s.isForeign) formatFx(s.amount, s.cur) else formatMoney(s.amount)
        val msg = if (s.isLoan) d.loanSplit(s, day).let { sp ->
            "已記 ${s.name} ${sp.periodText()}：還本金 ${formatMoney(sp.principal)}" + if (sp.interest > 0L) "＋利息 ${formatMoney(sp.interest)}" else ""
        } else "已記 ${s.name} $shown"
        _messages.tryEmit(UiMsg(msg, "復原") { undoSub(id, orig, ts.map { it.id }.toSet()) })
        return true
    }

    /** 通知上按了「記好了」「略過這次」「全部記好」（App 開著時由這裡處理，才有「復原」）；已經處理過的跳過 */
    fun handleSubNotice(items: List<Pair<Long, Long>>, skip: Boolean) {
        val left = items.filter { (id, day) -> data.subs.firstOrNull { it.id == id }?.isDone(day) == false }
        when {
            left.isEmpty() -> tw.moneybook.app.notify.SubNotifier.refreshShown(appContext, data)
            skip -> left.forEach { (id, day) -> skipSub(id, day) }
            left.size == 1 -> recordSub(left[0].first, left[0].second)
            else -> recordAllSubs(left)
        }
    }

    /**
     * 存一張自己的圖片（帳戶、分類圖示用），回傳圖示字串「pic:<id>」。src 是去背前的原圖（沒有就不存）。
     * 先存進資料裡，帳戶、分類按儲存時才用到；最後沒用到的下次打開 App 清掉。
     */
    fun addPic(
        png: android.graphics.Bitmap,
        src: android.graphics.Bitmap? = null,
        /** 有貼紙、文字時：還沒貼東西的底圖和貼紙、文字（下次還能再改） */
        base: android.graphics.Bitmap? = null,
        layers: List<PicLayer> = emptyList(),
    ): String {
        val id = newPicId()
        val deco = base != null && layers.isNotEmpty()
        val pic = UserPic(
            tw.moneybook.app.ui.encodePic(png),
            src?.let { tw.moneybook.app.ui.encodePic(it, allowJpeg = true) } ?: "",
            if (deco) tw.moneybook.app.ui.encodePic(base!!, allowJpeg = true) else "",
            if (deco) layers else emptyList(),
        )
        update { d -> d.copy(pics = d.pics + (id to pic)) }
        return tw.moneybook.app.ui.UserPics.PREFIX + id
    }

    /**
     * 已經存好的圖片重新加貼紙、文字：底圖、去背前的原圖照用（不重新壓縮），回傳新的 pic:<id>；
     * 貼紙、文字都刪光了就變回底圖。存成新的一張，帳戶、分類按「取消」時原本那張還在。
     */
    fun redecoratePic(oldId: String, out: android.graphics.Bitmap?, layers: List<PicLayer>): String? {
        val old = data.pics[oldId] ?: return null
        val base = old.base.ifEmpty { old.png }
        val pic = if (layers.isEmpty() || out == null) UserPic(base, old.src)
        else UserPic(tw.moneybook.app.ui.encodePic(out), old.src, base, layers)
        val id = newPicId()
        update { d -> d.copy(pics = d.pics + (id to pic)) }
        return tw.moneybook.app.ui.UserPics.PREFIX + id
    }

    /** 可以當貼紙的自己的圖片（有用到的那些） */
    fun ownPicChoices(): List<String> = data.usedPicIds().filter { it in data.pics }.sorted().map { tw.moneybook.app.ui.UserPics.PREFIX + it }

    private fun newPicId(): String = "p" + System.currentTimeMillis().toString(36) + (0..999).random()

    /** 刷卡通知：勾選要讀的 App（套件名稱, 名稱）；原本就有的 App 保留它對應的卡 */
    fun setNotiApps(apps: List<Pair<String, String>>) {
        update { d ->
            val old = d.notiApps.associateBy { it.pkg }
            d.copy(notiApps = apps.distinctBy { it.first }.map { (p, l) -> old[p]?.copy(label = l) ?: NotiApp(p, l) })
        }
    }

    /** 刷卡通知：這個 App 的通知是哪幾張卡、沒寫末四碼時記到哪張（null＝每次問） */
    fun setNotiAppCards(pkg: String, cardIds: List<Long>, defaultCard: Long?) {
        update { d -> d.copy(notiApps = d.notiApps.map { if (it.pkg == pkg) it.copy(cardIds = cardIds.distinct(), defaultCard = defaultCard) else it }) }
    }

    // ───────── 刷卡待確認（見 CardPending.kt） ─────────

    /** 改一筆待確認；手機上的通知跟著更新（記好了就收掉） */
    private fun setPend(id: Long, f: (CardPend) -> CardPend) {
        tw.moneybook.app.notify.CardPendLog.update(appContext) { list -> list.map { if (it.id == id) f(it) else it } }
        tw.moneybook.app.notify.CardPendNotifier.refreshShown(appContext)
    }

    /** 「其實是刷卡」：被當成廣告的那則放回待確認（復原＝再拿掉） */
    fun forceSpend(n: CapturedNoti) {
        var added: CardPend? = null
        tw.moneybook.app.notify.CardPendLog.update(appContext) { list ->
            val out = forceSpendPend(list, n, data, System.currentTimeMillis()) ?: return@update list
            added = out.firstOrNull { p -> p.src.any { it.notiId == n.id } }
            out
        }
        val p = added ?: return
        tw.moneybook.app.notify.CardPendNotifier.later(appContext)
        _messages.tryEmit(UiMsg("放回待確認了：${pendTitle(p)}", "復原") {
            tw.moneybook.app.notify.CardPendLog.update(appContext) { list ->
                list.mapNotNull { q ->
                    when {
                        q.src.none { it.notiId == n.id } -> q
                        q.src.size == 1 -> null
                        else -> q.copy(src = q.src.filter { it.notiId != n.id })
                    }
                }
            }
        })
    }

    private fun pendTitle(p: CardPend): String =
        data.pendName(p) + " " + if (p.cur.isEmpty()) formatMoney(p.amount) else formatFx(p.amount, p.cur)

    /**
     * 記下一筆刷卡（記在目前的帳本；卡、分類由畫面決定）。外幣記在台幣卡：twd 是台幣金額，沒給就用目前匯率，
     * 沒有匯率回傳 false（畫面要問）。可以復原：刪掉那一筆、回到待確認。
     */
    fun recordPend(
        id: Long, cardId: Long, catId: Long?, twd: Long? = null, pending: Boolean = true, est: Boolean = false, shop: String = "",
        /** 試刷直接填的實際金額（台幣）；null＝照通知的金額 */
        amount: Long? = null,
    ): Boolean {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id && it.state == PendState.WAIT } ?: return false
        if (p.kind == PendKind.REFUND) return recordRefund(id, cardId, twd)
        val d = data
        // 寫「分 N 期」的記成 N 期；預先授權記成預估
        val list = if (p.isInst) d.pendInstTxns(p, d.nextId, d.currentBook.id, cardId, catId)
        else listOf(
            (d.pendTxn(p, d.nextId, d.currentBook.id, cardId, catId, twd, pending) ?: run { toast("還沒有 ${p.cur} 的匯率，請先設定匯率"); return false })
                // 試刷選「記」也記成預估（跟預先授權一樣，請款時再改金額）
                .let { if (p.kind == PendKind.PREAUTH || est) it.copy(est = true) else it }
                // 通知沒寫商店、按記時自己填的店家
                .let { if (shop.isNotBlank() && it.shop.isBlank()) it.copy(shop = shop.trim()) else it }
                // 試刷直接填了實際金額（加油站不會再通知請款的金額）：記成那個金額，不是預估
                .let { if (amount != null && amount > 0 && p.cur.isEmpty()) it.copy(amount = amount, est = false) else it }
        )
        val ids = list.map { it.id }.toSet()
        commit(d.copy(txns = sortTxns(d.txns + list), nextId = d.nextId + list.size))
        setPend(id) { it.copy(state = PendState.DONE, txnId = list.first().id, cardId = cardId) }
        val msg = when {
            p.isInst -> "已記 ${p.merchant.ifEmpty { "刷卡" }} 分 ${list.size} 期，${instSplitText(p.amount, list.size)}"
            amount != null && amount > 0 && p.cur.isEmpty() -> "已記 ${data.pendName(p)} ${formatMoney(amount)}"
            p.kind == PendKind.PREAUTH || est -> "已記成預估 ${pendTitle(p)}，請款時再改"
            else -> "已記 ${pendTitle(p)}"
        }
        _messages.tryEmit(UiMsg(msg, "復原") {
            val now = data
            commit(now.copy(txns = now.txns.filter { it.id !in ids }))
            setPend(id) { it.copy(state = PendState.WAIT, txnId = 0L) }
        })
        return true
    }

    /** 「退款」分類（沒有就建一個，見 ensureRefundCat）；回傳分類 id */
    fun ensureRefundCat(): Long {
        val (nd, id) = data.ensureRefundCat()
        if (nd !== data) commit(nd)
        return id
    }

    /**
     * 刷卡退款：記成那張卡的收入、分類「退款」（不算收入），自動連到原本那筆（找不到就只是不算收入）。
     * 外幣記在台幣卡：twd 是台幣金額，沒給就用目前匯率，沒有匯率回傳 false。可以復原。
     */
    fun recordRefund(id: Long, cardId: Long, twd: Long? = null): Boolean {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id && it.state == PendState.WAIT } ?: return false
        val before = data
        val (d, catId) = before.ensureRefundCat()
        val link = d.pendRefundOf(p, cardId)
        val t = d.pendRefundTxn(p, d.nextId, d.currentBook.id, cardId, catId, link?.id ?: 0L, twd)
            ?: run { toast("還沒有 ${p.cur} 的匯率，請先設定匯率"); return false }
        commit(d.copy(txns = sortTxns(d.txns + t), nextId = d.nextId + 1))
        setPend(id) { it.copy(state = PendState.DONE, txnId = t.id, cardId = cardId) }
        val catName = link?.categoryId?.let { d.catMap[it]?.name }
        val amt = if (p.cur.isEmpty()) formatMoney(p.amount) else formatFx(p.amount, p.cur)
        _messages.tryEmit(UiMsg(if (link != null) "已記 退款 $amt，統計從${catName ?: "原本那筆"}扣掉" else "已記 退款 $amt（不算收入）", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.filter { it.id != t.id }))
            setPend(id) { it.copy(state = PendState.WAIT, txnId = 0L) }
        })
        return true
    }

    /** 預先授權的請款：預估那筆改成實際金額（請款落在下一期就改入帳月份），這筆刷卡算記好了。可以復原 */
    fun settlePreauthPend(id: Long, txnId: Long) {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id && it.state == PendState.WAIT } ?: return
        val d = data
        val old = d.txnMap[txnId] ?: return
        commit(d.settlePreauth(txnId, p.amount, p.day))
        setPend(id) { it.copy(state = PendState.DONE, txnId = txnId) }
        _messages.tryEmit(UiMsg("已改成 ${formatMoney(p.amount)}（原本預估 ${formatMoney(old.amount)}）", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { if (it.id == txnId) old else it }))
            setPend(id) { it.copy(state = PendState.WAIT, txnId = 0L) }
        })
    }

    /** 預估放太久（見 EstDue.kt）：自己填實際金額，不再是預估（入帳月份照原本的日期）。可以復原 */
    fun fillEst(txnId: Long, amount: Long) {
        val d = data
        val old = d.txnMap[txnId] ?: return
        if (amount <= 0) return
        commit(d.settlePreauth(txnId, amount, old.day))
        _messages.tryEmit(UiMsg("已改成 ${formatMoney(amount)}（原本預估 ${formatMoney(old.amount)}）", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.map { if (it.id == txnId) old else it }))
        })
    }

    /** 首頁「試刷」膠囊：通知點進來時要展開哪一張提醒（首頁用掉就清掉） */
    var remindAsk by mutableStateOf<String?>(null)

    /** 「是另一筆」：不是預先授權的請款，變回一般的刷卡；可以復原 */
    fun notPrePend(id: Long) {
        setPend(id) { it.copy(notPre = true) }
        _messages.tryEmit(UiMsg("已改成一般的刷卡", "復原") { setPend(id) { it.copy(notPre = false) } })
    }

    /**
     * 刷卡對到訂閱：記成那次訂閱（見 pendSubTxn），訂閱那一次也算處理過。外幣對外幣記在台幣卡、沒有匯率時回傳 false（畫面要問）。
     * 可以復原：刪掉那一筆、訂閱那一次回到還沒處理、回到待確認。
     */
    fun recordPendSub(id: Long, twd: Long? = null, pending: Boolean = true): Boolean {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id && it.state == PendState.WAIT } ?: return false
        val d = data
        val m = d.pendSub(p, d.resolveCard(p))?.takeIf { !it.done } ?: return false
        val t = d.pendSubTxn(p, m, d.nextId, twd, pending) ?: run { toast("還沒有 ${m.sub.cur} 的匯率，請先設定匯率"); return false }
        val old = m.sub
        commit(d.copy(txns = sortTxns(d.txns + t), subs = d.subs.map { if (it.id == old.id) it.markDone(m.day) else it }, nextId = d.nextId + 1))
        setPend(id) { it.copy(state = PendState.DONE, txnId = t.id) }
        _messages.tryEmit(UiMsg("已記 ${old.name} ${formatMoney(t.amount)}", "復原") {
            val now = data
            commit(now.copy(
                txns = now.txns.filter { it.id != t.id },
                subs = now.subs.map { if (it.id == old.id) it.copy(doneUntil = old.doneUntil, doneDays = old.doneDays) else it },
            ))
            setPend(id) { it.copy(state = PendState.WAIT, txnId = 0L) }
        })
        return true
    }

    /** 「不是這個訂閱」：變回一般的刷卡，訂閱提醒那一次回來；可以復原 */
    fun notSubPend(id: Long) {
        setPend(id) { it.copy(notSub = true) }
        _messages.tryEmit(UiMsg("已改成一般的刷卡", "復原") { setPend(id) { it.copy(notSub = false) } })
    }

    /** 刷卡有待確認時發手機通知的開關；關掉時收掉通知 */
    fun setCardNotify(on: Boolean) {
        update { d -> d.copy(prefs = d.prefs.copy(cardNotify = on)) }
        if (on) tw.moneybook.app.notify.CardPendNotifier.post(appContext, data, silent = true)
        else tw.moneybook.app.notify.CardPendNotifier.cancel(appContext)
        // 預估放太久的提醒也跟著這個開關（用訂閱通知的定時檢查）
        tw.moneybook.app.notify.SubNotifier.schedule(appContext, data.prefs)
    }

    /** 通知上按了「記好了」「不是消費」（App 開著時由這裡處理，才有「復原」） */
    fun handlePendNotice(id: Long, record: Boolean) {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id && it.state == PendState.WAIT } ?: return
        if (!record) { notSpendPend(id); return }
        val d = data
        val card = d.resolveCard(p) ?: return
        val sm = d.pendSub(p, card)?.takeIf { !it.done && it.exact }
        if (sm != null) recordPendSub(id) else recordPend(id, card, d.pendCat(p, card))
    }

    /**
     * 事後在修改頁改了卡，選「以後都記到這張」：這種通知以後記到 cardId（見 relearnCard），可以復原。
     */
    fun relearnCard(s: NotiSrc, cardId: Long) {
        val before = data
        val name = before.accMap[cardId]?.name ?: return
        update { d -> d.relearnCard(s, cardId, LocalDate.now().toEpochDay()) }
        _messages.tryEmit(UiMsg("以後${relearnWhat(s)}記到$name", "復原") {
            update { d -> d.copy(accounts = d.accounts.map { a -> before.accMap[a.id]?.let { o -> a.copy(cardNos = o.cardNos) } ?: a }, notiApps = before.notiApps) }
        })
    }

    /**
     * 存一個刷卡通知範本（id 是 0＝新的）。存好後這個 App 收到的通知用新範本重讀：
     * 待確認裡還沒處理的換成新讀到的，還沒放進去的放進去。
     */
    fun saveTpl(t: NotiTpl) {
        var saved = t
        update { d ->
            if (t.id != 0L && d.notiTpls.any { it.id == t.id }) d.copy(notiTpls = d.notiTpls.map { if (it.id == t.id) t else it })
            else {
                saved = t.copy(id = d.nextId)
                d.copy(notiTpls = d.notiTpls + saved, nextId = d.nextId + 1)
            }
        }
        var n = 0
        val captured = tw.moneybook.app.notify.CardNotiLog.load(appContext)
        tw.moneybook.app.notify.CardPendLog.update(appContext) { list ->
            val (out, k) = retplPends(list, captured, data, saved, System.currentTimeMillis())
            n = k
            out
        }
        toast("範本存好了" + if (n > 0) "，重讀了 $n 則通知" else "")
    }

    /** 刪掉一個範本，可以復原 */
    fun deleteTpl(id: Long) {
        val d = data
        val t = d.notiTpls.firstOrNull { it.id == id } ?: return
        val name = d.tplName(t)
        commit(d.copy(notiTpls = d.notiTpls.filter { it.id != id }))
        _messages.tryEmit(UiMsg("已刪除範本「$name」", "復原") {
            update { now -> if (now.notiTpls.any { it.id == id }) now else now.copy(notiTpls = now.notiTpls + t) }
        })
    }

    /** 記一筆（改一下）存好了：待確認那筆算記好了 */
    fun pendSaved(id: Long, txnId: Long) {
        setPend(id) { if (it.state == PendState.WAIT) it.copy(state = PendState.DONE, txnId = txnId) else it }
    }

    /** 已經記好的那筆才收到有店名的另一則：補上店家，可以復原 */
    fun backfillPendShop(txnId: Long, shop: String) {
        val old = data.txnMap[txnId]?.takeIf { it.shop.isBlank() } ?: return
        update { d -> d.copy(txns = d.txns.map { if (it.id == txnId) it.linkBankShop(shop) else it }) }
        _messages.tryEmit(UiMsg("剛剛記的 ${formatMoney(old.amount)} 補上店家 $shop", "復原") {
            update { d -> d.copy(txns = d.txns.map { if (it.id == txnId) it.copy(shop = old.shop, bankShop = old.bankShop) else it }) }
        })
    }

    /** 「不是消費」：拿掉，可以復原（試刷選「不記」也是這個，提示寫試刷） */
    fun notSpendPend(id: Long) {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id } ?: return
        setPend(id) { it.copy(state = PendState.NOT) }
        _messages.tryEmit(UiMsg("已拿掉 ${pendTitle(p)}" + if (p.maybeTest) "（試刷，不記）" else "", "復原") { setPend(id) { it.copy(state = PendState.WAIT) } })
    }

    /** 「已經記過了」：認走 txnId 那一筆，不記新的；那筆補上銀行寫的商店（下次照它的記法帶），可以復原 */
    fun hadPend(id: Long, txnId: Long) {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id } ?: return
        val title = pendTitle(p)
        val old = data.txnMap[txnId]
        if (old != null && p.merchant.isNotBlank()) {
            val d = data
            commit(d.copy(txns = d.txns.map { if (it.id == txnId) it.linkBankShop(p.merchant) else it }))
        }
        setPend(id) { it.copy(state = PendState.HAD, txnId = txnId) }
        _messages.tryEmit(UiMsg("$title 已經記過了", "復原") {
            if (old != null) {
                val now = data
                commit(now.copy(txns = now.txns.map { if (it.id == txnId) it.copy(shop = old.shop, bankShop = old.bankShop) else it }))
            }
            setPend(id) { it.copy(state = PendState.WAIT, txnId = 0L) }
        })
    }

    /**
     * 對不到卡時選了卡片。remember＝記住：
     * 有末四碼 → 沒有卡有這組就加到這張卡（標成從通知學的）；好幾張卡都有 → 這張卡加進這個 App 的卡（App 的卡優先）；
     * 沒有末四碼 → 有標題就記住「這個標題 → 這張卡」，沒有標題就當這個 App 的預設卡。
     */
    fun pickPendCard(id: Long, cardId: Long, remember: Boolean) {
        val p = tw.moneybook.app.notify.CardPendLog.load(appContext).firstOrNull { it.id == id } ?: return
        setPend(id) { it.copy(cardId = cardId) }
        if (!remember) return
        val s = p.src.firstOrNull { it.last4.isNotEmpty() } ?: p.src.first()
        val today = LocalDate.now().toEpochDay()
        update { d ->
            fun addToApp(dd: AppData) = dd.copy(notiApps = dd.notiApps.map { a -> if (a.pkg == s.pkg && cardId !in a.cardIds) a.copy(cardIds = a.cardIds + cardId) else a })
            if (s.last4.isNotEmpty()) {
                val holders = d.accounts.filter { a -> a.cardNos.any { it.digits == s.last4 } }
                val withNo = if (holders.none { it.id == cardId })
                    d.copy(accounts = d.accounts.map { a -> if (a.id == cardId) a.copy(cardNos = a.cardNos + CardNo(s.last4, learned = today)) else a })
                else d
                if (holders.isEmpty()) withNo else addToApp(withNo)
            } else if (titleKey(s.title).isNotEmpty()) {
                d.copy(notiApps = d.notiApps.map { a -> if (a.pkg == s.pkg) a.copy(titles = a.titles + (titleKey(s.title) to cardId)) else a })
            } else {
                d.copy(notiApps = d.notiApps.map { a -> if (a.pkg == s.pkg) a.copy(defaultCard = cardId) else a })
            }
        }
    }

    /** 到期通知的設定（null＝不改）；開關關掉時收掉通知、取消定時檢查 */
    /** 每天提醒記帳的設定（見 Remind.kt）；關掉時收掉掛著的通知 */
    fun setRemind(on: Boolean? = null, time: Int? = null, days: Int? = null, skipDone: Boolean? = null) {
        update { d ->
            d.copy(prefs = d.prefs.copy(
                remind = on ?: d.prefs.remind,
                remindTime = time ?: d.prefs.remindTime,
                remindDays = days ?: d.prefs.remindDays,
                remindSkipDone = skipDone ?: d.prefs.remindSkipDone,
            ))
        }
        tw.moneybook.app.notify.SubNotifier.schedule(appContext, data.prefs)
        if (!data.prefs.remind) tw.moneybook.app.notify.RemindNotifier.cancel(appContext)
    }

    /** 通知上按了「今天沒花錢」：今天就算記過，不再提醒 */
    fun remindQuietToday() {
        update { d -> d.copy(prefs = d.prefs.copy(remindQuietDay = todayEpoch())) }
        tw.moneybook.app.notify.RemindNotifier.cancel(appContext)
    }

    /** 「先送一則試試看」 */
    fun remindTest() {
        tw.moneybook.app.notify.RemindNotifier.post(appContext, data, force = true)
    }

    fun setSubNotify(on: Boolean? = null, time: Int? = null, repeat: Int? = null, ahead: Int? = null) {
        update { d ->
            d.copy(prefs = d.prefs.copy(
                subNotify = on ?: d.prefs.subNotify,
                subNotifyTime = time ?: d.prefs.subNotifyTime,
                subNotifyRepeat = repeat ?: d.prefs.subNotifyRepeat,
                subNotifyAhead = ahead ?: d.prefs.subNotifyAhead,
            ))
        }
        tw.moneybook.app.notify.SubNotifier.schedule(appContext, data.prefs)
        if (!data.prefs.subNotify) tw.moneybook.app.notify.SubNotifier.cancel(appContext)
    }

    /** 這一次不記（例如這個月退訂了），可以復原 */
    fun skipSub(id: Long, day: Long) {
        val d = data
        val s = d.subs.firstOrNull { it.id == id } ?: return
        commit(d.copy(subs = d.subs.map { if (it.id == id) it.markDone(day) else it }))
        _messages.tryEmit(UiMsg("已略過 ${s.name}（${LocalDate.ofEpochDay(day).monthValue}/${LocalDate.ofEpochDay(day).dayOfMonth}）", "復原") { undoSub(id, s, emptySet()) })
    }

    /**
     * 訂閱提醒按「已經記過了」：不記新的，這一次算處理過，自己記的那一筆加上 #訂閱（之後不會再被別的訂閱認走）。
     * 可以復原：拿掉標籤、這一次回到還沒處理。
     */
    fun subAlready(id: Long, day: Long, txnId: Long) {
        val d = data
        val s = d.subs.firstOrNull { it.id == id } ?: return
        val t = d.txns.firstOrNull { it.id == txnId } ?: return
        val hadTag = Sub.TAG in t.tags
        commit(d.copy(
            txns = d.txns.map { if (it.id == txnId) it.copy(tags = (it.tags + Sub.TAG).distinct()) else it },
            subs = d.subs.map { if (it.id == id) it.markDone(day) else it },
        ))
        val dt = LocalDate.ofEpochDay(t.day)
        _messages.tryEmit(UiMsg("${s.name} ${dt.monthValue}/${dt.dayOfMonth} 的那筆標成訂閱了", "復原") {
            val now = data
            commit(now.copy(
                txns = if (hadTag) now.txns else now.txns.map { if (it.id == txnId) it.copy(tags = it.tags - Sub.TAG) else it },
                subs = now.subs.map { if (it.id == id) it.copy(doneUntil = s.doneUntil, doneDays = s.doneDays) else it },
            ))
        })
    }

    /** 首頁「全部記」：到期的都記（外幣用目前匯率、待請款；沒有匯率的留著；可能已經記過的留著讓使用者選），可以一起復原 */
    fun recordAllSubs(items: List<Pair<Long, Long>>) {
        var d = data
        val before = d.subs.associateBy { it.id }
        val added = ArrayList<Long>()
        var count = 0
        var left = 0
        for ((id, day) in items) {
            val s = d.subs.firstOrNull { it.id == id } ?: continue
            if (d.subHad(s, day) != null) continue
            val amt = d.subTwd(s)
            if (amt == null) { left++; continue }
            val ts = d.subTxns(s, day, d.nextId, amt, true)
            added.addAll(ts.map { it.id })
            d = d.copy(txns = d.txns + ts, subs = d.subs.map { if (it.id == id) it.markDone(day) else it }, nextId = d.nextId + ts.size)
            count++
        }
        if (added.isEmpty()) {
            if (left > 0) toast("還沒有匯率，請先設定匯率")
            return
        }
        commit(d.copy(txns = sortTxns(d.txns)))
        val ids = added.toSet()
        _messages.tryEmit(UiMsg("已記 $count 筆固定扣款" + if (left > 0) "（$left 筆沒有匯率，還留著）" else "", "復原") {
            val now = data
            commit(now.copy(txns = now.txns.filter { it.id !in ids }, subs = now.subs.map { x -> before[x.id]?.let { b -> x.copy(doneUntil = b.doneUntil, doneDays = b.doneDays) } ?: x }))
        })
    }

    /** 復原記下／略過：那一次回到還沒處理（訂閱其他設定照現在的），記下的那一筆刪掉 */
    private fun undoSub(id: Long, old: Sub, txnIds: Set<Long>) {
        val now = data
        commit(now.copy(
            txns = if (txnIds.isNotEmpty()) now.txns.filter { it.id !in txnIds } else now.txns,
            subs = now.subs.map { if (it.id == id) it.copy(doneUntil = old.doneUntil, doneDays = old.doneDays) else it },
        ))
    }

    // ───────── 常用範本 ─────────

    /** id = null 代表新增 */
    fun saveTemplate(id: Long?, name: String, dr: TxnDraft, icon: String = "") {
        update { d ->
            if (id == null) {
                val t = Template(d.nextId, name, dr.type, dr.amount, dr.categoryId, dr.accountId, dr.note, dr.tags, icon, if (dr.type == TxType.TRANSFER) "" else dr.shop)
                d.copy(templates = d.templates + t, nextId = d.nextId + 1)
            } else {
                d.copy(templates = d.templates.map {
                    if (it.id == id) Template(id, name, dr.type, dr.amount, dr.categoryId, dr.accountId, dr.note, dr.tags, icon, if (dr.type == TxType.TRANSFER) "" else dr.shop) else it
                })
            }
        }
    }

    /** 常用記帳清單的「改名稱和圖示」：馬上改好，可以復原 */
    fun setTemplateMeta(id: Long, name: String, icon: String) {
        val old = data.templates.firstOrNull { it.id == id } ?: return
        if (old.name == name && old.icon == icon) return
        update { d -> d.copy(templates = d.templates.map { if (it.id == id) it.copy(name = name, icon = icon) else it }) }
        _messages.tryEmit(UiMsg("已改好「$name」", "復原") {
            update { d -> d.copy(templates = d.templates.map { if (it.id == id) it.copy(name = old.name, icon = old.icon) else it }) }
        })
    }

    fun deleteTemplate(id: Long) = update { d -> d.copy(templates = d.templates.filter { it.id != id }) }

    /** 常用記帳清單左滑刪除：可以復原（放回原本的位置） */
    fun deleteTemplateWithUndo(id: Long) {
        val d = data
        val i = d.templates.indexOfFirst { it.id == id }
        if (i < 0) return
        val t = d.templates[i]
        commit(d.copy(templates = d.templates.filter { it.id != id }))
        _messages.tryEmit(UiMsg("已刪除常用記帳「${t.name}」", "復原") {
            val now = data
            if (now.templates.none { it.id == id }) commit(now.copy(templates = now.templates.toMutableList().apply { add(i.coerceAtMost(size), t) }))
        })
    }

    /** 常用記帳排序（記一筆的「常用」、桌面小工具都照這個順序）：ids 是拖曳後的順序 */
    fun reorderTemplates(ids: List<Long>) {
        val pos = ids.withIndex().associate { it.value to it.index }
        update { d -> d.copy(templates = d.templates.sortedBy { pos[it.id] ?: Int.MAX_VALUE }) }
    }

    // ───────── 外觀 ─────────

    fun setPalette(key: String) = update { it.copy(prefs = it.prefs.copy(palette = key)) }
    /** 自訂配色（使用者 12/17）：存起來並換成這一套 */
    fun setCustomPal(c: CustomPal) = update { it.copy(prefs = it.prefs.copy(customPal = c, palette = tw.moneybook.app.ui.CUSTOM_PAL)) }
    fun setMascot(key: String) = update {
        it.copy(prefs = it.prefs.copy(mascot = key, mascotLast = if (key != "none") key else it.prefs.mascotLast))
    }

    /** 開關吉祥物：關掉時記住目前選的，打開時還原 */
    fun setMascotOn(on: Boolean) = update {
        val p = it.prefs
        it.copy(
            prefs = if (on) p.copy(mascot = p.mascotLast.ifBlank { "deer" }.takeIf { k -> k != "none" } ?: "deer")
            else p.copy(mascot = "none", mascotLast = if (p.mascot != "none") p.mascot else p.mascotLast)
        )
    }
    fun setMascotName(name: String) = update { it.copy(prefs = it.prefs.copy(mascotName = name.take(12))) }
    fun setDark(mode: Int) = update { it.copy(prefs = it.prefs.copy(dark = mode)) }
    fun setCelebrate(on: Boolean) = update { it.copy(prefs = it.prefs.copy(celebrate = on)) }

    // ───────── 資料 ─────────

    fun exportCsv(): ByteArray = CsvIO.export(data)

    /**
     * 清除所有資料（合規檢查第 20 項；草圖 ci-out/about_wipe.png ④，使用者 12/5 選兩次確認）：回到剛安裝的樣子。
     * 記帳資料換成預設的，刷卡通知的原文、待確認、桌面小工具選的排版、通知過的紀錄、掛著的通知都清掉；手機上的備份檔不動。
     * 不能復原，所以沒有「復原」。通知存取權 App 關不掉，畫面要帶使用者去系統設定
     */
    fun wipeAll() {
        val ctx = appContext
        fun safe(f: () -> Unit) = try { f() } catch (_: Exception) { }
        safe { tw.moneybook.app.notify.CardNotiLog.clear(ctx) }
        safe { tw.moneybook.app.notify.CardPendLog.clear(ctx) }
        safe { java.io.File(ctx.filesDir, "card_backfill_done").delete() }
        safe { tw.moneybook.app.widget.WidgetBinds.clearAll(ctx) }
        safe { tw.moneybook.app.notify.EstNotifier.forget(ctx) }
        accMonths.clear()
        month = YearMonth.now()
        val d = try {
            store.wipe()
        } catch (_: Exception) {
            Defaults.create()
        }
        commit(d)
        safe { androidx.core.app.NotificationManagerCompat.from(ctx).cancelAll() }
        safe { tw.moneybook.app.notify.SubNotifier.schedule(ctx, data.prefs) }
    }

    /** 備份：記帳資料＋刷卡待確認（還沒按記的那幾筆也跟著換手機） */
    fun exportBackup(): ByteArray =
        BackupCodec.encode(data, tw.moneybook.app.notify.CardPendLog.load(appContext)).toByteArray(Charsets.UTF_8)

    fun restoreBackup(text: String): Boolean {
        return try {
            val d = Codec.decode(text)
            commit(d)
            // 備份檔有待確認就換成備份檔的（舊的備份檔沒有，手機上的不動）
            BackupCodec.pends(text)?.let { list -> tw.moneybook.app.notify.CardPendLog.update(appContext) { list } }
            true
        } catch (_: Exception) {
            false
        }
    }

    /** 檔案如果是別的記帳 App 匯出的格式，轉換出來給使用者預覽（還沒寫入）；不是這種格式回傳 null */
    fun previewLegacy(text: String): LegacyImport.Result? =
        try {
            if (LegacyImport.detect(CsvIO.parse(text))) LegacyImport.convert(data, text) else null
        } catch (_: Exception) {
            null
        }

    /** 確認後寫入預覽過的轉換結果 */
    fun applyLegacy(r: LegacyImport.Result) {
        val n = r.data.txns.size - data.txns.size
        commit(r.data)
        toast("已匯入 $n 筆記錄")
    }

    fun importCsv(text: String): Int {
        return try {
            val (d, n) = CsvIO.import(data, text)
            if (n > 0) commit(d)
            n
        } catch (_: Exception) {
            -1
        }
    }
}
