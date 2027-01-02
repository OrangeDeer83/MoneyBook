package tw.moneybook.app.ui

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

// 吉祥物的動作：一張圖分部位變形（耳朵繞著根轉、手繞著手肘轉、頭繞著脖子轉、呼吸、跳），
// 這裡只有算數，沒有畫面的東西；座標都是圖的百分比（0～100），角度是度、正的是順時針

enum class Mood { HAPPY, NORMAL, WORRIED, SLEEPY, CHEER }

/** 耳朵：從根 (x, y) 到尖端 (tipX, tipY)，[width] 是離中線多遠以內算耳朵 */
class MascotEar(val x: Float, val y: Float, val tipX: Float, val tipY: Float, val width: Float)

/** 手：繞著 (x, y) 轉，手掌在 (handX, handY)、半徑 [r] */
class MascotArm(val x: Float, val y: Float, val handX: Float, val handY: Float, val r: Float)

/** 汗滴的中心和半徑 */
class MascotDrop(val x: Float, val y: Float, val r: Float)

/** 頭的橢圓：手在臉旁邊動的時候，這個範圍不跟著動 */
class MascotHead(val x: Float, val y: Float, val rx: Float, val ry: Float)

class MascotRig(
    val head: MascotHead,
    val ears: List<MascotEar>,
    val arms: List<MascotArm> = emptyList(),
    val drop: MascotDrop? = null,
    /** 耳朵擺動的幅度；小兔耳朵長、小狗和雪納瑞的折耳垂得遠，同樣的角度會甩太快 */
    val earSwing: Float = 1f,
    /** 想睡的泡泡要比共用的位置往右、往下移多少（小兔的鼻子比較低） */
    val bubbleDx: Float = 0f,
    val bubbleDy: Float = 0f,
)

/** 某一刻的樣子；全部是預設值就是原本的圖 */
class MascotPose(
    val breath: Float = 0f,
    val head: Float = 0f,
    val earL: Float = 0f,
    val earR: Float = 0f,
    /** 左手、右手；只有一隻手能動的圖用最後一個 */
    val armL: Float = 0f,
    val armR: Float = 0f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val squash: Float = 0f,
    val drop: Float = 0f,
    val bubble: Float = 1f,
    val blink: Boolean = false,
)

/** 做一次動作多久（秒） */
const val MASCOT_ACT_SEC = 4f

/** 泡泡黏在鼻子上的那一點 */
const val MASCOT_BUBBLE_X = 49f
const val MASCOT_BUBBLE_Y = 55f

private const val TWO_PI = (2 * PI).toFloat()

private fun smooth(a: Float, b: Float, x: Float): Float {
    val t = ((x - a) / (b - a)).coerceIn(0f, 1f)
    return t * t * (3 - 2 * t)
}

private fun wave(t: Float, period: Float, phase: Float = 0f) = sin(TWO_PI * (t / period + phase))

/** 從 [at] 秒開始、持續 [len] 秒，由 0 變大再回到 0 */
private fun pulse(t: Float, at: Float, len: Float): Float {
    val u = (t - at) / len
    return if (u in 0f..1f) sin(PI.toFloat() * u).coerceAtLeast(0f) else 0f
}

/**
 * 平常只有呼吸、眨眼（想睡時泡泡跟著呼吸變大變小）；[act] 是動作做到第幾秒，沒有在做就給 null。
 * 動作的開頭、結尾慢慢加進來、收回去，不會突然跳一下
 */
