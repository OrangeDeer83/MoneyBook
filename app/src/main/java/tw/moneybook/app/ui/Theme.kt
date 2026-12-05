package tw.moneybook.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import tw.moneybook.app.Contrast
import tw.moneybook.app.R

/** 分類的粉彩色（圖示底色、圖表顏色） */
val CatColors: List<Color> = listOf(
    Color(0xFFFFA77F), Color(0xFFFFCF5C), Color(0xFF86CFA3), Color(0xFFF49AB8), Color(0xFFB3A2EE),
    Color(0xFF93BDF2), Color(0xFFFF9494), Color(0xFF73D0C9), Color(0xFFC7B294), Color(0xFFFFBE9A),
)

fun catColor(i: Int): Color = CatColors[((i % CatColors.size) + CatColors.size) % CatColors.size]

/** Material 以外、這個 App 自己用的顏色 */
data class Cute(
    /** 收入、支出「當文字用」的顏色（金額）；淺色模式已經調深到對比 4.5，圖表、圓點用 incFill／expFill */
    val income: Color,
    val expense: Color,
    val card: Color,
    val soft: Color,
    val accent2: Color,
    val sub: Color,
    val ink: Color,
    val dark: Boolean,
    /** 預算外支出（標籤底色、統計的條）；標籤上的字用 onOut */
    val out: Color = Color(0xFF9C8FD0),
    /**
     * 主色「填滿」用（進度條、圖表、勾選以外的色塊）：配色原本的顏色；按鈕這類上面有字的用 btn。
     * colorScheme.primary 在淺色模式是調深、給文字用的版本，填滿的地方要用這個才不會整個變暗。
     */
    val fill: Color = Color(0xFFB07F57),
    /**
     * 按鈕、FAB、完成鍵、選到的圈和標籤的底色：配色原本的主色，白字不到 3 的配色（蜜桃、薄荷…）稍微加深
     * （使用者 12/5 看草圖 ci-out/button_text.png 選 B：深色字看不太清楚，改回白字）
     */
    val btn: Color = fill,
    /** btn 上的字：淺色模式白字，深色模式跟 onPrimary 一樣 */
    val onBtn: Color = Color.White,
    /** 收入、支出的圖形顏色（長條、圓點、折線），維持配色原本的顏色 */
    val incFill: Color = income,
    val expFill: Color = expense,
    /** 預算外標籤上的字：淺色模式深色字，深色模式底色比較淺所以也是深字 */
    val onOut: Color = if (dark) Color(0xFF1E1A2E) else Color.White,
)

/**
 * 把圖形用的顏色（點綴色、預算外、漸層算出來的顏色…）拿來當字的時候用：
 * 淺色模式調深到在背景、卡片、淡色底上都有 4.5（合規檢查第 14 項），深色模式原樣。
 */
@Composable
fun Color.asText(): Color {
    val cute = LocalCute.current
    if (cute.dark) return this
    val bgs = listOf(MaterialTheme.colorScheme.background, cute.card, cute.soft).map { it.toArgb().toLong() and 0xFFFFFFFFL }
    val c = this
    return remember(c, bgs) { Color(Contrast.darkenTo(c.toArgb().toLong() and 0xFFFFFFFFL, bgs)) }
}

val LocalCute = staticCompositionLocalOf {
    Cute(Color(0xFF5FAE7E), Color(0xFFE0675B), Color.White, Color(0xFFEFDDCB), Color(0xFFE7B77B), Color.Gray, Color.Black, false)
}

val Huninn = FontFamily(Font(R.font.huninn))

private fun TextStyle.h(): TextStyle = copy(fontFamily = Huninn)

