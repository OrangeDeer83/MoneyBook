package tw.moneybook.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/*
 * 最近分期紀錄（使用者 12/12：分期整組處理的「復原」只停 4 秒太短，想看完很多個月、去別的 App 查完再回來改回；
 * 草圖 ci-out/inst_history.png、ci-out/inst_history2.png）
 *
 * 記：整組重新編輯、提前結清、不用付了、整組刪除、只刪某一期、在修改頁改某一期，改回去也記一筆。留 30 天、存在資料裡。
 * 每筆存「那次改之前的樣子」（整組的存整組、單期的存那一期）。
 * - 改回整組的那次：整組回到那時候，那次之後的紀錄一起回去（變灰，旁邊寫被哪一筆改回蓋掉）
 * - 改回單期的那次：只改回那一期（那期後來又改的也一起回去）；那期之後被整組處理過就不能單獨改回
 * - 蓋掉它的那筆被取消了，就恢復能按（照順序重播算出來，見 instLogStates）
 * - 同一期同一天、中間沒被整組處理打斷，併成一筆（改回去回到那天第一次改之前）
 * - 復原一筆「改回」：之後沒再動過這組 → 那筆直接拿掉、不另外記；之後又動過 → 另外記一筆「取消改回」
 */

const val INST_REGROUP = 1
const val INST_SETTLE = 2
const val INST_DROP = 3
const val INST_DEL_GROUP = 4
const val INST_DEL_ONE = 5
const val INST_EDIT_ONE = 6
const val INST_RESTORE = 7

/** 紀錄留 30 天 */
const val INST_LOG_KEEP_MS = 30L * 24 * 60 * 60 * 1000

data class InstLog(
    val id: Long,
    /** 哪一組分期（整組重新編輯也保留同一個分組 id） */
    val group: Long,
    /** 什麼時候（毫秒） */
    val at: Long,
    val kind: Int,
    /** 分期的名字（分類，沒有分類用備註），整組刪掉以後也看得到 */
    val name: String,
    /** 「整組重新編輯」「改了第 8 期（3 次）」「改回 12/12 整組重新編輯前」 */
    val title: String,
    /** 下面的說明（改了哪些欄位、之前之後幾期） */
    val lines: List<String> = emptyList(),
    /** 單期的紀錄：那一期的記錄 id；0＝整組的 */
    val txnId: Long = 0L,
    /** 改之前的樣子：整組的是整組全部，單期的是那一期（本來沒有那一期就是空的） */
    val before: List<Txn> = emptyList(),
    /** 改回的紀錄：改回的是哪一筆紀錄 */
    val target: Long = 0L,
    /** 同一期同一天改了幾次（併成一筆） */
    val count: Int = 1,
) {
    val whole: Boolean get() = txnId == 0L
}

/** 一筆紀錄現在的狀態：active＝效果還在（沒被後來的改回蓋掉）；canRestore＝可以按「改回去」；grey＝灰字說明 */
data class InstLogState(val active: Boolean, val canRestore: Boolean, val grey: String?, val later: List<InstLog>)

object InstLogCodec {
    fun toJson(list: List<InstLog>): JSONArray = JSONArray().apply {
        list.forEach { e ->
            put(
                JSONObject().put("id", e.id).put("group", e.group).put("at", e.at).put("kind", e.kind)
                    .put("name", e.name).put("title", e.title).put("lines", JSONArray(e.lines))
                    .put("txnId", e.txnId).put("target", e.target).put("count", e.count)
                    .put("before", JSONArray().apply { e.before.forEach { put(Codec.txnToJson(it)) } })
            )
        }
    }

    fun fromJson(a: JSONArray?): List<InstLog> {
        if (a == null) return emptyList()
        val out = ArrayList<InstLog>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            try {
                val lines = o.optJSONArray("lines")?.let { l -> (0 until l.length()).map { l.optString(it, "") } } ?: emptyList()
                val before = o.optJSONArray("before")?.let { b -> (0 until b.length()).mapNotNull { b.optJSONObject(it)?.let { t -> Codec.txnFromJson(t) } } } ?: emptyList()
                out.add(
                    InstLog(
                        id = o.getLong("id"), group = o.getLong("group"), at = o.optLong("at", 0L), kind = o.optInt("kind", 0),
                        name = o.optString("name", "分期"), title = o.optString("title", ""), lines = lines,
                        txnId = o.optLong("txnId", 0L), before = before, target = o.optLong("target", 0L), count = o.optInt("count", 1),
                    )
                )
            } catch (_: Exception) {
                // 壞掉的紀錄跳過，不影響讀檔
            }
        }
        return out
    }
}

/** 毫秒 → 手機時區的那一天 */
fun instLogDay(ms: Long): Long = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

private fun mdOfDay(day: Long): String = LocalDate.ofEpochDay(day).let { "${it.monthValue}/${it.dayOfMonth}" }

/** 紀錄的日期「12/12」 */
fun instLogMd(ms: Long): String = mdOfDay(instLogDay(ms))

/** 分期的名字（提示、紀錄用）：分類名稱，沒有分類用備註 */
fun AppData.instName(t: Txn): String = t.categoryId?.let { catMap[it]?.name } ?: t.note.trim().ifEmpty { "分期" }

