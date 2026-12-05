package tw.moneybook.app

/**
 * 拖曳排序清單（帳戶、分類、常用記帳）的「上移／下移」（合規檢查第 13 項，使用者 12/5 選只給 TalkBack 用，畫面不變）：
 * 把 k 往前（delta < 0）或往後移 |delta| 格；移不動回傳 null
 */
fun moveKey(order: List<Long>, k: Long, delta: Int): List<Long>? {
    val i = order.indexOf(k)
    val j = i + delta
    if (i < 0 || delta == 0 || j !in order.indices) return null
    return order.toMutableList().apply { removeAt(i); add(j, k) }
}