fun mascotPose(mood: Mood, idle: Float, act: Float?): MascotPose {
    val sleepy = mood == Mood.SLEEPY
    val breath = if (sleepy) 1.3f * wave(idle, 4f) else .8f * wave(idle, 3f)
    val bubble = 1f + .25f * wave(idle, 4f)
    val idleBlink = !sleepy && mood != Mood.HAPPY && (idle % 3.9f) in 2.6f..2.74f
    if (act == null || act <= 0f || act >= MASCOT_ACT_SEC) return MascotPose(breath = breath, bubble = bubble, blink = idleBlink)
    val t = act
    val e = smooth(0f, .3f, t) * (1 - smooth(MASCOT_ACT_SEC - .35f, MASCOT_ACT_SEC, t))
    return when (mood) {
        Mood.NORMAL -> MascotPose( // 揮手、動耳朵
            breath = breath,
            head = e * 1.6f * wave(t, 4f),
            earL = 9 * pulse(t, 1.1f, .5f) * sin(TWO_PI * (t - 1.1f) * 4),
            earR = -9 * pulse(t, 2.9f, .5f) * sin(TWO_PI * (t - 2.9f) * 4),
            armR = pulse(t, .1f, 1.9f).pow(.5f) * (-3.4f + 4 * sin(TWO_PI * t * 2)),
            blink = idleBlink,
        )
        Mood.HAPPY -> { // 跳、揮雙手；手只往臉的反方向收，才不會拉到臉
            val b = abs(wave(t, 1f))
            MascotPose(
                breath = breath * (1 - e), dy = -3.2f * b * e, squash = .025f * (1 - b).pow(3) * e, head = 2 * wave(t, 2f) * e,
                earL = -6 * wave(t, 1f) * e, earR = 6 * wave(t, 1f) * e,
                armL = (3.4f + 4 * wave(t, .5f)) * e, armR = (-3.4f - 4 * wave(t, .5f)) * e,
            )
        }
        Mood.WORRIED -> { // 發抖、流汗
            val down = 4 * (1 + wave(t, 2f)) / 2 + 2
            MascotPose(
                breath = breath, dx = .25f * wave(t, .125f) * pulse(t, 1.2f, .9f), head = 1.1f * wave(t, 4f) * e,
                earL = -down * e, earR = down * e,
                // 慢慢往下滑、很快回到上面
                drop = ((t % 2) / 2).let { u -> if (u < .85f) u else .85f * (1 - u) / .15f } * e, blink = idleBlink,
            )
        }
        Mood.SLEEPY -> MascotPose( // 打瞌睡點頭
            breath = breath, bubble = bubble, head = (1.6f * wave(t, 4f) + .8f) * e,
            earL = -2.5f * wave(t, 4f) * e, earR = 2.5f * wave(t, 4f) * e,
        )
        Mood.CHEER -> { // 抱著金幣跳
            val b = abs(wave(t, 2f))
            MascotPose(
                breath = breath * (1 - e), dy = -2.2f * b * e, squash = .02f * (1 - b).pow(3) * e, head = 2.2f * wave(t, 2f, .1f) * e,
                earL = -5 * wave(t, 1f) * e, earR = 5 * wave(t, 1f) * e, blink = idleBlink,
            )
        }
    }
}

/** 把圖上的點 (x, y) 移到這個姿勢的位置，寫進 [out] 的第 [at]、[at]+1 格 */
fun mascotWarp(rig: MascotRig, p: MascotPose, x0: Float, y0: Float, out: FloatArray, at: Int = 0) {
    var x = x0
    var y = y0
    fun turn(px: Float, py: Float, deg: Float) {
        if (deg == 0f) return
        val r = deg * PI.toFloat() / 180
        val c = cos(r)
        val s = sin(r)
        val dx = x - px
        val dy = y - py
        x = px + dx * c - dy * s
        y = py + dx * s + dy * c
    }
    rig.drop?.let { d -> y += 1.8f * p.drop * (1 - smooth(d.r * .8f, d.r * 1.5f, hypot(x - d.x, y - d.y))) }
    if (p.armL != 0f || p.armR != 0f) {
        val h = rig.head
        val outside = smooth(1f, 1.2f, hypot((x - h.x) / h.rx, (y - h.y) / h.ry))
        rig.arms.forEachIndexed { i, a ->
            val deg = if (i == rig.arms.lastIndex) p.armR else p.armL
            turn(a.x, a.y, deg * outside * (1 - smooth(a.r * .6f, a.r * 1.4f, hypot(x - a.handX, y - a.handY))))
        }
    }
    rig.ears.forEachIndexed { i, e ->
        val deg = (if (i == 0) p.earL else p.earR) * rig.earSwing
        if (deg != 0f) {
            val len = hypot(e.tipX - e.x, e.tipY - e.y)
            val ux = (e.tipX - e.x) / len
            val uy = (e.tipY - e.y) / len
            val along = ((x - e.x) * ux + (y - e.y) * uy) / len
            val side = abs(-(x - e.x) * uy + (y - e.y) * ux) / e.width
            turn(e.x, e.y, deg * smooth(0f, .55f, along) * (1 - smooth(.9f, 1.35f, side)))
        }
    }
    turn(50f, 70f, p.head * (1 - smooth(60f, 74f, y)))
    val k = p.breath * .011f - p.squash
    out[at] = 49 + (x - 49) * (1 - k * .7f) + p.dx
    out[at + 1] = 86 + (y - 86) * (1 + k) + p.dy
}

private val HEADS = mapOf(
    "deer" to MascotHead(49.7f, 44.5f, 27.3f, 24.5f),
    "cat" to MascotHead(49.5f, 44f, 27.5f, 24f),
    "bear" to MascotHead(47.5f, 43f, 32.5f, 27f),
    "bunny" to MascotHead(48f, 50.5f, 26.7f, 22.5f),
    "dog" to MascotHead(49.7f, 44.5f, 27.3f, 24.5f),
    "schnauzer" to MascotHead(49f, 45.5f, 28.5f, 28.5f),
)

private class Ears(val up: List<MascotEar>, val worried: List<MascotEar>, val sleepy: List<MascotEar>)

private fun ears(a: List<Number>, b: List<Number>) = listOf(a, b).map { l -> l.map { it.toFloat() }.let { MascotEar(it[0], it[1], it[2], it[3], it[4]) } }

