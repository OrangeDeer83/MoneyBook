package tw.moneybook.app

/*
 * 多筆一起改（使用者 12/25，草圖 ci-out/multi_edit.png）：搜尋、明細多選後，一起改分類、標籤、日期、帳戶、店家，
 * 移到別本帳本或刪除。這裡是「每一筆要怎麼改、哪些不能改」，畫面在 ui/MultiEditUi.kt，存檔和復原在 MoneyViewModel.editMany。
 */

/** 選的都是支出（或都是收入）才能一起改分類：回傳那一種；有轉帳、餘額調整，或支出收入混在一起回傳 null */
fun pickKind(list: List<Txn>): TxType? {
    if (list.isEmpty() || list.any { it.adjust }) return null
    val k = list.first().type
    if (k == TxType.TRANSFER || list.any { it.type != k }) return null
    return k
}

/** 能不能一起改帳戶：只改一般的支出、收入（轉帳、餘額調整、分期、外幣、欠款不改） */
fun Txn.canChangeAccount(d: AppData): Boolean {
    if (adjust || type == TxType.TRANSFER || instGroup != null || accountId == null) return false
    if (fxAmount != 0L || isFxSpend || isDebt) return false
    return d.accMap[accountId]?.isForeign != true
}

/** 一起改帳戶可以換到哪些帳戶：台幣帳戶（外幣帳戶要照外幣記，不能直接換） */
fun AppData.multiAccounts(): List<Account> = accounts.filter { !it.isForeign && !it.hidden }

/** 能不能一起改店家：轉帳、餘額調整沒有店家 */
fun Txn.canChangeShop(): Boolean = !adjust && type != TxType.TRANSFER

/** 改日期：只改日期，幾點幾分各自留著（使用者 12/25）；信用卡的入帳月份改回照日期自動 */
fun Txn.withDay(day: Long): Txn = if (day == this.day) this else copy(day = day, billMonth = 0)

/** 改帳戶：入帳月份改回照日期自動（原本手動指定的是舊帳戶的帳單） */
fun Txn.withAccount(id: Long): Txn = if (accountId == id) this else copy(accountId = id, billMonth = 0)

fun Txn.withTagAdded(tag: String): Txn {
    val t = tag.trim().removePrefix("#").trim()
    return if (t.isEmpty() || t in tags) this else copy(tags = tags + t)
}

fun Txn.withTagRemoved(tag: String): Txn = if (tag !in tags) this else copy(tags = tags - tag)

/** 選到的記錄裡用過的標籤（拿掉標籤時列這些），用過越多筆越前面 */
fun pickedTags(list: List<Txn>): List<String> =
    list.flatMap { it.tags }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }

/** 「已把 3 筆…」後面接「，1 筆轉帳沒有分類，不改」這種說明 */
fun skippedNote(skipped: Int, why: String): String = if (skipped > 0) "，$skipped 筆$why，不改" else ""
