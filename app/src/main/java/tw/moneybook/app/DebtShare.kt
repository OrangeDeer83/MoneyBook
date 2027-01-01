package tw.moneybook.app

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import org.json.JSONArray
import org.json.JSONObject

/*
 * 欠款分享（使用者 12/23，草圖 ci-out/debt_share.png）：把跟某一個人還沒結清的帳變成一段文字，用 LINE 等傳給對方；
 * 對方把那則訊息分享給記帳本（或在 App 裡貼上），就能一次記好，兩邊的「欠我／我欠」剛好相反。
 * 文字前面是人看得懂的清單，最後一行是給 App 讀的代碼（SHARE_MARK 後面接壓縮過的 JSON，Base64）。不連網、不上傳。
 * 只同步「有哪些帳」：之後還錢、收錢兩邊各自在自己的 App 記（使用者選的）。
 */

/** 文字裡給 App 讀的代碼從這裡開始 */
const val SHARE_MARK = "#MB1:"

/**
 * 分享出去的一筆帳（都是分享的人那邊還沒結清的）。
 * dir：0＝對方欠分享的人（分享者的報銷），匯入的人記成欠款；1＝分享的人欠對方（分享者的欠款），匯入的人記成報銷。
 */
data class ShareItem(
    /** 分享者的 shareId:那筆的 id:第幾項:方向；匯入的人用它認出同一筆 */
    val key: String,
    val dir: Int,
    val day: Long,
    val note: String,
    val shop: String,
    /** 分類名稱：大分類、子分類（沒有子分類是空白）；匯入的人照名稱對自己的分類 */
    val top: String,
    val sub: String,
    /** 還沒結清的台幣（外幣是約當台幣） */
    val amount: Long,
    /** 外幣：幣別碼、外幣最小單位；台幣是空白和 0 */
    val cur: String = "",
    val units: Long = 0L,
)

/** 一次分享：from 是分享的人（在對方那邊的名字）、to 是分享給誰（分享者這邊的叫法）、day 是分享的日期 */
data class SharePack(val from: String, val to: String, val day: Long, val items: List<ShareItem>)

/** 第一次分享時產生的代號：8 個英數字 */
fun newShareId(rnd: java.util.Random = java.security.SecureRandom()): String {
    val cs = "abcdefghijkmnpqrstuvwxyz23456789"
    return (1..8).map { cs[rnd.nextInt(cs.length)] }.joinToString("")
}

/**
 * 跟某一個人還沒結清的帳：oweMe＝他欠我的（報銷還沒收的）、iOwe＝我欠他的（欠款還沒還的），日期舊的在前。
 * 外幣：報銷是外幣帳戶付的照那筆的匯率換回外幣；欠款照欠的外幣。
 */
fun AppData.shareItems(who: String, shareId: String, oweMe: Boolean = true, iOwe: Boolean = true): List<ShareItem> {
    val name = who.trim()
    val out = ArrayList<ShareItem>()
    fun cats(t: Txn): Pair<String, String> {
        val c = t.categoryId?.let { catMap[it] } ?: return "" to ""
        val top = topOf(c)
        return if (top.id == c.id) c.name to "" else top.name to c.name
    }
    for (t in bookTxns) {
        if (t.type != TxType.EXPENSE) continue
        if (oweMe && t.reimb != 0) t.items.forEachIndexed { i, r ->
            if (r.who.trim() != name || r.closed || r.remaining <= 0L) return@forEachIndexed
            val cur = fxAccountOf(t)?.currency ?: ""
            val (top, sub) = cats(t)
            out.add(
                ShareItem(
                    "$shareId:${t.id}:$i:0", 0, t.day, t.note.trim(), t.shop.trim(), top, sub, r.remaining,
                    cur, if (cur.isNotEmpty()) t.twdToFxAt(r.remaining) else 0L,
                )
            )
        }
        if (iOwe) t.debtItems.forEachIndexed { i, it ->
            if (it.who.trim() != name || it.remainingUnits <= 0L) return@forEachIndexed
            val cur = t.debtCurrency
            val (top, sub) = cats(t)
            out.add(
                ShareItem(
                    "$shareId:${t.id}:$i:1", 1, t.day, t.note.trim(), t.shop.trim(), top, sub, it.remainingTwd,
                    cur, if (cur.isNotEmpty()) it.remainingUnits else 0L,
                )
            )
        }
    }
    return out.sortedWith(compareBy({ it.day }, { it.key }))
}

