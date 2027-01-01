package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 欠款分享成文字、對方匯入（使用者 12/23，見 DebtShare.kt） */
class DebtShareTest {
    private val bank = Account(10, "銀行", AccountType.BANK.emoji, AccountType.BANK, 50_000L, 1)
    private val usd = Account(12, "美元帳戶", AccountType.FOREIGN.emoji, AccountType.FOREIGN, 0L, 2, currency = "USD")
    private val jpy = Account(13, "日圓帳戶", AccountType.FOREIGN.emoji, AccountType.FOREIGN, 0L, 3, currency = "JPY")

    // 分類：餐飲（晚餐、早餐）、交通（計程車）、其他
    private val cats = listOf(
        Category(100, "餐飲", "🍜", 1, TxType.EXPENSE, null, 0),
        Category(101, "晚餐", "🍜", 1, TxType.EXPENSE, 100, 0),
        Category(102, "早餐", "🥪", 1, TxType.EXPENSE, 100, 1),
        Category(110, "交通", "🚕", 2, TxType.EXPENSE, null, 1),
        Category(111, "計程車", "🚕", 2, TxType.EXPENSE, 110, 0),
        Category(120, "其他", "📦", 3, TxType.EXPENSE, null, 2),
        Category(130, "薪水", "💰", 4, TxType.INCOME, null, 0),
    )

    private fun base(vararg txns: Txn): AppData {
        val b = Defaults.create()
        return b.copy(
            accounts = listOf(bank, usd, jpy), categories = cats,
            txns = txns.toList().map { it.copy(bookId = b.currentBook.id) }.sortedByDescending { it.id }, nextId = 1000,
        )
    }

    /** 我幫 who 付的（報銷）：從銀行扣 amount，who 要還 owe，已經還了 got */
    private fun claim(id: Long, amount: Long, day: Long, who: String, owe: Long, got: Long = 0L, cat: Long? = 101, note: String = "", shop: String = "", closed: Boolean = false) =
        Txn(id, 1L, TxType.EXPENSE, amount, cat, 10L, null, day, note, emptyList(), shop = shop)
            .withItems(listOf(ReimbItem(who, owe, if (got > 0L) listOf(ReimbPay(day + 1, 10L, got)) else emptyList(), closed)))

    /** 別人幫我付的（欠款） */
    private fun debt(id: Long, amount: Long, day: Long, who: String, cat: Long? = 102, note: String = "") =
        Txn(id, 1L, TxType.EXPENSE, amount, cat, null, null, day, note, emptyList(), debtItems = listOf(DebtItem(who, amount)))

    @Test
    fun shareItemsOnlyOpenOnesOfThatPersonOldestFirst() {
        val d = base(
            claim(1, 900, 20, "Amy", 450, note = "晚餐", shop = "鼎泰豐"),
            claim(2, 300, 21, "Amy", 300, got = 100, cat = null, note = "電影票"),
            claim(3, 500, 22, "Amy", 500, closed = true),                 // 結案了：不分享
            claim(4, 800, 19, "Ken", 400),                                 // 別人的：不分享
            debt(5, 200, 18, "Amy", note = "早午餐"),
            Txn(6, 1L, TxType.EXPENSE, 100, null, null, null, 17, "", emptyList(),
                debtItems = listOf(DebtItem("Amy", 100, pays = listOf(DebtPay(18, 10L, 100, units = 100)), done = true))), // 還清了
        )
        val items = d.shareItems("Amy", "abc")
        assertEquals(listOf("abc:5:0:1", "abc:1:0:0", "abc:2:0:0"), items.map { it.key })
        val dinner = items[1]
        assertEquals(0, dinner.dir)
        assertEquals(450L, dinner.amount)
        assertEquals("餐飲" to "晚餐", dinner.top to dinner.sub)
        assertEquals("鼎泰豐", dinner.shop)
        assertEquals(200L, items[2].amount)                                // 已經還了 100，剩 200
        assertEquals("" to "", items[2].top to items[2].sub)
        assertEquals(1, items[0].dir)
        // 只分享一邊
        assertEquals(listOf("abc:5:0:1"), d.shareItems("Amy", "abc", oweMe = false).map { it.key })
        assertEquals(2, d.shareItems(" Amy ", "abc", iOwe = false).size)
    }

