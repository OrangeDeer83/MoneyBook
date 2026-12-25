package tw.moneybook.app

/** 調整圖示範圍：圖的縮放、左上角在畫面上的位置 */
data class CropView(val scale: Float, val x: Float, val y: Float)

/**
 * 畫面大小變了（轉方向）：框的邊長從 oldFrame 變成 newFrame（都放在畫面正中間），圖跟著等比縮放，框裡還是原本那一塊。
 */
fun refitCrop(v: CropView, oldW: Int, oldH: Int, oldFrame: Float, newW: Int, newH: Int, newFrame: Float): CropView {
    if (v.scale <= 0f || oldFrame <= 0f || newFrame <= 0f) return v
    val k = newFrame / oldFrame
    return CropView(v.scale * k, newW / 2f - (oldW / 2f - v.x) * k, newH / 2f - (oldH / 2f - v.y) * k)
}
