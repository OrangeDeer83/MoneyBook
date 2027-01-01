package tw.moneybook.app

import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth

enum class TxType { EXPENSE, INCOME, TRANSFER }

enum class AccountType(val label: String, val emoji: String) {
    CASH("現金", "img:acc_cash"),
    BANK("銀行", "img:acc_bank"),
    CARD("信用卡", "img:acc_card"),
    LOAN("貸款", "img:acc_loan_icon"),
    ECARD("電子票證", "img:acc_transit"),
    EPAY("電子支付", "img:acc_epay"),
    FOREIGN("外幣", "img:acc_foreign"),
    INVEST("投資", "img:extra_gold"),
    OTHER("其他", "img:acc_purse"),
}

data class Book(
    val id: Long,
    val name: String,
    val emoji: String,
    /** 每個月的預設預算 */
    val budget: Long = 0L,
    /** 個別月份的預算（key 是 "2026-09"），會蓋過預設值 */
    val monthBudgets: Map<String, Long> = emptyMap(),
    /** 沒花完的留到下個月（見 BudgetRoll.kt） */
    val rollover: Boolean = false,
    /** 超支的從下個月扣 */
    val rolloverNeg: Boolean = false,
    /** 從哪個月開始算（"2026-12"，打開「留到下個月」的那個月） */
    val rolloverFrom: String = "",
) {
    fun budgetFor(m: YearMonth): Long = monthBudgets[m.toString()] ?: budget
}

data class Account(
    val id: Long,
    val name: String,
    val emoji: String,
    val type: AccountType,
    val initial: Long,
    val order: Int,
    val hidden: Boolean = false,
    /** 文字徽章（例如「國泰」），空白代表用表情符號 */
    val badge: String = "",
    val badgeColor: Int = 0,
    /** 徽章雙色漸層的起點／終點（ARGB），0 代表沒有漸層、沿用 badgeColor 的單色 */
    val badgeFrom: Long = 0L,
    val badgeTo: Long = 0L,
    /** 信用卡：額度、結帳日、繳款日（0 代表未設定） */
    val creditLimit: Long = 0L,
    val statementDay: Int = 0,
    val dueDay: Int = 0,
    /** 信用卡共用額度：這張卡的額度要跟哪一張「主卡」共用（主卡的帳戶 id），0 = 不共用、用自己的額度 */
    val sharedLimitOf: Long = 0L,
    /** 投資帳戶：買賣預設的扣款帳戶（買進從這裡付、賣出轉回這裡）；0＝沒設定（用常用帳戶），-1＝不連動 */
    val payAccountId: Long = 0L,
    /** 手動標了星號的常用帳戶：記一筆選帳戶時固定放在最上面 */
    val favorite: Boolean = false,
    /** 外幣帳戶的幣別代碼（例如 USD）；空白是台幣帳戶。外幣帳戶的初始金額與餘額都用該幣別的最小單位（美元是分） */
    val currency: String = "",
    /** 投資帳戶裡可以放現金（例如 Firstrade 先存美金再買股票），currency 是現金的幣別、餘額就是現金，見 InvestCash.kt；舊資料沒有這兩個欄位 */
    val holdCash: Boolean = false,
    /** 打開「可以放現金」時的下一個 id：比它小的記錄是打開以前的，不算進現金 */
    val cashFrom: Long = 0L,
    /** 信用卡的卡號末四碼（可以好幾組：實體卡、手機綁定的虛擬卡號、舊卡），刷卡通知分辨是哪張卡用；舊資料沒有這個欄位 */
    val cardNos: List<CardNo> = emptyList(),
)

/**
 * 使用者自己選的圖示圖片（PNG 的 Base64，256×256，可以有透明）。
 * src：去背前的原圖（再去背、把擦掉的補回來用；沒去背過是空的）。
 * base、layers：加了貼紙、文字時，還沒貼東西的底圖和每個貼紙、文字（下次還能再拖動、修改）；png 是合成好的圖。
 * 沒加過的 base 是空的、layers 沒有東西，png 就是底圖。
 */
data class UserPic(val png: String, val src: String = "", val base: String = "", val layers: List<PicLayer> = emptyList())

data class Category(
    val id: Long,
    val name: String,
    val emoji: String,
    val color: Int,
    val kind: TxType,
    val parentId: Long?,
    val order: Int,
    /** 預算外（見 Budget.kt）：0＝跟著大分類（大分類的 0＝算預算）、1＝預算外、2＝算預算 */
    val budgetMode: Int = 0,
    /** 收入分類：不算收入（退款這種，見 Refund.kt）；記在這個分類的收入不算進收入統計 */
    val noIncome: Boolean = false,
)

/**
 * 一筆實際收到的報銷款（time：收到的時間，從 0 點算起的分鐘數；-1 是沒有時間，舊資料）。
 * amount 是這筆收款沖掉的台幣金額（統計用）；收到的是外幣、存進外幣帳戶時，fxAmount 是實際入帳的外幣金額（最小單位），
 * 外幣帳戶的餘額用它；其他情況是 0。
 */
data class ReimbPay(
    val day: Long, val accountId: Long?, val amount: Long, val time: Int = -1, val fxAmount: Long = 0L,
    /** 互相抵銷產生的（不是真的收到錢，沒有帳戶）：同一次抵銷的報銷和欠款兩邊用同一個編號，刪除時一起刪；0 是一般收款 */
    val offsetId: Long = 0L,
)

/**
 * 欠一個人的錢：amount 是記的時候欠多少（台幣；外幣欠款是預估的台幣），units 是外幣欠款欠的外幣（最小單位；台幣欠款是 0），
 * pays 是還款記錄，done＝已經結清（不管實際還的比欠的多或少，都不會再追）。
 */
data class DebtItem(val who: String, val amount: Long, val units: Long = 0L, val pays: List<DebtPay> = emptyList(), val done: Boolean = false)

/**
 * 一次還款（落在某一項欠款上）：amount 是這次從帳戶實際扣掉的台幣（還外幣欠款時是實際扣的台幣；用同幣別外幣帳戶還時是約當台幣），
 * fxAmount 是外幣帳戶實際扣掉的外幣（最小單位，其他情況是 0），units 是這次沖掉的欠款（台幣欠款是台幣，外幣欠款是外幣最小單位；
 * 還的比欠的多時，多出來的錢只算在 amount 裡）。
 */
data class DebtPay(
    val day: Long, val accountId: Long?, val amount: Long, val time: Int = -1, val fxAmount: Long = 0L, val units: Long = 0L,
    /** 互相抵銷產生的（見 ReimbPay.offsetId）；0 是一般還款 */
    val offsetId: Long = 0L,
)

/**
 * 一個報銷對象（例如幫 5 個人付款，每個人一項）：應收金額與實際收款紀錄。
 * 可以分次收款；收到的比應收少時，可以選擇繼續追，或結案不追了（不追的部分算自己的支出）。
 */