    @Test
    fun foreignItemsKeepTheirCurrency() {
        // 美元帳戶付 US$30（約 $960），Amy 要還一半；欠 Ken ¥3,000（約 $650）
        val c = Txn(1, 1L, TxType.EXPENSE, 960, 101, 12L, null, 20, "", emptyList(), fxAmount = 3000)
            .withItems(listOf(ReimbItem("Amy", 480)))
        val dj = Txn(2, 1L, TxType.EXPENSE, 650, 101, null, null, 21, "", emptyList(), fxSpendAmount = 3000, fxSpendCur = "JPY",
            debtItems = listOf(DebtItem("Amy", 650, 3000)))
        val items = base(c, dj).shareItems("Amy", "x")
        assertEquals("USD", items[0].cur)
        assertEquals(1500L, items[0].units)                                // 一半的 US$30
        assertEquals(480L, items[0].amount)
        assertEquals("JPY", items[1].cur)
        assertEquals(3000L, items[1].units)
        assertEquals("US$15.00（約 \$480）", items[0].amountText())
    }

    @Test
    fun encodeAndParseRoundTrip() {
        val pack = SharePack(
            "小明", "Amy", 25, listOf(
                ShareItem("k1:1:0:0", 0, 20, "晚餐\n第二行", "鼎泰豐", "餐飲", "晚餐", 450),
                ShareItem("k1:2:0:1", 1, 21, "", "", "", "", 650, "JPY", 3000),
            )
        )
        val text = pack.text()
        assertEquals(pack, parseShare(text))
        // 只有代碼也讀得到
        assertEquals(pack, parseShare(SHARE_MARK + pack.encode()))
        // 代碼中間被通訊軟體斷行、前後有別的字
        val code = pack.encode()
        val broken = "轉傳：\n$SHARE_MARK${code.substring(0, 10)}\n${code.substring(10, 20)} ${code.substring(20)}\n（以上）"
        assertEquals(pack, parseShare(broken))
    }

    @Test
    fun parseRejectsGarbage() {
        assertNull(parseShare("今天晚餐 $450"))
        assertNull(parseShare(SHARE_MARK + "亂打的"))
        assertNull(parseShare(SHARE_MARK + "AAAA"))
        // 代碼被截掉一段
        val code = SharePack("a", "b", 1, listOf(ShareItem("k", 0, 1, "", "", "", "", 10))).encode()
        assertNull(parseShare(SHARE_MARK + code.dropLast(6)))
        // 沒有一筆是好的（金額 0、方向不對）就不算
        assertNull(parseShare(SharePack("a", "b", 1, listOf(ShareItem("k", 0, 1, "", "", "", "", 0))).text()))
        assertNull(parseShare(SharePack("a", "b", 1, listOf(ShareItem("k", 3, 1, "", "", "", "", 10))).text()))
    }

    @Test
    fun messageTextForPeople() {
        val pack = SharePack(
            "小明", "Amy", java.time.LocalDate.of(2026, 12, 23).toEpochDay(), listOf(
                ShareItem("a", 0, java.time.LocalDate.of(2026, 12, 20).toEpochDay(), "晚餐", "鼎泰豐", "餐飲", "晚餐", 450),
                ShareItem("b", 0, java.time.LocalDate.of(2026, 12, 21).toEpochDay(), "", "", "娛樂", "", 300),
                ShareItem("c", 1, java.time.LocalDate.of(2026, 12, 18).toEpochDay(), "早午餐", "", "餐飲", "早餐", 200),
            )
        )
        val t = pack.text()
        assertTrue(t, t.startsWith("【記帳本】小明 和 Amy 的帳（12/23）"))
        assertTrue(t, "Amy 欠 小明 2 筆，共 \$750：" in t)
        assertTrue(t, "・12/20 晚餐 鼎泰豐 \$450" in t)
        assertTrue(t, "・12/21 娛樂 \$300" in t)                        // 沒備註、沒店家：寫分類
        assertTrue(t, "小明 欠 Amy 1 筆，共 \$200：" in t)
        assertTrue(t, "相抵後 Amy 還欠 小明 \$550" in t)
        assertTrue(t, t.trimEnd().lines().last().startsWith(SHARE_MARK))
        // 只有一邊就沒有相抵那行
        assertFalse(SharePack("小明", "Amy", 1, pack.items.take(1)).text().contains("相抵"))
    }

