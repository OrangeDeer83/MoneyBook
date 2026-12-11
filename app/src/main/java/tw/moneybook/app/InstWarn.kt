package tw.moneybook.app

import java.time.LocalDate

/**
 * 整組重新編輯按儲存前的提醒（使用者 12/12，草圖 ci-out/inst_regroup_warn.png）：
 * head「第 6 期」，text 是存了會變回去的地方；red＝報銷欠款會不見、刪過的會補回來、提前結清會取消（紅字，排在後面）
 */
data class InstWarn(val head: String, val text: String, val red: Boolean)

private fun md(d: LocalDate) = "${d.monthValue}/${d.dayOfMonth}"

private fun periods(a: Int, b: Int) = if (b > a) "第 $a～$b 期" else "第 $a 期"

/** 日期的基準：哪一期往前往後推「每月同一天」對到最多期（一樣多用前面那期）；回傳那期的日期和期數 */
private fun dateAnchor(reg: List<Txn>): Pair<LocalDate, Int>? = reg.map { r ->
    val base = LocalDate.ofEpochDay(r.day)
    Triple(base, r.instIndex, reg.count { s -> base.plusMonths((s.instIndex - r.instIndex).toLong()).toEpochDay() == s.day })
}.maxByOrNull { it.third }?.let { it.first to it.second }

/** 入帳月份的基準（0＝依日期自動）：哪一期往前往後推每期加一個月對到最多期 */
private fun billAt(code: Int, from: Int, to: Int): Int = billMonthFromCode(code)?.let { billCode(it.plusMonths((to - from).toLong())) } ?: 0

private fun billAnchor(reg: List<Txn>): Pair<Int, Int>? = reg.map { r ->
    Triple(r.billMonth, r.instIndex, reg.count { s -> billAt(r.billMonth, r.instIndex, s.instIndex) == s.billMonth })
}.maxByOrNull { it.third }?.let { it.first to it.second }

/**
 * 整組重新編輯：存了會照 dr 整組重新拆，列出哪幾期另外改過、存了會變回跟其他期一樣（逐期列，一般的在前、紅字的在後）。
 * 跟「大部分期數的樣子」比，而且跟畫面上要存的一樣就不列：從改過的那期按進來，那期的內容帶進畫面、存了不會變回去；
 * 在畫面上把整組改成新的分類等等，是使用者要的，也不列
 */