data class ReimbItem(
    val who: String = "",
    val amount: Long,
    val pays: List<ReimbPay> = emptyList(),
    val closed: Boolean = false,
) {
    val received: Long get() = pays.sumOf { it.amount }

    /** 還沒收到的金額（結案後就沒有了） */
    val remaining: Long get() = if (closed) 0L else (amount - received).coerceAtLeast(0L)

    /** 算進「報銷、不算支出」的金額：還在追就用應收，結案後只算實際收到的 */
    val effective: Long get() = if (closed) received else amount
}

data class Txn(
    val id: Long,
    val bookId: Long,
    val type: TxType,
    val amount: Long,
    val categoryId: Long?,
    val accountId: Long?,
    val toAccountId: Long?,
    val day: Long,
    val note: String,
    val tags: List<String>,
    val instGroup: Long? = null,
    val instIndex: Int = 0,
    val instTotal: Int = 0,
    /** 提前結清的那一筆（使用者 12/12，草圖 ci-out/inst_manage.png ③）：一筆代表第 instIndex～instTo 期；0＝一般的一期 */
    val instTo: Int = 0,
    val fee: Long = 0L,
    val discount: Long = 0L,
    /** 0 一般, 1 待報銷, 2 已報銷 */
    val reimb: Int = 0,
    val reimbAccountId: Long? = null,
    val reimbDay: Long? = null,
    /** 可報銷／已報銷的金額（可以少於實付，代表部分報銷） */
    val reimbAmount: Long = 0L,
    /** 各報銷對象的明細；舊資料沒有這個欄位，由上面的舊欄位換算（見 items） */
    val reimbItems: List<ReimbItem> = emptyList(),
    /** 更新餘額產生的「餘額調整」：只改帳戶餘額，不算收入或支出（type 只用來表示增加或減少） */
    val adjust: Boolean = false,
    /** 當天的幾點幾分（從 0 點算起的分鐘數 0～1439）；-1 是沒有時間（舊資料）。同一天的先後順序靠它 */
    val time: Int = -1,
    /**
     * 外幣金額（最小單位）：這筆記錄動到外幣帳戶時，外幣帳戶實際增減的金額；0 代表沒有外幣。
     * 這時 amount 一律是約當台幣（統計用）：外幣帳戶的消費／收入是當時匯率換算的台幣，
     * 台幣 ⇄ 外幣帳戶的轉帳（買賣外幣）則是台幣那一邊實際付出／收到的金額。
     */
    val fxAmount: Long = 0L,
    /**
     * 信用卡的入帳月份（算進哪一期帳單）：年×100＋月，例如 202611；0 = 依消費日期自動。
     * 消費日期和卡片實際入帳的日期不一樣（例如結帳日前一天刷的、隔天才入帳）時，用它指定算在哪一期。
     */
    val billMonth: Int = 0,
    /**
     * 台幣帳戶（例如台幣信用卡）刷外幣：外幣金額（最小單位）與幣別碼；0／空白 = 不是外幣消費。
     * 這時 amount 一律是台幣：還沒請款（fxPending）是用預估匯率算的預估金額，請款後改成銀行實際請款的台幣。
     * 匯率不另外存，用 amount ÷ 外幣金額算（預估時就是記帳用的匯率，請款後就是實際匯率）。
     */
    val fxSpendAmount: Long = 0L,
    val fxSpendCur: String = "",
    /** 外幣消費還沒請款：amount 是預估的台幣 */
    val fxPending: Boolean = false,
    /**
     * 欠款：別人先幫我付、我還沒還的部分，每個人一項（見 Debt.kt）。有欠款時帳戶只扣我自己付的 debtSelf（是 0 時 accountId 是 null），
     * 欠的部分等還款才從帳戶扣；整筆在記的那天就算支出。
     */
    val debtItems: List<DebtItem> = emptyList(),
    /** 有欠款時我自己付的那一份（台幣，從 accountId 扣）；外幣消費還沒請款時是預估，請款後是實際 */
    val debtSelf: Long = 0L,
    /** 預算外（見 Budget.kt）：0＝跟著分類、1＝預算外、2＝算預算 */
    val budgetOut: Int = 0,
    /** 從刷卡通知記的：是哪則通知（App、標題、末四碼）。事後在修改頁改卡時用它問「以後也記到這張嗎」；舊資料沒有 */
    val noti: NotiSrc? = null,
    /** 收入不算收入（記在「不算收入」的分類，見 Refund.kt）；分類的設定改了會跟著改 */
    val noIncome: Boolean = false,
    /** 退款：退的是哪一筆支出（id；0＝不是退款或沒選）。統計、預算從那筆的分類扣回，扣在退款這天的月份 */
    val refundOf: Long = 0L,
    /** 預先授權記的：金額是預估的，還沒請款（見 CardPendKinds.kt）；請款通知來了改金額、或自己在修改頁關掉 */
    val est: Boolean = false,
    /** 店家（選填）：刷卡通知記的先填銀行寫的商店（或上次的叫法），使用者可以改成自己的叫法 */
    val shop: String = "",
    /**
     * 銀行寫的商店名稱：跟刷卡通知連起來過才有（通知記的、或確認「已經有一筆」的），畫面上不能改、只能拿掉。
     * 下次同一家店的通知用它對到這筆，照這筆的店家、備註、分類帶（見 Shop.kt）
     */
    val bankShop: String = "",
    /**
     * 從別人分享的帳匯入的（見 DebtShare.kt）：對方那一筆的代號（分享者的 shareId:那筆 id:第幾項:方向）；
     * 同一筆再匯入一次時認得出來。自己記的是空白
     */
    val shareKey: String = "",
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(day)
    val month: YearMonth get() = YearMonth.from(LocalDate.ofEpochDay(day))

    /**
     * 實際金額：支出 = 原價 − 優惠 + 手續費；收入 = 金額 − 手續費；轉帳 = 轉帳金額。
     * 有欠款的支出 = 自己付的 + 每一項欠款算進支出的金額（還清時多付、免掉的會反映在這裡）。
     */
    val paid: Long
        get() = when (type) {
            TxType.EXPENSE -> if (debtItems.isNotEmpty()) (debtSelf + debtItems.sumOf { if (it.done) it.pays.sumOf { p -> p.amount } else it.amount }).coerceAtLeast(0L)
            else (amount - discount + fee).coerceAtLeast(0L)
            TxType.INCOME -> (amount - fee).coerceAtLeast(0L)
            TxType.TRANSFER -> amount
        }

    /** 報銷明細：新資料用 reimbItems，舊資料（只有單一報銷）換算成一個對象 */
    val items: List<ReimbItem>
        get() = when {
            reimbItems.isNotEmpty() -> reimbItems
            reimb == 1 -> listOf(ReimbItem("", reimbAmount))
            reimb == 2 -> listOf(ReimbItem("", reimbAmount, listOf(ReimbPay(reimbDay ?: day, reimbAccountId, reimbAmount)), true))
            else -> emptyList()
        }

    /** 還沒收到的報銷款 */
    val reimbOutstanding: Long get() = if (type == TxType.EXPENSE) items.sumOf { it.remaining } else 0L

    /** 換上新的報銷明細，並更新 reimb（0 無、1 有沒收完的、2 全部結案）與 reimbAmount（不算支出的金額） */
    fun withItems(list: List<ReimbItem>): Txn =
        if (list.isEmpty()) copy(reimb = 0, reimbAmount = 0L, reimbAccountId = null, reimbDay = null, reimbItems = emptyList())
        else copy(
            reimb = if (list.all { it.closed }) 2 else 1,
            reimbAmount = list.sumOf { it.effective },
            reimbAccountId = null, reimbDay = null,
            reimbItems = list,
        )

    /** 記的時候的總額（原價 − 優惠 + 手續費）；欠款還清時多付、免掉的不會改它（明細的灰色小字） */
    val recorded: Long get() = if (type == TxType.EXPENSE) (amount - discount + fee).coerceAtLeast(0L) else paid

    /** 報銷上限：原價 + 手續費（刷卡有優惠時，對方可能還是給你原價） */
    val reimbCap: Long get() = if (type == TxType.EXPENSE) amount + fee else 0L

    /** 報銷收到的錢比實付多（例如刷卡有優惠），多出來的算收入 */
    val reimbGain: Long get() = if (type == TxType.EXPENSE && reimb == 2 && reimbAmount > paid) reimbAmount - paid else 0L

    /** 退款：選了退的是哪一筆的收入（統計當成負的支出） */
    val isRefund: Boolean get() = type == TxType.INCOME && refundOf != 0L && !adjust

    /** 算進收入統計：收入、不是餘額調整、不是不算收入（退款） */
    val countsAsIncome: Boolean get() = type == TxType.INCOME && !adjust && !noIncome && refundOf == 0L

    /** 算進支出統計的金額（報銷的不算，轉帳只算手續費；退款是負的，從原本那筆的分類扣回） */
    val spent: Long
        get() = if (adjust) 0L else when (type) {
            TxType.EXPENSE -> if (reimb == 0) paid else (paid - reimbAmount).coerceAtLeast(0L)
            TxType.TRANSFER -> fee
            TxType.INCOME -> if (refundOf != 0L) -paid else 0L
        }
}