/** 「第 9 期」；提前結清的那筆「第 9～12 期」 */
fun Txn.instPeriod(): String = if (instTo > instIndex) "第 $instIndex～$instTo 期" else "第 $instIndex 期"

/** 「第 9 期 1/11 $617」 */
fun Txn.instBrief(): String = "${instPeriod()} ${mdOfDay(day)} ${formatMoney(amount)}"

/** 這組的樣子摘要：「12 期已繳 5，共 7 筆」；一筆都沒有是「整組刪掉」 */
fun instSummary(list: List<Txn>): String {
    if (list.isEmpty()) return "整組刪掉"
    val n = list.maxOf { it.instTotal }
    val first = list.minOf { it.instIndex }
    return "$n 期" + (if (first > 1) "已繳 ${first - 1}" else "") + "，共 ${list.size} 筆"
}

/** 同一期改了哪些欄位：金額寫前後，其他只寫欄位名（使用者 12/12）；沒改到回傳空字串 */
fun instEditDiff(a: Txn, b: Txn): String {
    val out = ArrayList<String>()
    if (a.amount != b.amount) out.add("金額 ${formatMoney(a.amount)} → ${formatMoney(b.amount)}")
    if (a.day != b.day) out.add("日期")
    if (a.time != b.time) out.add("時間")
    if (a.type != b.type) out.add("類型")
    if (a.categoryId != b.categoryId) out.add("分類")
    if (a.accountId != b.accountId || a.toAccountId != b.toAccountId) out.add("帳戶")
    if (a.note != b.note) out.add("備註")
    if (a.shop != b.shop || a.bankShop != b.bankShop) out.add("店家")
    if (a.tags != b.tags) out.add("標籤")
    if (a.fee != b.fee) out.add("手續費")
    if (a.discount != b.discount) out.add("優惠")
    if (a.billMonth != b.billMonth) out.add("入帳月份")
    if (a.budgetOut != b.budgetOut) out.add("算不算預算")
    if (a.reimbItems != b.reimbItems || a.debtItems != b.debtItems || a.debtSelf != b.debtSelf) out.add("報銷、欠款")
    if (a.fxSpendAmount != b.fxSpendAmount || a.fxSpendCur != b.fxSpendCur || a.fxPending != b.fxPending || a.fxAmount != b.fxAmount) out.add("外幣")
    if (a.est != b.est) out.add("預估")
    if (out.isEmpty() && a != b) out.add("其他")
    return out.joinToString("、")
}

/** 加一筆紀錄（id 用 nextId、時間用 now），順便丟掉超過 30 天的 */
fun AppData.withInstLog(e: InstLog, now: Long): AppData = copy(
    instLogs = instLogs.filter { now - it.at < INST_LOG_KEEP_MS } + e.copy(id = nextId, at = now),
    nextId = nextId + 1,
)

/**
 * 在修改頁改了分期的某一期（old → new）：記一筆「改了第 N 期」。
 * 同一期同一天、中間沒被整組處理打斷（這期最近一筆紀錄就是那天改的）就併成一筆，改回去回到那天第一次改之前；
 * 併起來等於沒改（又改回原樣）就拿掉那筆
 */
fun AppData.withInstEdit(old: Txn, new: Txn, now: Long): AppData { return Money.shown<AppData> {
    val g = old.instGroup ?: return this
    if (old == new) return this
    val title = { n: Int -> "改了${old.instPeriod()}" + if (n > 1) "（$n 次）" else "" }
    val last = instLogs.lastOrNull { it.group == g && (it.whole || it.txnId == old.id) }
    if (last != null && last.kind == INST_EDIT_ONE && last.txnId == old.id && instLogDay(last.at) == instLogDay(now) && now - last.at < INST_LOG_KEEP_MS) {
        val first = last.before.firstOrNull() ?: old
        val diff = instEditDiff(first, new)
        val rest = instLogs.filter { it.id != last.id }
        if (diff.isEmpty()) return copy(instLogs = rest)
        val n = last.count + 1
        return copy(instLogs = rest.filter { now - it.at < INST_LOG_KEEP_MS } + last.copy(at = now, count = n, title = title(n), lines = listOf(diff)))
    }
    return withInstLog(InstLog(0L, g, now, INST_EDIT_ONE, instName(old), title(1), listOf(instEditDiff(old, new)), txnId = old.id, before = listOf(old)), now)
} }

/**
 * 一組的紀錄（照記的順序）重播一次，算出每筆現在的狀態：
 * 「改回」整組的那次 → 回到那次之前的狀態（那時候有效的紀錄），中間的都被蓋掉；
 * 「改回」單期的那次 → 那筆和之後同一期的紀錄被蓋掉。
 * 被蓋掉的灰字寫是哪一筆蓋掉的；單期的那期之後被整組換掉了就不能單獨改回
 */