    @Test
    fun categoryMatchedByName() {
        val d = base()
        assertEquals(101L, d.matchShareCat("餐飲", "晚餐"))
        assertEquals(111L, d.matchShareCat("交通工具", "計程車"))         // 大分類叫法不一樣：照子分類
        assertEquals(100L, d.matchShareCat("餐飲", "宵夜"))               // 沒有這個子分類：大分類
        assertEquals(120L, d.matchShareCat("娛樂", ""))                   // 都對不到：其他
        assertEquals(120L, d.matchShareCat("", ""))
        assertNull(d.copy(categories = cats.filter { it.id != 120L }).matchShareCat("娛樂", ""))
        assertEquals(120L, d.matchShareCat("薪水", ""))                   // 收入分類不算
    }

    @Test
    fun importedAndLooksRecorded() {
        val mine = debt(1, 450, 20, "小明")
        val got = Txn(2, 1L, TxType.EXPENSE, 200, null, 10L, null, 18, "", emptyList()).withItems(listOf(ReimbItem("小明", 200)))
        val d = base(mine, got, debt(3, 300, 21, "Ken").copy(shareKey = "k:9:0:0"))
        val a = ShareItem("k:1:0:0", 0, 21, "", "", "", "", 450)        // 差 1 天、同金額、同一個人
        assertTrue(d.shareLooksRecorded(a, "小明"))
        assertFalse(d.shareLooksRecorded(a, "Amy"))                       // 名字不一樣
        // 放寬（使用者 12/24）：日期差 3 天內、金額差 5% 或 $10 內（取大的）
        assertTrue(d.shareLooksRecorded(a.copy(day = 23), "小明"))        // 差 3 天
        assertFalse(d.shareLooksRecorded(a.copy(day = 24), "小明"))       // 差 4 天
        assertTrue(d.shareLooksRecorded(a.copy(amount = 451), "小明"))
        assertTrue(d.shareLooksRecorded(a.copy(amount = 430), "小明"))     // 差 $20，450 的 5% 是 $21
        assertFalse(d.shareLooksRecorded(a.copy(amount = 420), "小明"))    // 差 $30
        assertEquals(450L, d.shareRecordedLike(a.copy(amount = 451), "小明")?.amount)
        assertTrue(d.shareLooksRecorded(ShareItem("k:2:0:1", 1, 18, "", "", "", "", 200), "小明"))
        assertFalse(d.shareLooksRecorded(ShareItem("k:2:0:1", 0, 18, "", "", "", "", 200), "小明")) // 方向不一樣
        assertTrue(d.shareImported(ShareItem("k:9:0:0", 0, 1, "", "", "", "", 1)))
        assertFalse(d.shareImported(a))
    }

    @Test
    fun draftsMirrorTheOtherSide() {
        // 對方說我欠他：整筆欠款、不從帳戶扣
        val a = shareDraft(ShareItem("k", 0, 20, "晚餐", "鼎泰豐", "", "", 450), " 小明 ", 101, bank)
        assertEquals(TxType.EXPENSE, a.type)
        assertNull(a.accountId)
        assertEquals(listOf(DebtItem("小明", 450)), a.debtItems)
        assertEquals("鼎泰豐", a.shop)
        assertEquals(20L, a.day)
        assertTrue(a.reimbItems.isEmpty())
        // 外幣：記成外幣欠款
        val af = shareDraft(ShareItem("k", 0, 20, "", "", "", "", 650, "JPY", 3000), "小明", null, null)
        assertEquals(3000L, af.fxSpendAmount)
        assertEquals("JPY", af.fxSpendCur)
        // 對方說他欠我：我當時從銀行付、整筆報銷
        val b = shareDraft(ShareItem("k", 1, 18, "", "", "", "", 200), "小明", 102, bank)
        assertEquals(10L, b.accountId)
        assertEquals(listOf(ReimbItem("小明", 200)), b.reimbItems)
        assertTrue(b.debtItems.isEmpty())
        // 外幣：同幣別外幣帳戶付的記外幣；台幣帳戶付的是刷外幣（已請款）
        val bf = shareDraft(ShareItem("k", 1, 18, "", "", "", "", 650, "JPY", 3000), "小明", null, jpy)
        assertEquals(3000L, bf.fxAmount)
        assertEquals(0L, bf.fxSpendAmount)
        val bt = shareDraft(ShareItem("k", 1, 18, "", "", "", "", 650, "JPY", 3000), "小明", null, bank)
        assertEquals(0L, bt.fxAmount)
        assertEquals(3000L, bt.fxSpendAmount)
        assertEquals("JPY", bt.fxSpendCur)
        assertFalse(bt.fxPending)
    }

