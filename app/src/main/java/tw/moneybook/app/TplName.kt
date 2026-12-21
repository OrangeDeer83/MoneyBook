package tw.moneybook.app

/** 常用記帳名稱最多幾個字（原本 12，使用者 12/21 放寬到 20，店家＋備註才放得下） */
const val TPL_NAME_MAX = 20

/**
 * 新增常用記帳時先幫忙取好的名稱：店家＋備註（備註只取第一個有字的那一行）；
 * 只有一個就用那一個、兩個一樣只用一次；都沒填用分類名稱。超過 [TPL_NAME_MAX] 個字截掉後面。
 */
fun tplDefaultName(shop: String, note: String, catName: String?): String {
    val s = shop.trim()
    val n = note.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() }.orEmpty()
    val base = when {
        s.isNotEmpty() && n.isNotEmpty() && s != n -> "$s $n"
        s.isNotEmpty() -> s
        n.isNotEmpty() -> n
        else -> catName?.trim().orEmpty()
    }
    return base.take(TPL_NAME_MAX).trim()
}