data class Template(
    val id: Long,
    val name: String,
    val type: TxType,
    val amount: Long,
    val categoryId: Long?,
    val accountId: Long?,
    val note: String,
    val tags: List<String>,
    /** 自己換的圖示；空白＝用分類的圖示 */
    val icon: String = "",
    /** 店家（選填） */
    val shop: String = "",
)

data class Prefs(
    val bookId: Long,
    val palette: String = "milktea",
    val mascot: String = "deer",
    val mascotName: String = "",
    /** 關掉吉祥物前選的是哪一種，重新打開時還原 */
    val mascotLast: String = "deer",
    val dark: Int = 0, // 0 跟隨系統, 1 淺色, 2 深色
    val celebrate: Boolean = true,
    /** 是否允許上網抓股價（預設關閉，在持股頁按「抓最新價格」時才會問） */
    val priceFetch: Boolean = false,
    /** 上次抓價是哪一天（epoch day），用來決定要不要自動再抓 */
    val priceFetchDay: Long = 0L,
    /** 帳戶分頁收折起來的類型（AccountType 的名稱），重開 App 後仍保留 */
    val collapsedAccTypes: List<String> = emptyList(),
    /** 統計頁、總資產頁的卡片排版（CardPage.key → CardLayout.encode()）；沒有的頁用預設排版 */
    val cardLayouts: Map<String, List<String>> = emptyMap(),
    /** 趨勢頁「分類走勢」挑的分類（最多 3 個）；空的＝用預設（最近 12 個月花最多的 3 個大分類） */
    val trendCats: List<Long> = emptyList(),
    /** 訂閱到期的手機通知（見 SubNotice.kt）：開關、幾點（一天中的第幾分鐘）、沒記再提醒幾天（SUB_REPEAT_DAILY＝每天）、提前幾天 */
    val subNotify: Boolean = false,
    val subNotifyTime: Int = 9 * 60,
    val subNotifyRepeat: Int = 2,
    val subNotifyAhead: Int = 0,
    /** 預購到了預計那天問「買了嗎？」（時間、再提醒天數跟訂閱的到期通知一樣） */
    val preorderNotify: Boolean = true,
    /** 刷卡有待確認時，吉祥物發手機通知（預設開） */
    val cardNotify: Boolean = true,
    /** 記一筆的店家格打開（true）或收起來；記一筆、修改、常用記帳共用，重開 App 後保留 */
    val shopOpen: Boolean = true,
    /** 寬版（橫拿、平板）導覽列放右邊（使用者 12/13）；記一筆的面板開在另一邊。預設左邊 */
    val railRight: Boolean = false,
    /**
     * 每天提醒記帳（使用者 12/12，草圖 ci-out/remind_plan.png，見 Remind.kt）：開關、幾點（一天中的第幾分鐘）、
     * 哪幾天（位元：週一＝1、週二＝2…週日＝64）、今天已經記過就不提醒、按了「今天沒花錢」的那天（epoch day）
     */
    val remind: Boolean = false,
    val remindTime: Int = 22 * 60,
    val remindDays: Int = REMIND_ALL_DAYS,
    val remindSkipDone: Boolean = true,
    val remindQuietDay: Long = -1L,
    /**
     * 隱私與安全（使用者 12/12，草圖 ci-out/lock_plan.png，見 Lock.kt）：開 App 要解鎖（手機的指紋、臉或螢幕鎖）、
     * 離開幾秒後要重新解鎖（0＝馬上）、切換 App 時把畫面蓋住（最近使用的 App 看不到、不能截圖）、桌面小工具也隱藏金額；
     * 把金額蓋起來（首頁的眼睛，跟解鎖分開）
     */
    val lockOn: Boolean = false,
    val lockAfter: Int = 60,
    val lockSecure: Boolean = true,
    val lockWidgets: Boolean = false,
    val hideAmounts: Boolean = false,
    /** 年度回顧（見 YearReview.kt）：首頁的泡泡點過或關掉的是哪一年（0＝都還沒），那一年就不再冒 */
    val reviewSeen: Int = 0,
    /** 自訂配色（見 ui/Palettes.kt 的 autoPal）；palette 是 "custom" 時用這一套，沒建過是 null */
    val customPal: CustomPal? = null,
    /** 分享欠款時，自己在對方那邊叫什麼（第一次分享時問，見 DebtShare.kt） */
    val myName: String = "",
    /** 分享欠款用的代號（第一次分享時隨機產生）：對方匯入時用它認出同一筆帳 */
    val shareId: String = "",
    /** 分享給某個人時訊息裡寫的對方名字（使用者 12/24：可以改、要記住）；只存跟這邊記的名字不同的，key 是這邊記的名字 */
    val shareAlias: Map<String, String> = emptyMap(),
    /** 分享給這些人時附上代碼（使用者 1/1：對方也用記帳本才打開，預設關掉）；存這邊記的名字 */
    val shareCode: Set<String> = emptySet(),
)

