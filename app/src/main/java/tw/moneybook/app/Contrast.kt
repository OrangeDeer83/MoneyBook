package tw.moneybook.app

/**
 * 文字對比度（WCAG 2.x 的算法）：一般文字要 4.5 以上（合規檢查第 14 項）。
 * 顏色都用 0xAARRGGBB 的 Long（跟 ui/Palettes.kt 的配色一樣），透明度不算。
 */
object Contrast {
    const val TEXT = 4.5

    private fun channel(v: Long): Double {
        val c = v / 255.0
        return if (c <= 0.03928) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    }

    fun luminance(c: Long): Double =
        0.2126 * channel((c shr 16) and 0xFF) + 0.7152 * channel((c shr 8) and 0xFF) + 0.0722 * channel(c and 0xFF)

    fun ratio(a: Long, b: Long): Double {
        val x = luminance(a)
        val y = luminance(b)
        return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
    }

    /**
     * 同一個色相、彩度，一點一點降低亮度（HSL 的 L），直到在每個底色上都到 target。
     * 本來就夠的原樣回傳，所以已經夠深的顏色不會變。
     */
    fun darkenTo(c: Long, bgs: List<Long>, target: Double = TEXT): Long {
        if (bgs.all { ratio(c, it) >= target }) return c
        val (h, l0, s) = toHsl(c)
        var l = l0
        var out = c
        while (l > 0.0 && bgs.any { ratio(out, it) < target }) {
            l = maxOf(0.0, l - 0.005)
            out = fromHsl(h, l, s)
        }
        return out
    }

    /** 跟 darkenTo 相反：深色模式的字、主色太暗時一點一點調亮，直到在每個底色上都到 target */
    fun lightenTo(c: Long, bgs: List<Long>, target: Double = TEXT): Long {
        if (bgs.all { ratio(c, it) >= target }) return c
        val (h, l0, s) = toHsl(c)
        var l = l0
        var out = c
        while (l < 1.0 && bgs.any { ratio(out, it) < target }) {
            l = minOf(1.0, l + 0.005)
            out = fromHsl(h, l, s)
        }
        return out
    }

    /** 色相（0～1）、亮度、彩度 */
    fun toHsl(c: Long): Triple<Double, Double, Double> {
        val r = ((c shr 16) and 0xFF) / 255.0
        val g = ((c shr 8) and 0xFF) / 255.0
        val b = (c and 0xFF) / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val l = (max + min) / 2
        if (max == min) return Triple(0.0, l, 0.0)
        val range = max - min
        val s = if (l <= 0.5) range / (max + min) else range / (2 - max - min)
        val rc = (max - r) / range
        val gc = (max - g) / range
        val bc = (max - b) / range
        val h0 = when (max) {
            r -> bc - gc
            g -> 2 + rc - bc
            else -> 4 + gc - rc
        }
        val h = ((h0 / 6) % 1 + 1) % 1
        return Triple(h, l, s)
    }

    fun fromHsl(h: Double, l: Double, s: Double): Long {
        fun part(m1: Double, m2: Double, hue0: Double): Double {
            val hue = ((hue0 % 1) + 1) % 1
            return when {
                hue < 1.0 / 6 -> m1 + (m2 - m1) * hue * 6
                hue < 0.5 -> m2
                hue < 2.0 / 3 -> m1 + (m2 - m1) * (2.0 / 3 - hue) * 6
                else -> m1
            }
        }
        val (r, g, b) = if (s == 0.0) Triple(l, l, l) else {
            val m2 = if (l <= 0.5) l * (1 + s) else l + s - l * s
            val m1 = 2 * l - m2
            Triple(part(m1, m2, h + 1.0 / 3), part(m1, m2, h), part(m1, m2, h - 1.0 / 3))
        }
        fun byte(v: Double) = Math.round(v * 255).coerceIn(0, 255)
        return 0xFF000000L or (byte(r) shl 16) or (byte(g) shl 8) or byte(b)
    }
}
