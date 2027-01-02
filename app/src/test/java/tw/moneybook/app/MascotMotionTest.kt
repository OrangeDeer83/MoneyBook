package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tw.moneybook.app.ui.MASCOT_ACT_SEC
import tw.moneybook.app.ui.Mood
import tw.moneybook.app.ui.MascotPose
import tw.moneybook.app.ui.mascotPose
import tw.moneybook.app.ui.mascotRest
import tw.moneybook.app.ui.mascotRig
import tw.moneybook.app.ui.mascotWarp
import kotlin.math.abs
import kotlin.math.hypot

class MascotMotionTest {
    private val kinds = listOf("deer", "cat", "bear", "bunny", "dog", "schnauzer")
    private fun at(kind: String, mood: Mood, p: MascotPose, x: Float, y: Float) =
        FloatArray(2).also { mascotWarp(mascotRig(kind, mood)!!, p, x, y, it) }

    @Test
    fun 沒有動作時就是原本的圖() {
        for (k in kinds) for (m in Mood.entries) for (x in 0..100 step 10) for (y in 0..100 step 10) {
            val o = at(k, m, MascotPose(), x.toFloat(), y.toFloat())
            assertEquals(x.toFloat(), o[0], .001f)
            assertEquals(y.toFloat(), o[1], .001f)
        }
    }

    @Test
    fun 平常只有呼吸和眨眼() {
        for (m in Mood.entries) for (i in 0..200) {
            val p = mascotPose(m, i * .1f, null)
            assertEquals(0f, abs(p.head) + abs(p.earL) + abs(p.earR) + abs(p.armL) + abs(p.armR) + abs(p.dx) + abs(p.dy) + p.squash + p.drop, 0f)
        }
        assertTrue((0..100).any { mascotPose(Mood.NORMAL, it * .05f, null).blink })
        assertFalse((0..400).any { mascotPose(Mood.HAPPY, it * .05f, null).blink || mascotPose(Mood.SLEEPY, it * .05f, null).blink })
    }

    @Test
    fun 動作開始和結束不會突然跳一下() {
        for (k in kinds) for (m in Mood.entries) {
            for (t in listOf(.01f, MASCOT_ACT_SEC - .01f)) for (x in 10..90 step 10) for (y in 10..90 step 10) {
                val a = at(k, m, mascotPose(m, 5f, null), x.toFloat(), y.toFloat())
                val b = at(k, m, mascotPose(m, 5f, t), x.toFloat(), y.toFloat())
                assertTrue("$k $m $t", hypot(a[0] - b[0], a[1] - b[1]) < .35f)
            }
        }
    }

    @Test
    fun 動作中間每一格都連續而且不會飛出去() {
        for (k in kinds) for (m in Mood.entries) for (x in 10..90 step 10) for (y in 10..90 step 10) {
            var last: FloatArray? = null
            for (i in 0..240) {
                val t = i / 60f
                val o = at(k, m, mascotPose(m, t, t), x.toFloat(), y.toFloat())
                assertTrue("$k $m $t", hypot(o[0] - x, o[1] - y) < 9f)
                last?.let { assertTrue("$k $m $t", hypot(o[0] - it[0], o[1] - it[1]) < 2f) }
                last = o
            }
        }
    }

    @Test
    fun 揮手時臉不會被拉到() {
        for (k in kinds) {
            val o = at(k, Mood.HAPPY, MascotPose(armL = 7f, armR = -7f), 50f, 50f)
            assertEquals(50f, o[0], .001f)
            assertEquals(50f, o[1], .001f)
        }
    }

    @Test
    fun 隔十幾秒動一次() {
        for (i in 0..10) assertTrue(mascotRest(i / 10f) in 11f..17f)
        for (k in kinds) for (m in Mood.entries) assertNotNull(mascotRig(k, m))
    }
}