/**
 * 自訂配色（使用者 12/17，草圖 ci-out/custom_color.png、auto_pal.png）：只存使用者挑的顏色，
 * 其他（卡片、淡色底、字、深色模式）由 autoPal 照規則算。顏色是 0xAARRGGBB，0 表示「沒挑、自動算」
 */
data class CustomPal(
    val name: String = "我的配色",
    val primary: Long = 0xFF468CC8,
    /** 點綴色自動算的方式：0 和諧（鄰近色）、1 活潑（對比色） */
    val accentMode: Int = 0,
    val accent: Long = 0L,
    val bg: Long = 0L,
    val inc: Long = 0L,
    val exp: Long = 0L,
)

data class AppData(
    val books: List<Book>,
    val accounts: List<Account>,
    val categories: List<Category>,
    val txns: List<Txn>,
    val templates: List<Template>,
    val prefs: Prefs,
    val nextId: Long,
    /** 外幣的目前匯率（手動設定，沒有的幣別看最近一次買賣的成交匯率），舊資料沒有這個欄位 */
    val rates: List<FxRate> = emptyList(),
    /** 投資帳戶的買賣記錄與價格（舊資料沒有這兩個欄位，就是空的） */
    val trades: List<Trade> = emptyList(),
    val prices: List<PriceSnap> = emptyList(),
    /** 股息、股利（見 Dividend.kt）；舊資料沒有這個欄位 */
    val dividends: List<Dividend> = emptyList(),
    /** 分帳結清（見 Settle.kt），舊資料沒有這個欄位 */
    val settles: List<Settle> = emptyList(),
    /** 免除（別人不用還我、我不用還別人，見 Waive.kt），舊資料沒有這個欄位 */
    val waives: List<Waive> = emptyList(),
    /** 訂閱／固定扣款（見 Subs.kt），舊資料沒有這個欄位 */
    val subs: List<Sub> = emptyList(),
    /** 預購清單（見 Preorder.kt），舊資料沒有這個欄位 */
    val preorders: List<Preorder> = emptyList(),
    /** 外幣每天的歷史匯率（抓價時從 Yahoo 補抓的收盤匯率），投資成效的折線換台幣用；舊資料沒有這個欄位 */
    val rateHist: List<FxRate> = emptyList(),
    /** 刷卡通知要讀的 App 與對應的信用卡（見 CardNotiData.kt）；舊資料沒有這個欄位 */
    val notiApps: List<NotiApp> = emptyList(),
    /** 使用者自己的圖片（帳戶、分類圖示「pic:<id>」用）：id → 圖片；跟著備份。舊資料沒有這個欄位 */
    val pics: Map<String, UserPic> = emptyMap(),
    /** 刷卡通知自己教的範本（見 CardTpl.kt）；跟著備份。舊資料沒有這個欄位 */
    val notiTpls: List<NotiTpl> = emptyList(),
    /** 自組桌面小工具的排版（見 WidgetLayout.kt）；跟著備份。舊資料沒有這個欄位 */
    val widgetLayouts: List<WLayout> = emptyList(),
    /** 最近分期紀錄（見 InstLog.kt），留 30 天；跟著備份。舊資料沒有這個欄位 */
    val instLogs: List<InstLog> = emptyList(),
    /** 存錢目標（見 Goal.kt）；跟著備份。舊資料沒有這個欄位 */
    val goals: List<Goal> = emptyList(),
) {
    val catMap: Map<Long, Category> by lazy { categories.associateBy { it.id } }
    val accMap: Map<Long, Account> by lazy { accounts.associateBy { it.id } }
    val txnMap: Map<Long, Txn> by lazy { txns.associateBy { it.id } }
    /** 買賣一起記的那筆記錄 id → 買賣 */
    val tradeByTxn: Map<Long, Trade> by lazy { trades.filter { it.txnId != null }.associateBy { it.txnId!! } }
    /** 收現金股利時一起記的那筆收入 id → 股利 */
    val divByTxn: Map<Long, Dividend> by lazy { dividends.filter { it.txnId != null }.associateBy { it.txnId!! } }
    /** 有買賣記錄的投資帳戶 id → 現在的持股市值（台幣）；全部賣光是 0 */
    val stockValues: Map<Long, Long> by lazy {
        val pos = if (trades.isEmpty()) emptyList() else portfolio().positions
        trades.map { it.accountId }.distinct().associateWith { id -> pos.filter { it.accountId == id }.sumOf { p -> p.value } }
    }

    val currentBook: Book
        get() = books.firstOrNull { it.id == prefs.bookId } ?: books.first()

    /** 目前帳本的記錄（已依日期新到舊排序） */
    val bookTxns: List<Txn> by lazy {
        val bid = currentBook.id
        txns.filter { it.bookId == bid }
    }

    val visibleAccounts: List<Account>
        get() = accounts.filter { !it.hidden }.sortedBy { it.order }

    /**
     * 記一筆選帳戶時放在最上面的「常用帳戶」，手動與自動並用：
     * 1. 手動標了星號的帳戶（顯示中的）固定排最前面，照帳戶頁的順序；
     * 2. 名額（limit）還沒滿，就用自動統計的補滿：最近 [days] 天、目前帳本的使用次數多的優先，
     *    次數一樣看全部記錄的次數，再一樣照帳戶頁順序。
     * 統計時：餘額調整不算（不是真的在用），轉帳兩邊都算，分期付款同一組只算一次；沒用過的帳戶不列。
     * 星號帳戶超過 limit 時全部都列。
     */
    fun frequentAccounts(limit: Int = 3, today: LocalDate = LocalDate.now(), days: Int = 90): List<Account> {
        val since = today.toEpochDay() - days
        val bookId = currentBook.id
        val recent = HashMap<Long, Int>()
        val all = HashMap<Long, Int>()
        val seenInstallments = HashSet<Pair<Long, Long>>()
        for (t in txns) {
            if (t.adjust) continue
            val g = t.instGroup
            for (id in listOfNotNull(t.accountId, t.toAccountId)) {
                if (g != null && !seenInstallments.add(g to id)) continue
                all[id] = (all[id] ?: 0) + 1
                if (t.bookId == bookId && t.day >= since) recent[id] = (recent[id] ?: 0) + 1
            }
        }
        val starred = visibleAccounts.filter { it.favorite }
        val auto = visibleAccounts.filter { !it.favorite && (all[it.id] ?: 0) > 0 }
            .sortedWith(
                compareByDescending<Account> { recent[it.id] ?: 0 }
                    .thenByDescending { all[it.id] ?: 0 }
                    .thenBy { it.order }
            )
        return starred + auto.take((limit - starred.size).coerceAtLeast(0))
    }

    /** 記一筆預設的帳戶：選帳戶時最上面「常用帳戶」的第一個（打星號的優先，再來是最近用最多的），都沒有就第一個 */
    fun defaultAccount(choices: List<Account>): Long? =
        frequentAccounts(choices.size).firstOrNull { f -> choices.any { it.id == f.id } }?.id ?: choices.firstOrNull()?.id

    /**
     * 投資帳戶買賣預設的扣款帳戶：帳戶設定的（-1＝不連動，回傳 null）；沒設定就用常用帳戶裡第一個能用的
     * （信用卡、貸款不當預設），再沒有就第一個台幣帳戶。choices 是這次可以選的帳戶。
     */
    fun defaultPayAccount(invest: Account, choices: List<Account>): Long? {
        if (invest.payAccountId == -1L) return null
        choices.firstOrNull { it.id == invest.payAccountId }?.let { return it.id }
        val ok = choices.filter { it.type != AccountType.CARD && it.type != AccountType.LOAN }
        frequentAccounts(choices.size).firstOrNull { f -> ok.any { it.id == f.id } }?.let { return it.id }
        return ok.firstOrNull { !it.isForeign }?.id ?: choices.firstOrNull { !it.isForeign }?.id ?: choices.firstOrNull()?.id
    }

    fun topCategories(kind: TxType): List<Category> =
        categories.filter { it.kind == kind && it.parentId == null }.sortedBy { it.order }

    fun childrenOf(parentId: Long): List<Category> =
        categories.filter { it.parentId == parentId }.sortedBy { it.order }

    fun topOf(c: Category): Category = c.parentId?.let { catMap[it] } ?: c

    /** 各帳戶目前餘額（所有帳本合計）；有放現金的投資帳戶是現金，持股不在裡面（總值見 [worthOf]） */
    fun balances(): Map<Long, Long> {
        val m = HashMap<Long, Long>()
        for (a in accounts) m[a.id] = a.initial
        for (t in txns) {
            t.accountId?.let { id -> accMap[id]?.let { a -> m[id] = (m[id] ?: 0L) + flowIn(t, a) } }
            t.toAccountId?.let { id -> if (id != t.accountId) accMap[id]?.let { a -> m[id] = (m[id] ?: 0L) + flowIn(t, a) } }
            for (p in t.items.flatMap { it.pays }) p.accountId?.let { id -> accMap[id]?.let { a -> m[id] = (m[id] ?: 0L) + p.flowFor(a) } }
            for (p in t.debtItems.flatMap { it.pays }) p.accountId?.let { id -> accMap[id]?.let { a -> m[id] = (m[id] ?: 0L) - p.flowFor(a) } }
        }
        // 分帳結清實際收到／付出的錢
        for (s in settles) for (mv in s.moves) mv.accountId?.let { id -> if (id in m) m[id] = (m[id] ?: 0L) + if (mv.receive) mv.amount else -mv.amount }
        return m
    }

    /** 過去報銷過的對象名字，最常用的排前面 */
    fun reimbNames(): List<String> =
        txns.flatMap { t -> t.items.map { it.who.trim() } }.filter { it.isNotEmpty() }
            .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

    /**
     * 某個帳戶每一筆記錄「做完之後」的餘額（帳戶明細每一筆下面顯示）。
     * key：記錄是 "t<記錄 id>"；報銷收到的款是 "p<記錄 id>_<第幾筆收款>"（該筆記錄所有報銷對象的收款依序編號，從 0 開始）。
     * 先後順序：日期 → 時間（沒有時間的排最前面，報銷收款有時間就照時間排，沒有時間的排在當天最後）→ 輸入順序。
     * 同一次收款／還款（見 [payGroupKey]）的幾筆排在一起，位置是其中最後面的那一筆：明細裡合併成一列，下面的餘額才接得起來。
     * 最後一筆的餘額會等於 [balances] 算出的目前餘額。
     * 總值自動用持股市值算、沒放現金的投資帳戶沒有「餘額」，回傳空的；不算進現金的記錄也沒有。
     */
    fun runningBalances(accountId: Long): Map<String, Long> {
        val a = accMap[accountId] ?: return emptyMap()
        if (autoValued(a) && !a.holdCash) return emptyMap()
        class Ev(val key: String, val day: Long, val time: Int, val order: Long, val delta: Long, val group: String? = null)
        val ev = ArrayList<Ev>()
        val groupAt = HashMap<String, Long>()
        fun pay(key: String, group: String, day: Long, time: Int, order: Long, delta: Long) {
            groupAt[group] = maxOf(groupAt[group] ?: order, order)
            ev.add(Ev(key, day, if (time >= 0) time else 1440, order, delta, group))
        }
        for (t in txns) {
            if ((t.accountId == accountId || t.toAccountId == accountId) && countsIn(t, a)) {
                ev.add(Ev("t${t.id}", t.day, t.time, t.id * 1000, t.flowFor(a)))
            }
            t.items.flatMap { x -> x.pays.map { x.who to it } }.forEachIndexed { i, (who, p) ->
                if (p.accountId == accountId) pay("p${t.id}_$i", payGroupKey(t.bookId, who, false, p.day, p.time, accountId, p.offsetId), p.day, p.time, t.id * 1000 + 1 + i, p.flowFor(a))
            }
            // 欠款的還款接在報銷收款後面（編號從 500 起，兩邊不會撞）
            t.debtItems.flatMap { x -> x.pays.map { x.who to it } }.forEachIndexed { i, (who, p) ->
                if (p.accountId == accountId) pay("d${t.id}_$i", payGroupKey(t.bookId, who, true, p.day, p.time, accountId, p.offsetId), p.day, p.time, t.id * 1000 + 500 + i, -p.flowFor(a))
            }
        }
        // 分帳結清：沒有時間的算在當天最後，排在所有記錄後面（編號用結清的 id）
        for (s in settles) s.moves.forEachIndexed { k, mv ->
            if (mv.accountId == accountId) ev.add(Ev("s${s.id}_$k", s.day, if (s.time >= 0) s.time else 1440, s.id * 1000 + k, if (mv.receive) mv.amount else -mv.amount))
        }
        ev.sortWith(compareBy({ it.day }, { it.time }, { e -> e.group?.let { groupAt.getValue(it) } ?: e.order }, { it.order }))
        var bal = a.initial
        val out = HashMap<String, Long>()
        for (e in ev) {
            bal += e.delta
            out[e.key] = bal
        }
        return out
    }

    /**
     * 某個帳戶在某一天某個時間點（time：0～1439 分鐘）記完之後的餘額，先後順序和 [runningBalances] 一樣：
     * 同一天沒有時間的記錄算在最前面，報銷收款、欠款還款沒有時間的算在當天最後。
     */
    fun balanceAt(accountId: Long, day: Long, time: Int): Long {
        val a = accMap[accountId] ?: return 0L
        fun before(d: Long, t: Int) = d < day || (d == day && t <= time)
        var bal = a.initial
        for (t in txns) {
            if ((t.accountId == accountId || t.toAccountId == accountId) && before(t.day, t.time)) bal += flowIn(t, a)
            for (p in t.items.flatMap { it.pays }) if (p.accountId == accountId && before(p.day, if (p.time >= 0) p.time else 1440)) bal += p.flowFor(a)
            for (p in t.debtItems.flatMap { it.pays }) if (p.accountId == accountId && before(p.day, if (p.time >= 0) p.time else 1440)) bal -= p.flowFor(a)
        }
        for (s in settles) if (before(s.day, if (s.time >= 0) s.time else 1440)) bal += s.flowFor(accountId)
        return bal
    }

    fun allTags(): List<String> =
        txns.flatMap { it.tags }.groupingBy { it }.eachCount().entries
            .sortedByDescending { it.value }.map { it.key }
}