    @Test
    fun accountsForTheOtherDirection() {
        val d = base()
        val twd = ShareItem("k", 1, 1, "", "", "", "", 100)
        assertEquals(listOf(10L), d.shareAccounts(twd).map { it.id })                 // 台幣的帳不能用外幣帳戶
        val fx = twd.copy(cur = "JPY", units = 300)
        assertEquals(setOf(10L, 13L), d.shareAccounts(fx).map { it.id }.toSet())
        assertEquals(13L, d.shareDefaultAccount(fx))                                   // 先找同幣別的外幣帳戶
        assertEquals(10L, d.shareDefaultAccount(twd))
    }

    @Test
    fun newFieldsSurviveSaveAndOldDataReads() {
        val d = base(debt(1, 450, 20, "小明").copy(shareKey = "abc:1:0:0"))
            .let { it.copy(prefs = it.prefs.copy(myName = "Amy", shareId = "abc", shareAlias = mapOf("小明" to "Ming"), shareCode = setOf("Ken", "阿姨"))) }
        val back = Codec.decode(Codec.encode(d))
        assertEquals("abc:1:0:0", back.txns.first { it.id == 1L }.shareKey)
        assertEquals("Amy", back.prefs.myName)
        assertEquals("abc", back.prefs.shareId)
        assertEquals(mapOf("小明" to "Ming"), back.prefs.shareAlias)
        assertEquals(setOf("Ken", "阿姨"), back.prefs.shareCode)
        // 舊資料沒有這些欄位
        val old = Codec.decode(Codec.encode(base(debt(1, 450, 20, "小明"))))
        assertEquals("", old.txns.first().shareKey)
        assertEquals("", old.prefs.myName)
        assertEquals("", old.prefs.shareId)
        assertEquals(emptyMap<String, String>(), old.prefs.shareAlias)
        assertEquals(emptySet<String>(), old.prefs.shareCode)
        assertFalse(Codec.encode(base(debt(1, 450, 20, "小明"))).contains("shareAlias"))
        assertFalse(Codec.encode(base(debt(1, 450, 20, "小明"))).contains("shareKey"))
    }

    @Test
    fun textWithoutCodeIsJustTheList() {
        val pack = SharePack("小明", "Amy", java.time.LocalDate.of(2027, 1, 1).toEpochDay(), listOf(
            ShareItem("k1", 0, java.time.LocalDate.of(2026, 12, 20).toEpochDay(), "晚餐", "", "餐飲", "晚餐", 450),
            ShareItem("k2", 1, java.time.LocalDate.of(2026, 12, 30).toEpochDay(), "飲料", "", "餐飲", "", 120),
        ))
        val t = pack.text(code = false)
        assertEquals(
            "小明 和 Amy 的帳（1/1）\n\nAmy 欠 小明 1 筆，共 $450：\n・12/20 晚餐 $450\n\n小明 欠 Amy 1 筆，共 $120：\n・12/30 飲料 $120\n\n相抵後 Amy 還欠 小明 $330", t,
        )
        assertNull(parseShare(t))
        // 附代碼的：清單一模一樣，只是前面多【記帳本】、後面多說明和代碼
        assertTrue(pack.text().startsWith("【記帳本】$t\n\n有用記帳本的話"))
        assertNotNull(parseShare(pack.text()))
    }

    @Test
    fun shareIdLooksRandom() {
        val a = newShareId()
        assertEquals(8, a.length)
        assertNotNull(a)
        assertTrue(a != newShareId())
    }

