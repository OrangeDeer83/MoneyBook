package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** TalkBack 的「上移／下移」（合規檢查第 13 項）：清單和統計／小工具排版都跟拖曳放下的結果一樣 */
class ReorderA11yTest {
    @Test
    fun moveKeyInList() {
        val o = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(2L, 1L, 3L, 4L), moveKey(o, 2L, -1))
        assertEquals(listOf(1L, 3L, 2L, 4L), moveKey(o, 2L, 1))
        assertNull(moveKey(o, 1L, -1))
        assertNull(moveKey(o, 4L, 1))
        assertNull(moveKey(o, 9L, 1))
    }

    private val page = CardPage(
        "t", "測試",
        listOf(CardSpec("a", "A", true), CardSpec("b", "B", true), CardSpec("c", "C", true), CardSpec("big", "大圖")),
        CardLayout(listOf(CardRow("a"), CardRow("big"), CardRow("b"), CardRow("c"))),
    )

    @Test
    fun moveCardUpAndDownByOneRow() {
        val l = page.default
        assertEquals(listOf("big", "a", "b", "c"), page.moveBy(l, "big", -1)!!.rows.map { it.left })
        assertEquals(listOf("a", "b", "big", "c"), page.moveBy(l, "big", 1)!!.rows.map { it.left })
        assertNull(page.moveBy(l, "a", -1))
        assertNull(page.moveBy(l, "c", 1))
    }

    @Test
    fun halfCardMovesOutKeepingItsSide() {
        val l = CardLayout(listOf(CardRow("big"), CardRow("a", "b", true), CardRow("c")))
        // b 往上：自己一個半排（靠右）放到大圖前面，a 留在原本那排
        val up = page.moveBy(l, "b", -1)!!
        assertEquals(listOf(CardRow(null, "b", true), CardRow("big"), CardRow("a", null, true), CardRow("c")), up.rows)
        val down = page.moveBy(l, "a", 1)!!
        assertEquals(listOf(CardRow("big"), CardRow(null, "b", true), CardRow("c"), CardRow("a", null, true)), down.rows)
    }

    @Test
    fun hiddenCardsHaveNoMove() {
        val l = CardLayout(listOf(CardRow("a")), hidden = listOf("b"))
        assertNull(page.moveBy(l, "b", -1))
    }
}