fun List<Txn>.inMonth(m: YearMonth): List<Txn> = filter { it.month == m }
fun List<Txn>.inYear(y: Int): List<Txn> = filter { it.date.year == y }
fun List<Txn>.expenseSum(): Long = sumOf { it.spent }
fun List<Txn>.incomeSum(): Long = filter { it.countsAsIncome }.sumOf { it.paid } + sumOf { it.reimbGain }
/** 統計用金額：支出扣掉報銷的部分，收入用實收；退款是負的支出 */
val Txn.statAmount: Long get() = if (adjust) 0L else if (type == TxType.EXPENSE || isRefund) spent else paid

/** 信用卡帳單週期 */
data class CardCycle(
    val lastStatement: LocalDate, // 上次結帳日
    val nextStatement: LocalDate, // 下次結帳日
    val lastDue: LocalDate?,      // 上期帳單的繳款日
)

/** 信用卡額度資訊：共用額度時，額度取「主卡」的，已用金額是共用的所有卡加總 */
data class LimitInfo(val limit: Long, val used: Long, val owner: Account, val members: List<Account>) {
    val available: Long get() = (limit - used).coerceAtLeast(0L)
    val shared: Boolean get() = members.size > 1
}

/** 這張卡的額度主卡：沒共用、主卡不存在／不是信用卡／主卡自己也在共用別人（避免互相指向）時，就是自己 */
fun AppData.limitOwner(a: Account): Account {
    if (a.type != AccountType.CARD || a.sharedLimitOf == 0L) return a
    val o = accMap[a.sharedLimitOf] ?: return a
    return if (o.id != a.id && o.type == AccountType.CARD && o.sharedLimitOf == 0L) o else a
}