    @Test
    fun peopleSuggestionsShareCharacters() {
        val people = listOf("小明", "明明", "阿華", "Ming", "Bob", "Mingo")
        // 沒打字：全部照原本順序
        assertEquals(people, sharePeopleMatch(people, ""))
        // 中文一個字一個字比，重複越多越前面；一模一樣的不列
        assertEquals(listOf("小明", "明明"), sharePeopleMatch(people, "小明明"))
        assertEquals(listOf("明明"), sharePeopleMatch(people, "小明"))
        assertEquals(listOf("阿華"), sharePeopleMatch(people, "阿美"))
        assertEquals(listOf("阿華"), sharePeopleMatch(people, "華"))
        // 英文照字串比、不分大小寫：ming → Mingo（Ming 跟打的一樣就不列）
        assertEquals(listOf("Mingo"), sharePeopleMatch(people, "ming"))
        assertEquals(listOf("Ming", "Mingo"), sharePeopleMatch(people, "min"))
        // 只有一個字母一樣的不算
        assertEquals(emptyList<String>(), sharePeopleMatch(people, "Amy"))
        // 新的名字：沒有一樣的字就沒有建議
        assertEquals(emptyList<String>(), sharePeopleMatch(people, "Carol"))
    }

    @Test
    fun swappedItemsFlipDirection() {
        // 匯入時選「我是分享的人」：欠我／我欠對調，代號不變（已匯入過照樣認得）
        val i = ShareItem("k", 0, 1, "", "", "", "", 10)
        val j = i.copy(dir = 1 - i.dir)
        assertEquals(1, j.dir)
        assertEquals("k", j.key)
    }

    @Test
    fun aliasRemembersWhoMessageNameIs() {
        // 匯入時把 Ming 記成 Mingo：之後 Ming 對到 Mingo，分享給 Mingo 時訊息裡寫 Ming（同一份）
        var al = emptyMap<String, String>().withAlias("Mingo", "Ming")
        assertEquals(mapOf("Mingo" to "Ming"), al)
        assertEquals("Mingo", al.aliasLocal("Ming"))
        assertEquals("Mingo", al.aliasLocal(" Ming "))
        assertNull(al.aliasLocal("Bob"))
        assertNull(al.aliasLocal(""))
        // 一個訊息名字只對到一個人：改記成 Bob，Mingo 就不再對到
        al = al.withAlias("Bob", "Ming")
        assertEquals(mapOf("Bob" to "Ming"), al)
        // 記成跟訊息一樣的名字：不用記，原本的對照也拿掉
        al = al.withAlias("Ming", "Ming")
        assertTrue(al.isEmpty())
        assertNull(al.aliasLocal("Ming"))
        // 同一個人換訊息名字：只留新的
        al = emptyMap<String, String>().withAlias("Mingo", "Ming").withAlias("Mingo", "明明")
        assertEquals(mapOf("Mingo" to "明明"), al)
        // 其他人的對照不受影響；沒填這邊的名字就不動
        al = al.withAlias("Amy", "Amy Lin")
        assertEquals(mapOf("Mingo" to "明明", "Amy" to "Amy Lin"), al)
        assertEquals(al, al.withAlias(" ", "X"))
    }

    @Test
    fun amountCloseRule() {
        assertTrue(shareAmountClose(105, 100, true))     // 小金額照 $10
        assertFalse(shareAmountClose(111, 100, true))
        assertTrue(shareAmountClose(1050, 1000, true))   // 大金額照 5%
        assertFalse(shareAmountClose(1051, 1000, true))
        assertTrue(shareAmountClose(1000, 1000, false))
        assertTrue(shareAmountClose(105, 100, false))    // 外幣只看 5%（沒有 $10）
        assertFalse(shareAmountClose(106, 100, false))
    }

    @Test
    fun looksRecordedSearchesAllBooksPreferringCurrent() {
        // 別本帳本記過的也算；兩本都有時挑目前帳本的
        val other = debt(5, 450, 20, "小明")
        val d0 = base(debt(6, 448, 21, "小明"))
        val d = d0.copy(txns = d0.txns + other.copy(bookId = 999L))
        val a = ShareItem("k:1:0:0", 0, 20, "", "", "", "", 450)
        assertEquals(6L, d.shareRecordedLike(a, "小明")?.t?.id)
        val onlyOther = d0.copy(txns = listOf(other.copy(bookId = 999L)))
        assertEquals(5L, onlyOther.shareRecordedLike(a, "小明")?.t?.id)
        assertNull(onlyOther.shareRecordedLike(a, " "))
    }
}
