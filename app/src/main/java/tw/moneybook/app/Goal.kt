package tw.moneybook.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.Period

/*
 * 存錢目標（使用者 12/12，草圖 ci-out/goal_plan.png、ci-out/goal_account.png）：
 * 例如「日本旅遊 $60,000，2027/4/1 前」。按「存進去」選一個帳戶和金額——錢還留在那個帳戶裡，只是標記
 * 「這部分是存給目標的」（使用者選甲），所以帳戶餘額、總資產、明細都不變；帳戶頁多寫「其中存錢目標 $X・可以自由用 $Y」。
 * 「拿出來」＝取消一部分標記。封存的目標不再佔帳戶的錢（例如旅行去完了）。
 */

/** 存進去（amount > 0）或拿出來（amount < 0）的一筆；錢一直在 accountId 那個帳戶裡 */
data class GoalMove(val id: Long, val day: Long, val accountId: Long, val amount: Long)

data class Goal(
    val id: Long,
    val name: String,
    val emoji: String = GOAL_DEFAULT_ICON,
    /** 圖示底色、進度條的顏色（CatColors 的第幾個） */
    val color: Int = 2,
    val target: Long,
    /** 期限（epoch day）；null＝沒有期限 */
    val deadline: Long? = null,
    val moves: List<GoalMove> = emptyList(),
    /** 封存：不再佔帳戶的錢，清單收到最下面 */
    val archived: Boolean = false,
    val createdDay: Long = 0L,
) {
    val saved: Long get() = moves.sumOf { it.amount }
    val left: Long get() = (target - saved).coerceAtLeast(0L)
    val reached: Boolean get() = target > 0L && saved >= target
    val frac: Float get() = if (target <= 0L) 0f else (saved.toFloat() / target).coerceIn(0f, 1f)

    /** 存在這個帳戶的（存進去減掉拿出來） */
    fun savedIn(accountId: Long): Long = moves.filter { it.accountId == accountId }.sumOf { it.amount }

    /** 存了錢的帳戶 → 金額（拿光的不列） */
    fun byAccount(): Map<Long, Long> = moves.groupBy { it.accountId }.mapValues { (_, l) -> l.sumOf { it.amount } }.filterValues { it > 0L }
}

const val GOAL_DEFAULT_ICON = "img:ui_savings"

/** 可以存錢的帳戶：現金、銀行、電子票證、電子支付、其他（台幣）；信用卡、貸款、外幣、投資不行 */
fun goalAccountOk(a: Account): Boolean =
    !a.isForeign && a.type in setOf(AccountType.CASH, AccountType.BANK, AccountType.ECARD, AccountType.EPAY, AccountType.OTHER)

/** 這個帳戶被存錢目標（沒封存的）標記了多少 */
fun AppData.goalHeld(accountId: Long): Long = goals.filter { !it.archived }.sumOf { it.savedIn(accountId) }.coerceAtLeast(0L)

/** 每個帳戶被標記了多少（沒有的不列） */
fun AppData.goalHeldAll(): Map<Long, Long> {
    val m = HashMap<Long, Long>()
    goals.filter { !it.archived }.forEach { g -> g.byAccount().forEach { (a, v) -> m[a] = (m[a] ?: 0L) + v } }
    return m.filterValues { it > 0L }
}

/** 帳戶頁的小字：其中存錢目標多少、可以自由用多少；帳戶的錢比標記的少就寫紅字（over＝true）。沒有標記回傳 null */
data class GoalHeldLine(val held: Long, val free: Long, val over: Boolean) {
    val text: String
        get() = if (over) "存錢目標標了 ${formatMoney(held)}，帳戶只剩 ${formatMoney(held + free)}"
        else "其中存錢目標 ${formatMoney(held)}・可以自由用 ${formatMoney(free)}"
}

fun AppData.goalHeldLine(accountId: Long, balance: Long): GoalHeldLine? {
    val h = goalHeld(accountId)
    if (h <= 0L) return null
    return GoalHeldLine(h, balance - h, balance < h)
}

/** 還剩幾個月到期限（不滿一個月也算一個月）；已經到了或過了是 0 */
fun goalMonthsLeft(today: Long, deadline: Long): Int {
    if (deadline <= today) return 0
    val p = Period.between(LocalDate.ofEpochDay(today), LocalDate.ofEpochDay(deadline))
    return (p.toTotalMonths() + if (p.days > 0) 1 else 0).toInt().coerceAtLeast(1)
}

/** 有期限、還沒達成：每個月要存多少才來得及（無條件進位）；過了期限就是剩下的全部 */
fun Goal.perMonth(today: Long): Long? {
    val dl = deadline ?: return null
    if (reached || left <= 0L) return null
    val m = goalMonthsLeft(today, dl)
    if (m <= 0) return left
    return (left + m - 1) / m
}