/** 信用卡的額度資訊；沒有設定額度回傳 null。多張卡呼叫時把 balances() 傳進來，避免重複計算 */
fun AppData.limitInfo(a: Account, bal: Map<Long, Long> = balances()): LimitInfo? {
    if (a.type != AccountType.CARD) return null
    val owner = limitOwner(a)
    if (owner.creditLimit <= 0L) return null
    val members = accounts.filter { it.type == AccountType.CARD && limitOwner(it).id == owner.id }
    // 某張卡多繳（餘額為正）不能抵銷其他卡的已用
    val used = members.sumOf { (-(bal[it.id] ?: 0L)).coerceAtLeast(0L) }
    return LimitInfo(owner.creditLimit, used, owner, members)
}

private fun dayIn(m: YearMonth, d: Int): LocalDate = m.atDay(d.coerceIn(1, m.lengthOfMonth()))

fun cardCycle(a: Account, today: LocalDate): CardCycle? {
    if (a.statementDay !in 1..31) return null
    val ym = YearMonth.from(today)
    val thisMonth = dayIn(ym, a.statementDay)
    val last = if (today.isAfter(thisMonth)) thisMonth else dayIn(ym.minusMonths(1), a.statementDay)
    val next = dayIn(YearMonth.from(last).plusMonths(1), a.statementDay)
    val due = if (a.dueDay in 1..31) {
        val lm = YearMonth.from(last)
        if (a.dueDay > a.statementDay) dayIn(lm, a.dueDay) else dayIn(lm.plusMonths(1), a.dueDay)
    } else null
    return CardCycle(last, next, due)
}

/** 入帳月份的編碼：年×100＋月（202611）；讀不懂的回傳 null */
fun billMonthFromCode(code: Int): YearMonth? =
    if (code in 190001..999912 && code % 100 in 1..12) YearMonth.of(code / 100, code % 100) else null

fun billCode(m: YearMonth): Int = m.year * 100 + m.monthValue

/**
 * 依結帳日自動算：這天的消費算在哪個月的帳單。帳單用「結帳日所在的月份」稱呼（銀行寄來的「x 月帳單」），
 * 結帳日當天算這一期。例如每月 25 號結帳，10/25 以前的消費是 10 月帳單（9/26～10/25），10/26 起是 11 月帳單；
 * 每月 9 號結帳，9/9 結帳的 8/10～9/9 是 9 月帳單。
 */
fun autoBillMonth(statementDay: Int, date: LocalDate): YearMonth {
    val ym = YearMonth.from(date)
    return if (date.dayOfMonth <= statementDay.coerceIn(1, ym.lengthOfMonth())) ym else ym.plusMonths(1)
}

/** 某個月份的帳單涵蓋的期間：上個月結帳日的隔天 ～ 這個月結帳日（結帳日大於當月天數時用月底） */
fun billRange(statementDay: Int, month: YearMonth): Pair<LocalDate, LocalDate> {
    val prev = month.minusMonths(1)
    val end = month.atDay(statementDay.coerceIn(1, month.lengthOfMonth()))
    val start = prev.atDay(statementDay.coerceIn(1, prev.lengthOfMonth())).plusDays(1)
    return start to end
}

/**
 * 這筆在帳戶 a 的明細裡算在哪個月。有設結帳日的信用卡，明細是「一期一期」看的：消費算在它所屬的那一期帳單
 * （見 billMonthFor），從這張卡轉出的轉帳（例如儲值悠遊卡）也一樣可以改入帳月份；繳卡費（轉進這張卡）放在發生那天所在的那一期。其他帳戶一律是日期所在的月份；
 * 沒設結帳日的信用卡，手動指定了入帳月份的算在那個月（舊資料）。首頁的明細與統計仍然看消費日期。
 */
fun Txn.accountMonthFor(a: Account): YearMonth {
    if (a.type != AccountType.CARD) return month
    if (a.statementDay in 1..31) {
        return if (accountId == a.id) billMonthFor(a) ?: month else autoBillMonth(a.statementDay, date)
    }
    return if (accountId == a.id) billMonthFromCode(billMonth) ?: month else month
}