private val AppTypography: Typography = Typography().let { t ->
    Typography(
        displayLarge = t.displayLarge.h(), displayMedium = t.displayMedium.h(), displaySmall = t.displaySmall.h(),
        headlineLarge = t.headlineLarge.h(), headlineMedium = t.headlineMedium.h(), headlineSmall = t.headlineSmall.h(),
        titleLarge = t.titleLarge.h(), titleMedium = t.titleMedium.h(), titleSmall = t.titleSmall.h(),
        bodyLarge = t.bodyLarge.h(), bodyMedium = t.bodyMedium.h(), bodySmall = t.bodySmall.h(),
        labelLarge = t.labelLarge.h(), labelMedium = t.labelMedium.h(), labelSmall = t.labelSmall.h(),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun MoneyTheme(paletteKey: String, dark: Boolean, content: @Composable () -> Unit) {
    val p = palOf(paletteKey)
    val t = p.lightText()
    val scheme = if (dark) {
        val primary = Color(p.dPrimary)
        darkColorScheme(
            primary = primary, onPrimary = Color(p.dBg),
            primaryContainer = Color(p.dSoft), onPrimaryContainer = Color(p.dInk),
            secondary = Color(p.accent2), onSecondary = Color(p.dBg),
            secondaryContainer = Color(p.dSoft), onSecondaryContainer = Color(p.dInk),
            tertiary = Color(p.accent2), onTertiary = Color(p.dBg),
            background = Color(p.dBg), onBackground = Color(p.dInk),
            surface = Color(p.dBg), onSurface = Color(p.dInk),
            surfaceVariant = Color(p.dSoft), onSurfaceVariant = Color(p.dSub),
            surfaceContainerLowest = Color(p.dBg), surfaceContainerLow = Color(p.dCard),
            surfaceContainer = Color(p.dCard), surfaceContainerHigh = Color(p.dCard),
            surfaceContainerHighest = Color(p.dSoft),
            outline = Color(p.dSub), outlineVariant = Color(p.dSoft),
        )
    } else {
        // 淺色模式的 primary 是調深的版本（文字按鈕、連結、選到的字都直接用它），填滿的地方用 LocalCute.fill
        lightColorScheme(
            primary = Color(t.pri), onPrimary = Color.White,
            primaryContainer = Color(p.soft), onPrimaryContainer = Color(p.ink),
            secondary = Color(p.accent2), onSecondary = Color(p.ink),
            secondaryContainer = Color(p.soft), onSecondaryContainer = Color(p.ink),
            tertiary = Color(p.accent2), onTertiary = Color(p.ink),
            background = Color(p.bg), onBackground = Color(p.ink),
            surface = Color(p.bg), onSurface = Color(p.ink),
            surfaceVariant = Color(p.soft), onSurfaceVariant = Color(t.sub),
            surfaceContainerLowest = Color(p.card), surfaceContainerLow = Color(p.card),
            surfaceContainer = Color(p.card), surfaceContainerHigh = Color(p.card),
            surfaceContainerHighest = Color(p.soft),
            outline = Color(p.sub), outlineVariant = Color(p.soft),
        )
    }
    val cute = if (dark) {
        Cute(Color(p.dInc), Color(p.dExp), Color(p.dCard), Color(p.dSoft), Color(p.accent2), Color(p.dSub), Color(p.dInk), true, Color(p.dOut),
            fill = Color(p.dPrimary), btn = Color(p.dPrimary), onBtn = Color(p.dBg))
    } else {
        Cute(Color(t.inc), Color(t.exp), Color(p.card), Color(p.soft), Color(p.accent2), Color(t.sub), Color(p.ink), false, Color(p.out),
            fill = Color(p.primary), btn = Color(t.btn), onBtn = Color.White, incFill = Color(p.inc), expFill = Color(p.exp), onOut = Color(t.onOut))
    }
    CompositionLocalProvider(LocalCute provides cute) {
        MaterialTheme(colorScheme = scheme, typography = AppTypography, shapes = AppShapes) {
            // 深色模式下，沒指定顏色的文字（和圖示）要用淺色，不然會是黑字配深色底
            CompositionLocalProvider(
                androidx.compose.material3.LocalContentColor provides (if (dark) Color(p.dInk) else androidx.compose.material3.LocalContentColor.current),
            ) { content() }
        }
    }
}

/** 帳戶文字徽章可選的底色 */
val BadgeColors: List<Color> = listOf(
    Color(0xFF2E8B57), Color(0xFF1F6FB2), Color(0xFFD64541), Color(0xFFE67E22), Color(0xFF8E44AD),
    Color(0xFF16A085), Color(0xFFC2185B), Color(0xFF5D6D7E), Color(0xFF2C2C2C), Color(0xFFB8860B),
    Color(0xFF7FB3D5), Color(0xFFF5B7B1),
)

fun badgeColor(i: Int): Color = BadgeColors[((i % BadgeColors.size) + BadgeColors.size) % BadgeColors.size]