fun AppData.instRegroupWarns(list: List<Txn>, dr: TxnDraft): List<InstWarn> {
    if (list.isEmpty()) return emptyList()
    val reg = instStarts(list)
    val oldN = list.maxOf { it.instTotal }
    val newN = dr.installments
    val paid = dr.instPaid.coerceIn(0, (newN - 1).coerceAtLeast(0))
    val start = LocalDate.ofEpochDay(dr.day)
    // 重新拆之後第 j 期的日期、入帳月份
    fun newDay(j: Int) = start.plusMonths((j - paid - 1).toLong()).toEpochDay()
    fun newBill(j: Int) = billAt(dr.billMonth, paid + 1, j)

    val per = instPerAmount(reg)
    val anchor = dateAnchor(reg)
    val bill = billAnchor(reg)
    val catM = modeOf(reg.map { it.categoryId })
    val accM = modeOf(reg.map { it.accountId })
    val noteM = modeOf(reg.map { it.note.trim() })
    val shopM = modeOf(reg.map { it.shop.trim() })
    val tagsM = modeOf(reg.map { it.tags })
    val outM = modeOf(reg.map { it.budgetOut })
    fun quote(label: String, v: String, empty: String) = if (v.isBlank()) "$label$empty" else "$label「$v」"

    val normal = ArrayList<Pair<Int, InstWarn>>()
    val red = ArrayList<Pair<Int, InstWarn>>()
    for (r in reg) {
        val i = r.instIndex
        val diffs = ArrayList<String>()
        if (per != null) {
            // 第 1 期本來就有零頭（0～期數-1 元），不算不一樣
            val odd = if (i == 1) (r.amount - per) !in 0 until oldN.toLong() else r.amount != per
            if (odd) diffs.add("金額 ${formatMoney(r.amount)}（其他期 ${formatMoney(per)}）")
        }
        if (anchor != null) {
            val exp = anchor.first.plusMonths((i - anchor.second).toLong())
            if (r.day != exp.toEpochDay() && r.day != newDay(i)) diffs.add("日期 ${md(LocalDate.ofEpochDay(r.day))}（其他期每月 ${anchor.first.dayOfMonth} 號）")
        }
        if (r.categoryId != catM && r.categoryId != dr.categoryId) diffs.add(quote("分類", r.categoryId?.let { catMap[it]?.name } ?: "", "（沒有分類）"))
        if (r.accountId != accM && r.accountId != dr.accountId) diffs.add(quote("帳戶", r.accountId?.let { accMap[it]?.name } ?: "", "（沒有帳戶）"))
        if (r.note.trim() != noteM && r.note.trim() != dr.note.trim()) diffs.add(quote("備註", r.note.trim(), "（空白）"))
        if (r.shop.trim() != shopM && r.shop.trim() != dr.shop.trim()) diffs.add(quote("店家", r.shop.trim(), "（空白）"))
        if (r.tags != tagsM && r.tags != dr.tags) diffs.add(quote("標籤", r.tags.joinToString("、"), "（沒有）"))
        if (bill != null && r.billMonth != billAt(bill.first, bill.second, i) && r.billMonth != newBill(i)) {
            diffs.add("入帳月份 " + (billMonthFromCode(r.billMonth)?.let { "${it.year}/${it.monthValue}" } ?: "自動"))
        }
        if (r.budgetOut != outM && r.budgetOut != dr.budgetOut) diffs.add(listOf("跟著分類", "預算外", "算預算").getOrElse(r.budgetOut) { "跟著分類" })
        // 手續費、優惠只記在第 1 期
        if (i != 1 && r.fee > 0) diffs.add("手續費 ${formatMoney(r.fee)}")
        if (i != 1 && r.discount > 0) diffs.add("優惠 ${formatMoney(r.discount)}")
        if (diffs.isNotEmpty()) normal.add(i to InstWarn(periods(i, i), diffs.joinToString("、"), false))

        val gone = ArrayList<String>()
        fun who(w: String, a: Long) = if (w.isBlank()) formatMoney(a) else "${w.trim()} ${formatMoney(a)}"
        if (r.items.isNotEmpty()) gone.add("報銷（" + r.items.joinToString("、") { who(it.who, it.amount) } + "）")
        if (r.debtItems.isNotEmpty()) gone.add("欠款（" + r.debtItems.joinToString("、") { who(it.who, it.amount) } + "）")
        if (gone.isNotEmpty()) red.add(i to InstWarn(periods(i, i), "有" + gone.joinToString("、") + "，重新拆會不見", true))
    }
    // 提前結清過：重新拆會變回一般的每一期
    for (s in list.filter { it.instTo > it.instIndex }) {
        red.add(s.instIndex to InstWarn(periods(s.instIndex, s.instTo), "已經提前結清 ${formatMoney(s.amount)}，重新拆會變回一般的每一期", true))
    }
    // 刪過的期數（第一筆以後沒有記錄、也不在結清範圍裡）：重新拆的範圍內會補回來
    val covered = HashSet<Int>()
    for (t in list) for (k in t.instIndex..maxOf(t.instIndex, t.instTo)) covered.add(k)
    val missing = ((list.minOf { it.instIndex })..oldN).filter { it !in covered && it in (paid + 1)..newN }
    var k = 0
    while (k < missing.size) {
        var e = k
        while (e + 1 < missing.size && missing[e + 1] == missing[e] + 1) e++
        val one = e == k
        red.add(missing[k] to InstWarn(periods(missing[k], missing[e]), "刪掉了，重新拆會補回來（總額沒有算到" + (if (one) "這期" else "這幾期") + "）", true))
        k = e + 1
    }
    return normal.sortedBy { it.first }.map { it.second } + red.sortedBy { it.first }.map { it.second }
}
