package tw.moneybook.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** 調整圖示範圍時轉方向（使用者 12/25）：框裡還是同一塊 */
class CropFitTest {
    /** 框的左上角對到原圖的哪裡、框是原圖多大 */
    private fun area(v: CropView, w: Int, h: Int, f: Float) =
        Triple(((w - f) / 2f - v.x) / v.scale, ((h - f) / 2f - v.y) / v.scale, f / v.scale)

    @Test
    fun sameAreaAfterRotate() {
        val v = CropView(1.5f, -120f, 240f)
        val a = area(v, 1000, 1600, 840f)
        val r = refitCrop(v, 1000, 1600, 840f, 2100, 500, 340f)
        val b = area(r, 2100, 500, 340f)
        assertEquals(a.first, b.first, 0.01f)
        assertEquals(a.second, b.second, 0.01f)
        assertEquals(a.third, b.third, 0.01f)
        // 轉回來跟原本一樣
        val back = refitCrop(r, 2100, 500, 340f, 1000, 1600, 840f)
        assertEquals(v.scale, back.scale, 0.001f)
        assertEquals(v.x, back.x, 0.1f)
        assertEquals(v.y, back.y, 0.1f)
    }

    @Test
    fun notReadyYetStaysTheSame() {
        val v = CropView(0f, 0f, 0f)
        assertEquals(v, refitCrop(v, 0, 0, 1f, 1000, 1600, 840f))
    }
}