/** 這筆在信用卡 a 算進哪一期帳單：有手動設定的用手動的，沒有就依日期自動；卡沒設結帳日回傳 null */
fun Txn.billMonthFor(a: Account): YearMonth? {
    if (a.statementDay !in 1..31) return null
    val auto = autoBillMonth(a.statementDay, date)
    val manual = billMonthFromCode(billMonth)
    // 只能往後挪：消費不可能算進結帳日比它還早的帳單，這種（舊的）手動設定忽略
    return if (manual != null && manual >= auto) manual else auto
}

/** 這筆可以在信用卡 a 改入帳月份嗎：記在這張卡（設了結帳日）的支出／收入、從這張卡轉出的轉帳；繳卡費（轉進來的）和餘額調整不算 */
fun Txn.billMovable(a: Account): Boolean =
    a.type == AccountType.CARD && a.statementDay in 1..31 && accountId == a.id && !adjust

/**
 * 一次改好幾筆在信用卡 a 的入帳月份：target 是 null＝依消費日期自動；
 * 只能往後挪，target 比那筆自動算的月份早或一樣就回到自動。不能改的那幾筆不動。
 */
fun AppData.withBillMonths(a: Account, ids: Set<Long>, target: YearMonth?): AppData = copy(
    txns = txns.map { t ->
        if (t.id !in ids || !t.billMovable(a)) t
        else {
            val auto = autoBillMonth(a.statementDay, t.date)
            t.copy(billMonth = if (target != null && target > auto) billCode(target) else 0)
        }
    },
)

/** 某信用卡某一期帳單的刷卡金額（含手動指定入帳月份的）：消費、轉出算正的，退款（收入）算負的 */
fun AppData.cardBillSpending(a: Account, bill: YearMonth): Long {
    var sum = 0L
    for (t in txns) {
        if (t.accountId != a.id || t.billMonthFor(a) != bill) continue
        when (t.type) {
            TxType.EXPENSE -> sum += t.paid
            TxType.INCOME -> sum -= t.paid
            TxType.TRANSFER -> sum += t.amount + t.fee
        }
    }
    return sum
}

/** 某信用卡「比 bill 更晚」的帳單金額合計（手動指定入帳到之後幾期的）：同樣消費、轉出算正的，退款算負的 */
fun AppData.cardBillSpendingAfter(a: Account, bill: YearMonth): Long {
    var sum = 0L
    for (t in txns) {
        val m = if (t.accountId == a.id) t.billMonthFor(a) else null
        if (m == null || !m.isAfter(bill)) continue
        when (t.type) {
            TxType.EXPENSE -> sum += t.paid
            TxType.INCOME -> sum -= t.paid
            TxType.TRANSFER -> sum += t.amount + t.fee
        }
    }
    return sum
}

/** 某帳戶在一段期間的淨流出（刷卡消費 − 退款／繳款以外的流入不算） */
fun AppData.cardSpending(accId: Long, from: LocalDate, to: LocalDate): Long {
    val a = from.toEpochDay()
    val b = to.toEpochDay()
    var sum = 0L
    for (t in txns) {
        if (t.day < a || t.day > b) continue
        when (t.type) {
            TxType.EXPENSE -> if (t.accountId == accId) sum += t.paid
            TxType.INCOME -> if (t.accountId == accId) sum -= t.paid
            TxType.TRANSFER -> if (t.accountId == accId) sum += t.amount + t.fee
        }
    }
    return sum
}

/** 某帳戶在一段期間收到的轉入（例如繳卡費） */
fun AppData.transfersIn(accId: Long, from: LocalDate, to: LocalDate): Long {
    val a = from.toEpochDay()
    val b = to.toEpochDay()
    return txns.filter { it.type == TxType.TRANSFER && it.toAccountId == accId && it.day in a..b }.sumOf { it.amount }
}

fun List<Txn>.pendingReimb(): List<Txn> = filter { it.type == TxType.EXPENSE && it.reimb == 1 }

fun sortTxns(list: List<Txn>): List<Txn> =
    list.sortedWith(compareByDescending<Txn> { it.day }.thenByDescending { it.time }.thenByDescending { it.id })

/**
 * 這筆記錄讓帳戶 a 的餘額增減多少（用 a 自己的幣別：台幣帳戶是台幣、外幣帳戶是外幣最小單位）。
 * 外幣帳戶用 fxAmount（轉帳時手續費只算在台幣那一邊）；台幣帳戶用 amount／實付。
 */
fun Txn.flowFor(a: Account): Long {
    val fx = a.isForeign
    return when (type) {
        // 有欠款的支出，帳戶只扣自己付的那一份
        TxType.EXPENSE -> if (accountId == a.id) -(if (fx) fxAmount else if (debtItems.isNotEmpty()) debtSelf else paid) else 0L
        TxType.INCOME -> if (accountId == a.id) (if (fx) fxAmount else paid) else 0L
        TxType.TRANSFER ->
            (if (toAccountId == a.id) (if (fx) fxAmount else amount) else 0L) -
                (if (accountId == a.id) (if (fx) fxAmount else amount + fee) else 0L)
    }
}

/** 時間文字：570 → "09:30"；沒有時間（-1）回傳空字串 */
fun formatTime(min: Int): String = if (min < 0) "" else "%02d:%02d".format(min / 60, min % 60)

/** 讀「9:30」「09:30」「19:15:19」這類文字，回傳從 0 點算起的分鐘數；讀不懂回傳 -1 */
fun parseTime(s: String): Int {
    val p = s.trim().split(':')
    if (p.size < 2) return -1
    val h = p[0].trim().toIntOrNull() ?: return -1
    val m = p[1].trim().toIntOrNull() ?: return -1
    return if (h in 0..23 && m in 0..59) h * 60 + m else -1
}

private val moneyFmt: NumberFormat = NumberFormat.getIntegerInstance()

fun formatMoney(v: Long): String = formatMoneyAs(v, Money.hidden)

/** 金額蓋起來時顯示的數字 */
const val HIDDEN_DIGITS = "***"

/** hide＝蓋起來：只顯示 $***（連正負號都不顯示） */
fun formatMoneyAs(v: Long, hide: Boolean): String =
    if (hide) Money.twd + HIDDEN_DIGITS else (if (v < 0) "-" else "") + Money.twd + moneyFmt.format(kotlin.math.abs(v))

/** 桌面小工具用：跟著「桌面小工具也隱藏金額」，不管 App 裡的眼睛 */
fun widgetMoney(v: Long): String = formatMoneyAs(v, Money.widgetHidden)

/**
 * 分期每期多少（跟記出來的一樣：除不盡的尾數併入第 1 期，跟銀行一樣）：
 * 「第 1 期 $61、之後每期 $43」；除得盡就「每期 $1,000」。使用者 12/8：寫「每期約 $43」但第 1 期記了 $61
 */