private val EARS = mapOf(
    // 小狗、雪納瑞是折耳，尖端在下面
    "dog" to Ears(
        ears(listOf(30, 20, 17, 32, 7.5), listOf(72, 23, 85, 38, 7.5)),
        ears(listOf(28, 25, 16, 45, 8), listOf(74, 29, 84, 54, 8)),
        ears(listOf(30, 20, 17, 32, 7.5), listOf(72, 23, 85, 38, 7.5)),
    ),
    "schnauzer" to Ears(
        ears(listOf(29, 19, 17, 34, 8), listOf(73, 22, 84, 39, 8)),
        ears(listOf(29, 19, 17, 34, 8), listOf(73, 22, 84, 39, 8)),
        ears(listOf(29, 19, 17, 34, 8), listOf(73, 22, 84, 39, 8)),
    ),
    "bunny" to Ears(
        ears(listOf(34, 31, 26, 4, 11), listOf(64, 31, 80, 7, 11)),
        ears(listOf(34, 31, 22, 6, 11), listOf(64, 31, 82, 10, 11)),
        ears(listOf(34, 31, 19, 7, 11), listOf(64, 31, 83, 11, 11)),
    ),
    "deer" to Ears(
        ears(listOf(32, 25, 18, 12, 10), listOf(71, 31, 90, 21, 10)),
        ears(listOf(30, 26, 12, 33, 10), listOf(73, 31, 92, 42, 10)),
        ears(listOf(31, 27, 7, 39, 10), listOf(72, 33, 94, 49, 10)),
    ),
    "cat" to Ears(
        ears(listOf(32, 28, 23, 12, 11), listOf(72, 31, 84, 19, 11)),
        ears(listOf(32, 29, 16, 21, 10), listOf(71, 33, 88, 28, 10)),
        ears(listOf(31, 29, 14, 24, 10), listOf(73, 35, 91, 38, 10)),
    ),
    "bear" to Ears(
        ears(listOf(32, 23, 26, 11, 11), listOf(71, 28, 83, 20, 11)),
        ears(listOf(28, 26, 17, 16, 11), listOf(71, 28, 83, 20, 11)),
        ears(listOf(32, 23, 26, 11, 11), listOf(71, 29, 84, 23, 11)),
    ),
)

/** 左手、右手舉起來的位置 */
private val ARMS = mapOf(
    "deer" to (MascotArm(33f, 72f, 20f, 58f, 10f) to MascotArm(66f, 75f, 75f, 61f, 9f)),
    "cat" to (MascotArm(33f, 70f, 21f, 60f, 10f) to MascotArm(66f, 74f, 75f, 62f, 9f)),
    "bear" to (MascotArm(29f, 75f, 17f, 61f, 11f) to MascotArm(66f, 76f, 79f, 62f, 10f)),
    "bunny" to (MascotArm(32f, 80f, 20f, 65f, 10f) to MascotArm(64f, 80f, 76f, 65f, 10f)),
    "dog" to (MascotArm(33f, 72f, 21f, 61f, 10f) to MascotArm(66f, 76f, 75f, 64f, 9.5f)),
    "schnauzer" to (MascotArm(32f, 78f, 21f, 65f, 10f) to MascotArm(66f, 78f, 77f, 65f, 10f)),
)

/** 這隻這個表情的部位設定；沒有設定的動物是 null，只會輕輕上下晃 */
fun mascotRig(kind: String, mood: Mood): MascotRig? {
    val head = HEADS[kind] ?: return null
    val e = EARS.getValue(kind)
    val (left, right) = ARMS.getValue(kind)
    val swing = if (kind in setOf("bunny", "dog", "schnauzer")) .6f else 1f
    return when (mood) {
        Mood.NORMAL -> MascotRig(head, e.up, listOf(right), earSwing = swing)
        Mood.HAPPY -> MascotRig(head, e.up, listOf(left, right), earSwing = swing)
        Mood.WORRIED -> MascotRig(head, e.worried, earSwing = swing, drop = when (kind) {
            "bear" -> MascotDrop(66.5f, 32.5f, 5.5f)
            "bunny" -> MascotDrop(66f, 43.5f, 5f)
            "schnauzer" -> MascotDrop(67.5f, 29.5f, 5f)
            else -> MascotDrop(66f, 32f, 5f)
        })
        Mood.SLEEPY -> when (kind) {
            "bunny" -> MascotRig(head, e.sleepy, earSwing = swing, bubbleDx = .6f, bubbleDy = 3.4f)
            "schnauzer" -> MascotRig(head, e.sleepy, earSwing = swing, bubbleDx = 1.2f)
            else -> MascotRig(head, e.sleepy, earSwing = swing)
        }
        Mood.CHEER -> MascotRig(head, e.up, earSwing = swing)
    }
}

/** 兩次動作中間隔多久（秒）：十幾秒，每次不太一樣才不會像機器 */
fun mascotRest(random: Float): Float = 11f + 6f * random.coerceIn(0f, 1f)
