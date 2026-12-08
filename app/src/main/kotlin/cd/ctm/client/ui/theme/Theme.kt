package cd.ctm.client.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cd.ctm.client.R

val BrandTeal = Color(0xFF0B7A8C)
val BrandTealBright = Color(0xFF149AB0)
val BrandTealDeep = Color(0xFF064857)
val BrandAmber = Color(0xFFD9820B)
val BrandAmberSoft = Color(0xFFFFF4DE)

val OutfitFont = FontFamily(
    Font(R.font.outfit, FontWeight.Normal),
    Font(R.font.outfit, FontWeight.SemiBold),
    Font(R.font.outfit, FontWeight.Bold),
)

val PlusJakartaSans = FontFamily(
    Font(R.font.plus_jakarta_sans, FontWeight.Normal),
    Font(R.font.plus_jakarta_sans, FontWeight.Medium),
    Font(R.font.plus_jakarta_sans, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans, FontWeight.Bold),
)

val JetBrainsMono = FontFamily(
    Font(R.font.jetbrains_mono, FontWeight.Normal),
    Font(R.font.jetbrains_mono, FontWeight.SemiBold),
)

@Immutable
data class CtmSemanticColors(
    val okBg: Color,
    val okFg: Color,
    val okBd: Color,
    val warnBg: Color,
    val warnFg: Color,
    val warnBd: Color,
    val badBg: Color,
    val badFg: Color,
    val badBd: Color,
    val infoBg: Color,
    val infoFg: Color,
    val infoBd: Color,
    val neutralBg: Color,
    val neutralFg: Color,
    val heroStart: Color,
    val heroEnd: Color,
    val heroText: Color,
    val heroAccent: Color,
    val mpesaAccent: Color,
    val airtelAccent: Color,
    val orangeAccent: Color,
)

private val LightSemanticColors = CtmSemanticColors(
    okBg = Color(0xFFE7F6EC),
    okFg = Color(0xFF166534),
    okBd = Color(0xFFBFE5CC),
    warnBg = Color(0xFFFFF3DC),
    warnFg = Color(0xFF9A5B06),
    warnBd = Color(0xFFF6D9A4),
    badBg = Color(0xFFFDE9E7),
    badFg = Color(0xFFA5281B),
    badBd = Color(0xFFF4C3BE),
    infoBg = Color(0xFFE4F0FB),
    infoFg = Color(0xFF1B5B94),
    infoBd = Color(0xFFBCD7EE),
    neutralBg = Color(0xFFEEF1F5),
    neutralFg = Color(0xFF475569),
    heroStart = Color(0xFF064857),
    heroEnd = Color(0xFF0E93A8),
    heroText = Color.White,
    heroAccent = Color(0xFFFBBF24),
    mpesaAccent = Color(0xFF15803D),
    airtelAccent = Color(0xFFB91C1C),
    orangeAccent = Color(0xFFEA580C),
)

private val DarkSemanticColors = CtmSemanticColors(
    okBg = Color(0xFF132E20),
    okFg = Color(0xFF6FDC9B),
    okBd = Color(0xFF235C3B),
    warnBg = Color(0xFF33260F),
    warnFg = Color(0xFFF6C26B),
    warnBd = Color(0xFF664B1B),
    badBg = Color(0xFF381715),
    badFg = Color(0xFFFF8D80),
    badBd = Color(0xFF6E2722),
    infoBg = Color(0xFF142B3E),
    infoFg = Color(0xFF7EBDF0),
    infoBd = Color(0xFF234B6B),
    neutralBg = Color(0xFF1E293B),
    neutralFg = Color(0xFFB6C2D3),
    heroStart = Color(0xFF072E3B),
    heroEnd = Color(0xFF0E687B),
    heroText = Color(0xFFF1F5F9),
    heroAccent = Color(0xFFFBBF24),
    mpesaAccent = Color(0xFF4ADE80),
    airtelAccent = Color(0xFFF87171),
    orangeAccent = Color(0xFFFB923C),
)

val LocalCtmSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LightColorScheme = lightColorScheme(
    primary = BrandTeal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDF3F7),
    onPrimaryContainer = BrandTealDeep,
    secondary = BrandAmber,
    onSecondary = Color.White,
    secondaryContainer = BrandAmberSoft,
    onSecondaryContainer = Color(0xFF5C3400),
    tertiary = Color(0xFF2563EB),
    onTertiary = Color.White,
    background = Color(0xFFF3F6F9),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFF8FAFC),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF8FAFC),
    surfaceContainer = Color(0xFFF1F5F9),
    surfaceContainerHigh = Color(0xFFE7EEF5),
    surfaceContainerHighest = Color(0xFFDFE7F0),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFC0392B),
    onError = Color.White,
    errorContainer = Color(0xFFFDE9E7),
    onErrorContainer = Color(0xFFA5281B),
)

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF28B9CF),
    onPrimary = Color(0xFF032129),
    primaryContainer = Color(0xFF113946),
    onPrimaryContainer = Color(0xFF8BE2F0),
    secondary = Color(0xFFFBBF24),
    onSecondary = Color(0xFF2F1B00),
    secondaryContainer = Color(0xFF3E2908),
    onSecondaryContainer = Color(0xFFFDE68A),
    tertiary = Color(0xFF60A5FA),
    onTertiary = Color(0xFF092244),
    background = Color(0xFF09111B),
    onBackground = Color(0xFFE6EDF7),
    surface = Color(0xFF101A28),
    onSurface = Color(0xFFE6EDF7),
    surfaceVariant = Color(0xFF131F30),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF080E17),
    surfaceContainerLow = Color(0xFF0D1522),
    surfaceContainer = Color(0xFF101A28),
    surfaceContainerHigh = Color(0xFF172335),
    surfaceContainerHighest = Color(0xFF1F2D42),
    outline = Color(0xFF334155),
    outlineVariant = Color(0xFF1E293B),
    error = Color(0xFFFF8D80),
    onError = Color(0xFF3F0A07),
    errorContainer = Color(0xFF381715),
    onErrorContainer = Color(0xFFFFB4AB),
)

private val CtmClientTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Bold,
        fontSize = 34.sp,
        lineHeight = 40.sp,
        letterSpacing = (-0.5).sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        letterSpacing = (-0.4).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = OutfitFont,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = PlusJakartaSans,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
    ),
)

private val CtmClientShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

@Composable
fun CtmClientTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semantic = if (darkTheme) DarkSemanticColors else LightSemanticColors
    CompositionLocalProvider(LocalCtmSemanticColors provides semantic) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = CtmClientTypography,
            shapes = CtmClientShapes,
            content = content,
        )
    }
}

object CtmThemeExt {
    val semantic: CtmSemanticColors
        @Composable get() = LocalCtmSemanticColors.current
}