/** 目標的一句話：達成了、還差多少（每月要存多少／過了期限）、沒有期限 */
fun Goal.statusText(today: Long): String = when {
    reached -> "達成了！"
    deadline == null -> "還差 ${formatMoney(left)}・沒有期限，慢慢來"
    deadline!! < today -> "還差 ${formatMoney(left)}・已經過了期限"
    else -> {
        val m = goalMonthsLeft(today, deadline!!)
        "還有 $m 個月，每月要存 ${formatMoney(perMonth(today) ?: 0L)}"
    }
}

/** 照清單的順序：進行中的照新增順序，達成的排後面，封存的另外列 */
fun List<Goal>.sortedForList(): List<Goal> = sortedWith(compareBy({ it.archived }, { it.reached }, { it.id }))

/** 存進去最多可以存多少：帳戶餘額扣掉已經被標記的（不會是負的） */
fun AppData.goalFree(accountId: Long, balance: Long = balances()[accountId] ?: 0L): Long =
    (balance - goalHeld(accountId)).coerceAtLeast(0L)

/** 存進去；找不到目標、金額不對回傳 null */
fun AppData.withGoalSaved(goalId: Long, accountId: Long, amount: Long, day: Long): AppData? {
    if (amount <= 0L) return null
    val g = goals.firstOrNull { it.id == goalId } ?: return null
    val m = GoalMove(nextId, day, accountId, amount)
    return copy(goals = goals.map { if (it.id == g.id) it.copy(moves = it.moves + m) else it }, nextId = nextId + 1)
}

/** 拿出來（最多拿這個帳戶存在目標裡的）；找不到、金額不對回傳 null */
fun AppData.withGoalTaken(goalId: Long, accountId: Long, amount: Long, day: Long): AppData? {
    if (amount <= 0L) return null
    val g = goals.firstOrNull { it.id == goalId } ?: return null
    if (amount > g.savedIn(accountId)) return null
    val m = GoalMove(nextId, day, accountId, -amount)
    return copy(goals = goals.map { if (it.id == g.id) it.copy(moves = it.moves + m) else it }, nextId = nextId + 1)
}

/** 刪掉一筆存進去／拿出來的紀錄 */
fun AppData.withGoalMoveRemoved(goalId: Long, moveId: Long): AppData =
    copy(goals = goals.map { if (it.id == goalId) it.copy(moves = it.moves.filter { m -> m.id != moveId }) else it })

/** 帳戶刪掉時，那個帳戶的紀錄也拿掉（不然標記會掛在不存在的帳戶上） */
fun AppData.withGoalAccountGone(accountId: Long): AppData =
    if (goals.none { g -> g.moves.any { it.accountId == accountId } }) this
    else copy(goals = goals.map { g -> g.copy(moves = g.moves.filter { it.accountId != accountId }) })

object GoalCodec {
    fun toJson(list: List<Goal>): JSONArray = JSONArray().apply {
        list.forEach { g ->
            put(
                JSONObject().put("id", g.id).put("name", g.name).put("emoji", g.emoji).put("color", g.color)
                    .put("target", g.target).put("deadline", g.deadline ?: JSONObject.NULL)
                    .put("archived", g.archived).put("createdDay", g.createdDay)
                    .put("moves", JSONArray().apply {
                        g.moves.forEach { m -> put(JSONObject().put("id", m.id).put("day", m.day).put("accountId", m.accountId).put("amount", m.amount)) }
                    })
            )
        }
    }

    fun fromJson(a: JSONArray?): List<Goal> {
        if (a == null) return emptyList()
        return (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            runCatching {
                val ms = o.optJSONArray("moves")
                Goal(
                    id = o.getLong("id"),
                    name = o.optString("name", ""),
                    emoji = o.optString("emoji", GOAL_DEFAULT_ICON).ifBlank { GOAL_DEFAULT_ICON },
                    color = o.optInt("color", 2),
                    target = o.optLong("target", 0L),
                    deadline = if (o.isNull("deadline") || !o.has("deadline")) null else o.optLong("deadline"),
                    moves = if (ms == null) emptyList() else (0 until ms.length()).mapNotNull { j ->
                        val m = ms.optJSONObject(j) ?: return@mapNotNull null
                        runCatching { GoalMove(m.getLong("id"), m.optLong("day", 0L), m.getLong("accountId"), m.optLong("amount", 0L)) }.getOrNull()
                    },
                    archived = o.optBoolean("archived", false),
                    createdDay = o.optLong("createdDay", 0L),
                )
            }.getOrNull()
        }
    }

    /** 存檔裡最大的 id（新的 id 不會跟它們撞） */
    fun maxId(list: List<Goal>): Long = list.maxOfOrNull { g -> maxOf(g.id, g.moves.maxOfOrNull { it.id } ?: 0L) } ?: 0L
}