fun instLogStates(logs: List<InstLog>): Map<Long, InstLogState> {
    val active = LinkedHashSet<Long>()
    val snap = HashMap<Long, Set<Long>>()
    val coveredBy = HashMap<Long, InstLog>()
    for ((i, e) in logs.withIndex()) {
        snap[e.id] = active.toSet()
        if (e.kind == INST_RESTORE) {
            val ti = logs.indexOfFirst { it.id == e.target }.takeIf { it in 0 until i }
            val t = ti?.let { logs[it] }
            if (t == null || t.whole) {
                // 回到那次之前：那時候有效的才有效（太舊被丟掉了就當作前面都沒了）
                val keep = t?.let { snap[it.id] } ?: emptySet()
                for (id in active.toList()) if (id !in keep) { active.remove(id); coveredBy[id] = e }
                for (id in keep) if (active.add(id)) coveredBy.remove(id)
            } else {
                for (x in logs.subList(ti ?: 0, i)) if (x.id in active && (x.id == t.id || (!x.whole && x.txnId == t.txnId))) {
                    active.remove(x.id); coveredBy[x.id] = e
                }
            }
        }
        active.add(e.id)
    }
    return logs.withIndex().associate { (i, e) ->
        val on = e.id in active
        val after = logs.drop(i + 1).filter { it.id in active }
        // 單期的：之後有真的整組換掉的（重新編輯、結清、不用付了、整組刪除）就不能單獨改回；
        // 整組的「改回」不算：它回到的那個時候，這筆還有效、那一期也還在
        val blocked = !e.whole && after.any { it.whole && it.kind != INST_RESTORE }
        val later = if (e.whole) after else after.filter { it.txnId == e.txnId }
        e.id to InstLogState(
            active = on,
            canRestore = on && !blocked,
            grey = when {
                !on -> "已經" + (coveredBy[e.id]?.title ?: "改回去了")
                blocked -> "這組之後整組處理過，要改回整組的那次"
                else -> null
            },
            later = if (on) later else emptyList(),
        )
    }
}

/** 這組（照記的順序）的紀錄 */
fun AppData.instLogsOf(group: Long): List<InstLog> = instLogs.filter { it.group == group }

/** 這筆紀錄管的那些記錄現在的樣子：整組的是整組，單期的是那一期 */
fun AppData.instScope(e: InstLog): List<Txn> = if (e.whole) instGroupTxns(e.group) else txns.filter { it.id == e.txnId }

/** 把這筆紀錄管的記錄換回 e.before */
fun AppData.applyInstScope(e: InstLog): AppData = copy(
    txns = sortTxns((if (e.whole) txns.filter { it.instGroup != e.group } else txns.filter { it.id != e.txnId }) + e.before),
)

/** 改回 e 之後那筆「改回」的標題：改回「改回…」就是「取消改回…」，改回「取消改回…」又變回「改回…」 */
fun instRestoreTitle(e: InstLog): String = when {
    e.kind != INST_RESTORE -> "改回 ${instLogMd(e.at)} ${e.title}前"
    e.title.startsWith("取消") -> e.title.removePrefix("取消")
    else -> "取消" + e.title
}

/** 改回 e 之後會變成怎樣（確認視窗、紀錄的說明） */
fun instRestoreLine(cur: List<Txn>, to: List<Txn>, whole: Boolean): String {
    if (whole) return "${instSummary(cur)} → ${instSummary(to)}"
    val a = cur.firstOrNull()
    val b = to.firstOrNull()
    return when {
        a == null && b == null -> "沒有變化"
        a == null -> "補回${b!!.instBrief()}"
        b == null -> "刪掉${a.instBrief()}"
        else -> "${b.instPeriod()} " + instEditDiff(a, b).ifEmpty { "沒有變化" }
    }
}

/** e 是這組最後一筆紀錄、而且是「改回」：取消它就直接拿掉、不另外記（使用者 12/12） */
fun AppData.isLastRestore(e: InstLog): Boolean = e.kind == INST_RESTORE && instLogs.lastOrNull { it.group == e.group }?.id == e.id

/** 拿掉 e 這筆紀錄，記錄回到 e 之前 */
fun AppData.dropInstLog(e: InstLog): AppData = applyInstScope(e).copy(instLogs = instLogs.filter { it.id != e.id })

/** 改回 e 之前，另外記一筆「改回」；不能改回回傳 null */
fun AppData.restoreInstLog(e: InstLog, now: Long): AppData? { return Money.shown<AppData?> {
    val st = instLogStates(instLogsOf(e.group))[e.id] ?: return null
    if (!st.canRestore) return null
    val cur = instScope(e)
    val x = InstLog(
        0L, e.group, now, INST_RESTORE, cur.firstOrNull()?.let { instName(it) } ?: e.name, instRestoreTitle(e),
        listOf(instRestoreLine(cur, e.before, e.whole)), txnId = e.txnId, before = cur, target = e.id,
    )
    return applyInstScope(e).withInstLog(x, now)
} }

/** 最近分期紀錄那頁：一組一列，照最近一次排（新的在上面） */
fun AppData.instLogGroups(now: Long): List<List<InstLog>> =
    instLogs.filter { now - it.at < INST_LOG_KEEP_MS }.groupBy { it.group }.values.sortedByDescending { l -> l.maxOf { it.at } }
