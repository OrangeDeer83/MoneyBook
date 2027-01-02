package tw.moneybook.app.ui

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.os.SystemClock
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import tw.moneybook.app.R
import kotlin.math.min
import kotlin.random.Random

/** 網格切幾格：太少耳朵轉起來會有稜角 */
private const val MESH = 30

/** 上一次做動作的時間（同一隻、同一個表情）：換頁再回來不會每次都從頭揮手 */
private val lastAct = HashMap<String, Long>()

/** 讀圖；顯示得很小時先縮一半，線條才不會有鋸齒 */
private fun loadPic(res: Resources, @DrawableRes id: Int, target: Int): Bitmap {
    var b = BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })
    while (target > 0 && b.width >= target * 2) b = Bitmap.createScaledBitmap(b, b.width / 2, b.height / 2, true)
    return b
}

private class MascotPics(val open: Bitmap, val blink: Bitmap?, val bubble: Bitmap?)

/** 平常呼吸、眨眼，每隔十幾秒做一次動作；[tap] 打開時點牠也會做一次。[animate] 關掉就是靜止的圖 */
@Composable
internal fun MovingMascot(kind: String, mood: Mood, rig: MascotRig, modifier: Modifier, animate: Boolean, tap: Boolean) {
    val res = LocalContext.current.resources
    val key = "$kind/$mood"
    var idle by remember(key) { mutableFloatStateOf(0f) }
    var act by remember(key) { mutableStateOf<Float?>(null) }
    var asked by remember(key) { mutableStateOf(false) }
    if (animate) LaunchedEffect(key) {
        // 手機把動畫關掉時就不動
        if (coroutineContext[MotionDurationScale]?.scaleFactor == 0f) return@LaunchedEffect
        var start = 0L
        var actStart = 0L
        var rest = mascotRest(Random.nextFloat())
        while (true) {
            val now = withFrameMillis { it }
            if (start == 0L) start = now
            idle = (now - start) / 1000f
            val clock = SystemClock.elapsedRealtime()
            if (act == null && (asked || (idle > 1.2f && clock - (lastAct[key] ?: -60_000L) > rest * 1000))) {
                actStart = now
                act = 0f
            }
            asked = false
            if (act != null) {
                val t = (now - actStart) / 1000f
                lastAct[key] = clock
                if (t >= MASCOT_ACT_SEC) {
                    act = null
                    rest = mascotRest(Random.nextFloat())
                } else {
                    act = t
                }
            } else {
                delay(40) // 只有呼吸時不用每一格都重畫，比較省電
            }
        }
    }
    val touch = if (tap) Modifier.pointerInput(key) { detectTapGestures { asked = true } } else Modifier
    BoxWithConstraints(modifier.then(touch)) {
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 0
        val h = if (constraints.hasBoundedHeight) constraints.maxHeight else 0
        val target = min(w, h)
        val pics = remember(key, target) {
            MascotPics(
                loadPic(res, if (mood == Mood.SLEEPY) mascotSleepyBase(kind) else mascotRes(kind, mood), target),
                mascotBlink(kind, mood)?.let { loadPic(res, it, target) },
                if (mood == Mood.SLEEPY) loadPic(res, R.drawable.mascot_bubble, target) else null,
            )
        }
        val verts = remember { FloatArray((MESH + 1) * (MESH + 1) * 2) }
        val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
        val spot = remember { FloatArray(2) }
        val matrix = remember { Matrix() }
        Canvas(Modifier.fillMaxSize()) {
            val pose = if (animate) mascotPose(mood, idle, act) else MascotPose()
            val side = min(size.width, size.height)
            val left = (size.width - side) / 2
            val top = (size.height - side) / 2
            val u = side / 100f
            var i = 0
            for (r in 0..MESH) for (c in 0..MESH) {
                mascotWarp(rig, pose, c * 100f / MESH, r * 100f / MESH, verts, i)
                verts[i] = left + verts[i] * u
                verts[i + 1] = top + verts[i + 1] * u
                i += 2
            }
            drawIntoCanvas { canvas ->
                val bmp = if (pose.blink) pics.blink ?: pics.open else pics.open
                canvas.nativeCanvas.drawBitmapMesh(bmp, MESH, MESH, verts, 0, null, 0, paint)
                pics.bubble?.let { b ->
                    // 泡泡是另一張小圖：跟著鼻子走，從鼻子那一點放大縮小
                    mascotWarp(rig, pose, MASCOT_BUBBLE_X + rig.bubbleDx, MASCOT_BUBBLE_Y + rig.bubbleDy, spot)
                    val k = side / b.width
                    matrix.setScale(k, k)
                    matrix.postTranslate(-MASCOT_BUBBLE_X * u, -MASCOT_BUBBLE_Y * u)
                    matrix.postScale(pose.bubble, pose.bubble)
                    matrix.postRotate(pose.head)
                    matrix.postTranslate(left + spot[0] * u, top + spot[1] * u)
                    canvas.nativeCanvas.drawBitmap(b, matrix, paint)
                }
            }
        }
    }
}

/** 閉眼的圖：眨眼用；本來就瞇著眼的表情沒有 */
private fun mascotBlink(kind: String, mood: Mood): Int? = when ("$kind/$mood") {
    "deer/NORMAL" -> R.drawable.mascot_deer_normal_blink
    "deer/WORRIED" -> R.drawable.mascot_deer_worried_blink
    "deer/CHEER" -> R.drawable.mascot_deer_cheer_blink
    "cat/NORMAL" -> R.drawable.mascot_cat_normal_blink
    "cat/WORRIED" -> R.drawable.mascot_cat_worried_blink
    "cat/CHEER" -> R.drawable.mascot_cat_cheer_blink
    "bear/NORMAL" -> R.drawable.mascot_bear_normal_blink
    "bear/WORRIED" -> R.drawable.mascot_bear_worried_blink
    "bear/CHEER" -> R.drawable.mascot_bear_cheer_blink
    "bunny/NORMAL" -> R.drawable.mascot_bunny_normal_blink
    "bunny/WORRIED" -> R.drawable.mascot_bunny_worried_blink
    "bunny/CHEER" -> R.drawable.mascot_bunny_cheer_blink
    "dog/NORMAL" -> R.drawable.mascot_dog_normal_blink
    "dog/WORRIED" -> R.drawable.mascot_dog_worried_blink
    "dog/CHEER" -> R.drawable.mascot_dog_cheer_blink
    "schnauzer/NORMAL" -> R.drawable.mascot_schnauzer_normal_blink
    "schnauzer/WORRIED" -> R.drawable.mascot_schnauzer_worried_blink
    "schnauzer/CHEER" -> R.drawable.mascot_schnauzer_cheer_blink
    else -> null
}

/** 想睡、但是還沒有泡泡的圖（泡泡另外畫，才能變大變小） */
private fun mascotSleepyBase(kind: String): Int = when (kind) {
    "deer" -> R.drawable.mascot_deer_sleepy_base
    "cat" -> R.drawable.mascot_cat_sleepy_base
    "bear" -> R.drawable.mascot_bear_sleepy_base
    "bunny" -> R.drawable.mascot_bunny_sleepy_base
    "dog" -> R.drawable.mascot_dog_sleepy_base
    "schnauzer" -> R.drawable.mascot_schnauzer_sleepy_base
    else -> mascotRes(kind, Mood.SLEEPY)
}