/** 這筆是什麼：備註第一行，沒有用店家，再沒有用分類 */
fun ShareItem.label(): String =
    note.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }
        ?: shop.ifEmpty { if (sub.isNotEmpty()) sub else top.ifEmpty { "未分類" } }

/** 金額文字（分享的文字不管 App 裡有沒有把金額蓋起來） */
private fun shareMoney(v: Long): String = formatMoneyAs(v, false)

fun ShareItem.amountText(): String =
    if (cur.isEmpty()) shareMoney(amount)
    else Currencies.of(cur).let { c -> c.symbol + fxNumber(units, c.decimals) } + "（約 ${shareMoney(amount)}）"

/** 一筆一行：・12/20 晚餐 鼎泰豐 $450（店家和備註不一樣時都寫） */
private fun ShareItem.line(): String {
    val d = LocalDate.ofEpochDay(day)
    val what = label().let { l -> if (shop.isNotEmpty() && shop != l) "$l $shop" else l }
    return "・${d.monthValue}/${d.dayOfMonth} $what ${amountText()}"
}

/**
 * 分享出去的整段文字：人看得懂的清單＋最後一行給 App 讀的代碼。
 * [code] 關掉（使用者 1/1：對方沒有用記帳本）就只有清單，不寫【記帳本】、怎麼匯入和代碼
 */
fun SharePack.text(code: Boolean = true): String {
    val sb = StringBuilder()
    val d = LocalDate.ofEpochDay(day)
    sb.append(if (code) "【記帳本】" else "").append("$from 和 $to 的帳（${d.monthValue}/${d.dayOfMonth}）\n")
    val a = items.filter { it.dir == 0 }
    val b = items.filter { it.dir == 1 }
    fun total(l: List<ShareItem>) = (if (l.any { it.cur.isNotEmpty() }) "約 " else "") + shareMoney(l.sumOf { it.amount })
    if (a.isNotEmpty()) {
        sb.append("\n$to 欠 $from ${a.size} 筆，共 ${total(a)}：\n")
        a.forEach { sb.append(it.line()).append('\n') }
    }
    if (b.isNotEmpty()) {
        sb.append("\n$from 欠 $to ${b.size} 筆，共 ${total(b)}：\n")
        b.forEach { sb.append(it.line()).append('\n') }
    }
    if (a.isNotEmpty() && b.isNotEmpty()) {
        val net = a.sumOf { it.amount } - b.sumOf { it.amount }
        val fx = items.any { it.cur.isNotEmpty() }
        sb.append("\n相抵後 ").append(
            when {
                net > 0L -> "$to 還欠 $from ${if (fx) "約 " else ""}${shareMoney(net)}"
                net < 0L -> "$from 還欠 $to ${if (fx) "約 " else ""}${shareMoney(-net)}"
                else -> "兩清"
            }
        ).append('\n')
    }
    if (!code) return sb.toString().trimEnd()
    sb.append("\n有用記帳本的話，長按這則訊息 → 分享 → 記帳本，就能一次記好。\n")
    sb.append(SHARE_MARK).append(encode())
    return sb.toString()
}