fun instSplitText(total: Long, n: Int): String {
    if (n <= 1) return formatMoney(total)
    val base = total / n
    val first = total - base * (n - 1)
    return if (first == base) "每期 ${formatMoney(base)}" else "第 1 期 ${formatMoney(first)}、之後每期 ${formatMoney(base)}"
}

/**
 * 分期每一期的金額（零頭放第 1 期）。paid＝已經繳了幾期（使用者 12/8：已經繳了幾期的分期要能加進來，
 * 草圖 ci-out/loan_inst.png ①）：只回傳還沒繳的第 paid+1～n 期
 */
fun instAmounts(total: Long, n: Int, paid: Int = 0): List<Long> {
    if (n <= 1) return listOf(total)
    val base = total / n
    val first = total - base * (n - 1)
    return (paid.coerceIn(0, n - 1) until n).map { if (it == 0) first else base }
}

/** 已經繳了 paid 期：「第 6～12 期，每期 $1,000」；只剩一期「第 12 期 $1,000」 */
fun instPaidText(total: Long, n: Int, paid: Int): String {
    if (paid <= 0) return instSplitText(total, n)
    val p = paid.coerceIn(1, n - 1)
    val per = formatMoney(total / n)
    return if (p == n - 1) "第 $n 期 $per" else "第 ${p + 1}～$n 期，每期 $per"
}

/**
 * 台幣金額前面的符號：平常是「$」；資料裡有外幣帳戶或外幣計價的持股時改成「NT$」，
 * 才跟 US$、¥ 之類的外幣金額分得清楚（每次資料變動時由 MoneyViewModel 更新）。
 */
object Money {
    @Volatile
    var twd: String = "$"

    /** App 裡把金額蓋起來（首頁的眼睛）：由 MoneyApp 照設定和目前的頁面決定（記一筆畫面照常顯示），其他地方（通知、小工具）不管 */
    @Volatile
    var hidden: Boolean = false

    /** 桌面小工具也隱藏金額（開了解鎖、又打開這個開關） */
    @Volatile
    var widgetHidden: Boolean = false

    fun sync(d: AppData) {
        twd = if (d.accounts.any { it.isForeign } || d.trades.any { it.currency.isNotEmpty() } || d.txns.any { it.fxSpendAmount > 0L }) "NT$" else "$"
        widgetHidden = d.prefs.lockOn && d.prefs.lockWidgets
    }

    /** 要存進資料的文字（例如最近分期紀錄的說明）一律寫真的金額：暫時不蓋 */
    inline fun <T> shown(f: () -> T): T {
        val h = hidden
        hidden = false
        try {
            return f()
        } finally {
            hidden = h
        }
    }
}

/** 日曆格子用的短格式 */
fun formatShort(v: Long): String = if (Money.hidden) HIDDEN_DIGITS else when {
    v >= 100_000_000L -> String.format("%.1f億", v / 100_000_000.0)
    v >= 10_000L -> String.format("%.1f萬", v / 10_000.0)
    else -> moneyFmt.format(v)
}

fun parseTags(s: String): List<String> =
    s.split(' ', ',', '，', '#', '＃', '\n', '\t', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .take(10)

object Defaults {
    val emojis: List<String> = listOf(
        "🍜", "🍱", "🥪", "🍛", "🍰", "🧋", "☕", "🍺", "🍎", "🍿",
        "🚌", "🚇", "🚕", "⛽", "🅿️", "🚲", "✈️", "🏍️", "🚗", "🎫",
        "🛍️", "👕", "👟", "💄", "📱", "💻", "🎧", "📷", "🧻", "🧴",
        "🏠", "🔑", "💡", "📶", "🛋️", "🧺", "🎮", "🎬", "🎤", "🎨",
        "💊", "🏥", "🦷", "💪", "📚", "✏️", "🎓", "🎁", "💐", "🍻",
        "🐶", "🐱", "🐰", "👶", "💼", "🏆", "📈", "🧧", "💰", "🪙",
        "💳", "🏦", "💵", "👛", "📦", "🔧", "🧾", "❤️", "⭐", "🌈",
    )

    fun create(): AppData {
        var id = 1L
        fun nid(): Long = id++

        val book = Book(nid(), "我的帳本", "img:ui_ledger", 0L)
        val cash = Account(nid(), "現金", "img:acc_cash", AccountType.CASH, 0L, 0)
        val cats = ArrayList<Category>()

        fun parent(name: String, emoji: String, color: Int, kind: TxType, subs: List<Pair<String, String>>) {
            val order = cats.count { it.parentId == null && it.kind == kind }
            val p = Category(nid(), name, emoji, color, kind, null, order)
            cats.add(p)
            subs.forEachIndexed { i, s -> cats.add(Category(nid(), s.first, s.second, color, kind, p.id, i)) }
        }

        val e = TxType.EXPENSE
        parent("餐飲", "img:cat_food", 0, e, listOf("早餐" to "img:cat_breakfast", "午餐" to "img:cat_lunch", "晚餐" to "img:cat_dinner", "飲料" to "img:cat_drink", "點心" to "img:cat_snack"))
        parent("交通", "img:cat_transport", 2, e, listOf("大眾運輸" to "img:cat_metro", "計程車" to "img:cat_taxi", "加油" to "img:cat_fuel", "停車" to "img:cat_parking"))
        parent("購物", "img:cat_shopping", 3, e, listOf("衣物" to "img:cat_clothes", "3C" to "img:cat_3c", "美妝" to "img:cat_beauty"))
        parent("日用", "img:cat_daily", 1, e, emptyList())
        parent("居住", "img:cat_home", 5, e, listOf("房租" to "img:cat_rent", "水電" to "img:cat_utility", "網路" to "img:cat_internet"))
        parent("娛樂", "img:cat_game", 4, e, listOf("電影" to "img:cat_movie", "遊戲" to "img:cat_joystick", "旅遊" to "img:cat_travel"))
        parent("醫療", "img:cat_medical", 6, e, emptyList())
        parent("教育", "img:cat_education", 7, e, emptyList())
        parent("社交", "img:cat_social", 9, e, emptyList())
        parent("寵物", "img:cat_pet", 8, e, emptyList())
        parent("其他", "img:cat_other", 8, e, emptyList())

        val i = TxType.INCOME
        parent("薪水", "img:cat_salary", 5, i, emptyList())
        parent("獎金", "img:cat_bonus", 1, i, emptyList())
        parent("投資", "img:extra_gold", 2, i, emptyList())
        parent("兼職", "img:cat_parttime", 4, i, emptyList())
        parent("零用錢", "img:cat_redpacket", 6, i, emptyList())
        parent("其他", "img:cat_moneybag", 8, i, emptyList())

        return AppData(
            books = listOf(book),
            accounts = listOf(cash),
            categories = cats,
            txns = emptyList(),
            templates = emptyList(),
            prefs = Prefs(bookId = book.id),
            nextId = id + 100,
        )
    }
}