/** 給 App 讀的代碼：JSON（短的鍵）→ 壓縮 → Base64（網址安全、不補等號） */
fun SharePack.encode(): String {
    val arr = JSONArray()
    items.forEach { i ->
        arr.put(
            JSONObject().put("k", i.key).put("r", i.dir).put("d", i.day).put("a", i.amount)
                .apply {
                    if (i.note.isNotEmpty()) put("n", i.note)
                    if (i.shop.isNotEmpty()) put("s", i.shop)
                    if (i.top.isNotEmpty()) put("c", i.top)
                    if (i.sub.isNotEmpty()) put("b", i.sub)
                    if (i.cur.isNotEmpty()) put("y", i.cur).put("u", i.units)
                }
        )
    }
    val json = JSONObject().put("v", 1).put("f", from).put("t", to).put("d", day).put("i", arr).toString()
    val def = Deflater(Deflater.BEST_COMPRESSION)
    def.setInput(json.toByteArray(Charsets.UTF_8))
    def.finish()
    val out = ByteArrayOutputStream()
    val buf = ByteArray(1024)
    while (!def.finished()) out.write(buf, 0, def.deflate(buf))
    def.end()
    return Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
}

private fun isCodeChar(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '-' || c == '_'

/**
 * 從一段文字讀出分享的帳（整則訊息貼上、或只有代碼都可以）；讀不懂回傳 null。
 * 代碼中間被換行、空白切開也讀得到（有些通訊軟體會自動斷行）。
 */
fun parseShare(text: String): SharePack? {
    val at = text.lastIndexOf(SHARE_MARK)
    if (at < 0) return null
    val code = StringBuilder()
    for (c in text.substring(at + SHARE_MARK.length)) {
        if (isCodeChar(c)) code.append(c) else if (c.isWhitespace()) continue else break
    }
    return try {
        val bytes = Base64.getUrlDecoder().decode(code.toString())
        val inf = Inflater()
        inf.setInput(bytes)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(1024)
        while (!inf.finished()) {
            val n = inf.inflate(buf)
            if (n == 0 && (inf.needsInput() || inf.needsDictionary())) break
            out.write(buf, 0, n)
            if (out.size() > 2_000_000) return null
        }
        // 讀到最後的檢查碼才算完整：代碼被截掉一段（少了檢查碼）就不算
        val whole = inf.finished()
        inf.end()
        if (!whole) return null
        val o = JSONObject(out.toString(Charsets.UTF_8.name()))
        if (o.optInt("v", 0) != 1) return null
        val arr = o.optJSONArray("i") ?: return null
        val items = (0 until arr.length()).mapNotNull { n ->
            val j = arr.optJSONObject(n) ?: return@mapNotNull null
            val key = j.optString("k", "")
            val dir = j.optInt("r", -1)
            val amount = j.optLong("a", 0L)
            val cur = j.optString("y", "").trim().uppercase().takeIf { Currencies.validCode(it) } ?: ""
            val units = j.optLong("u", 0L)
            if (key.isBlank() || dir !in 0..1 || amount <= 0L) return@mapNotNull null
            ShareItem(
                key, dir, j.optLong("d", 0L), j.optString("n", ""), j.optString("s", ""),
                j.optString("c", ""), j.optString("b", ""), amount,
                if (cur.isNotEmpty() && units > 0L) cur else "", if (cur.isNotEmpty() && units > 0L) units else 0L,
            )
        }
        val from = o.optString("f", "").trim()
        if (items.isEmpty()) null else SharePack(from, o.optString("t", "").trim(), o.optLong("d", 0L), items)
    } catch (e: Exception) {
        null
    }
}

/**
 * 照分享的分類名稱對到自己的支出分類：大分類＋子分類都一樣 → 同名的子分類 → 同名的大分類 → 叫「其他」的大分類；
 * 都沒有回傳 null（未分類）
 */
fun AppData.matchShareCat(top: String, sub: String): Long? {
    val exp = categories.filter { it.kind == TxType.EXPENSE }
    val tops = exp.filter { it.parentId == null }
    if (sub.isNotEmpty()) {
        tops.firstOrNull { it.name == top }?.let { p -> exp.firstOrNull { it.parentId == p.id && it.name == sub }?.let { return it.id } }
        exp.firstOrNull { it.parentId != null && it.name == sub }?.let { return it.id }
    }
    if (top.isNotEmpty()) tops.firstOrNull { it.name == top }?.let { return it.id }
    return tops.firstOrNull { it.name == "其他" }?.id
}

/** 這一筆以前匯入過了（同一個代號） */
fun AppData.shareImported(i: ShareItem): Boolean = txns.any { it.shareKey == i.key }

/** 好像自己記過的那筆：t 是那筆記錄，amount 是記給那個人的金額（台幣） */
data class ShareSeen(val t: Txn, val amount: Long)

/** 金額差不多：差 5% 以內，台幣再放寬到差 $10 以內（取大的）；外幣只看 5%（使用者 12/24） */
internal fun shareAmountClose(a: Long, b: Long, twd: Boolean): Boolean {
    val diff = kotlin.math.abs(a - b)
    val pct = kotlin.math.abs(b) * 5 / 100
    return diff <= if (twd) maxOf(10L, pct) else pct
}

/**
 * 好像自己記過了：同一個人、金額差不多（外幣比外幣）、日期差 3 天內，所有帳本都找（使用者 12/24 放寬，原本同金額、1 天內、目前帳本）。
 * dir 0 要記成欠款：看有沒有欠他差不多這麼多的欠款；dir 1 要記成報銷：看有沒有他要還我差不多這麼多的報銷。
 * 好幾筆都像時挑最像的：目前帳本的優先，再來日期最近、金額最近
 */
fun AppData.shareRecordedLike(i: ShareItem, who: String): ShareSeen? {
    val name = who.trim()
    if (name.isEmpty()) return null
    val bid = currentBook.id
    val hits = txns.asSequence().filter { t -> t.type == TxType.EXPENSE && kotlin.math.abs(t.day - i.day) <= 3L }.mapNotNull { t ->
        when (i.dir) {
            0 -> t.debtItems.firstOrNull {
                it.who.trim() == name && (if (i.cur.isNotEmpty()) t.debtCurrency == i.cur && shareAmountClose(it.totalUnits, i.units, false) else shareAmountClose(it.amount, i.amount, true))
            }?.let { ShareSeen(t, it.amount) }
            else -> if (t.reimb == 0) null else t.items.firstOrNull { it.who.trim() == name && shareAmountClose(it.amount, i.amount, true) }?.let { ShareSeen(t, it.amount) }
        }
    }.toList()
    return hits.minWithOrNull(compareBy<ShareSeen>({ if (it.t.bookId == bid) 0 else 1 }, { kotlin.math.abs(it.t.day - i.day) }, { kotlin.math.abs(it.amount - i.amount) }))
}

fun AppData.shareLooksRecorded(i: ShareItem, who: String): Boolean = shareRecordedLike(i, who) != null

/**
 * 匯入一筆要記成什麼（都是支出，日期是對方那筆的日期，店家、備註照抄）：
 * - dir 0（我欠 who）：整筆欠款，不從帳戶扣；外幣照外幣記成外幣欠款
 * - dir 1（who 欠我，當時是我付的）：從 acc 付、整筆報銷；外幣用同幣別的外幣帳戶付就記外幣，台幣帳戶就是刷外幣（已請款，金額照對方換算的台幣）
 */
fun shareDraft(i: ShareItem, who: String, catId: Long?, acc: Account?): TxnDraft {
    val base = TxnDraft(
        type = TxType.EXPENSE, amount = i.amount, categoryId = catId, accountId = null, toAccountId = null,
        day = i.day, note = i.note, tags = emptyList(), installments = 1, shop = i.shop,
    )
    val name = who.trim()
    return if (i.dir == 0) {
        base.copy(
            fxSpendAmount = if (i.cur.isNotEmpty()) i.units else 0L, fxSpendCur = i.cur,
            debtItems = listOf(DebtItem(name, i.amount)),
        )
    } else {
        val fxAcc = acc != null && acc.isForeign && i.cur.isNotEmpty() && acc.currency == i.cur
        base.copy(
            accountId = acc?.id,
            fxAmount = if (fxAcc) i.units else 0L,
            fxSpendAmount = if (!fxAcc && i.cur.isNotEmpty() && acc?.isForeign != true) i.units else 0L,
            fxSpendCur = if (!fxAcc && i.cur.isNotEmpty() && acc?.isForeign != true) i.cur else "",
            reimbItems = listOf(ReimbItem(name, i.amount)),
        )
    }
}

/** 「他欠我」的帳（dir 1）可以選哪些帳戶付：台幣的帳只能台幣帳戶；外幣的帳可以台幣帳戶（刷外幣）或同幣別的外幣帳戶 */
fun AppData.shareAccounts(i: ShareItem): List<Account> = visibleAccounts.filter { !it.isForeign || (i.cur.isNotEmpty() && it.currency == i.cur) }

/** 預設的帳戶：外幣的帳先找同幣別的外幣帳戶，其他照記一筆的預設帳戶 */
fun AppData.shareDefaultAccount(i: ShareItem): Long? {
    val list = shareAccounts(i)
    if (i.cur.isNotEmpty()) list.firstOrNull { it.currency == i.cur }?.let { return it.id }
    return defaultAccount(list.filter { !it.isForeign }) ?: list.firstOrNull()?.id
}

/**
 * 匯入時「這是誰」下面的建議（使用者 12/24：一個欄位用填的，有重複的字就列在下面，打新的名字就是新的人）：
 * 英文照字串比（打的字是名字的一部分，或反過來），中文一個字一個字比；重複越多越前面，一樣多照原本的順序（用過越多次越前面）。
 * 沒打字列全部；跟打的一模一樣的不列（已經選了）
 */
fun sharePeopleMatch(people: List<String>, typed: String): List<String> {
    val t = typed.trim().lowercase()
    if (t.isEmpty()) return people
    val cjk = t.filter { it.code > 0x7F && !it.isWhitespace() }.toSet()
    return people.map { p ->
        val q = p.trim().lowercase()
        p to when {
            q == t -> -1
            q.contains(t) || t.contains(q) -> 100 + minOf(q.length, t.length)
            else -> q.toSet().count { it in cjk }
        }
    }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
}

/*
 * 對方名字的對照（使用者 12/24，草圖 ci-out/share_alias.png）：Prefs.shareAlias 是「這邊記的名字 → 訊息裡的名字」。
 * 分享時「對方叫什麼」、匯入時「訊息裡的名字要記成誰」共用這一份：匯入時把 Ming 記成 Mingo 一次，
 * 之後匯入 Ming 的帳直接填 Mingo，分享給 Mingo 時訊息裡也寫 Ming。
 */

/** 訊息裡叫 msgName 的人，這邊記成誰；沒記過回傳 null */
fun Map<String, String>.aliasLocal(msgName: String): String? {
    val m = msgName.trim()
    if (m.isEmpty()) return null
    return entries.firstOrNull { it.value == m }?.key
}

/**
 * 記住「這邊的 local ＝ 訊息裡的 msgName」。一個訊息名字只對到一個人：別人原本對到 msgName 的拿掉；
 * 兩個名字一樣就不用記（跟沒記一樣）
 */
fun Map<String, String>.withAlias(local: String, msgName: String): Map<String, String> {
    val l = local.trim()
    val m = msgName.trim()
    if (l.isEmpty()) return this
    val rest = filter { (k, v) -> k != l && v != m }
    return if (m.isEmpty() || m == l) rest else rest + (l to m)
}
