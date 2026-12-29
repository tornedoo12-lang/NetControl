package com.personal.netcontrol.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

enum class DarkThemePalette(
    val labelAr: String,
    val subtitleAr: String,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val card: Color,
    val cardElevated: Color,
    val border: Color,
    val bottomBar: Color,
    val primary: Color,
    val sky: Color,
    val secondary: Color,
    val soft: Color,
    val cyan: Color
) {
    MIDNIGHT_VIOLET(
        labelAr = "أزرق وبنفسجي ليلي",
        subtitleAr = "الافتراضي",
        bgTop = Color(0xFF090D1A),
        bgMid = Color(0xFF0E1328),
        bgBottom = Color(0xFF141132),
        heroStart = Color(0xFF1A2552),
        heroMid = Color(0xFF2A1D5C),
        heroEnd = Color(0xFF141E45),
        card = Color(0xFF131B36),
        cardElevated = Color(0xFF192244),
        border = Color(0xFF283463),
        bottomBar = Color(0xE6101730),
        primary = Color(0xFF3B82F6),
        sky = Color(0xFF60A5FA),
        secondary = Color(0xFF8B5CF6),
        soft = Color(0xFFA78BFA),
        cyan = Color(0xFF22D3EE)
    ),
    OCEAN_CYAN(
        labelAr = "محيطي سماوي",
        subtitleAr = "أزرق بارد هادئ",
        bgTop = Color(0xFF06111F),
        bgMid = Color(0xFF091B2E),
        bgBottom = Color(0xFF0B253A),
        heroStart = Color(0xFF0B3954),
        heroMid = Color(0xFF0E7490),
        heroEnd = Color(0xFF0A2540),
        card = Color(0xFF0E2439),
        cardElevated = Color(0xFF14314B),
        border = Color(0xFF1E4B6E),
        bottomBar = Color(0xE60A1D30),
        primary = Color(0xFF0EA5E9),
        sky = Color(0xFF38BDF8),
        secondary = Color(0xFF06B6D4),
        soft = Color(0xFF67E8F9),
        cyan = Color(0xFF2DD4BF)
    ),
    EMERALD_TEAL(
        labelAr = "زمردي ليلي",
        subtitleAr = "أخضر نيون مريح للعين",
        bgTop = Color(0xFF051311),
        bgMid = Color(0xFF071F1A),
        bgBottom = Color(0xFF0A2621),
        heroStart = Color(0xFF064E3B),
        heroMid = Color(0xFF0F766E),
        heroEnd = Color(0xFF06372E),
        card = Color(0xFF0C2922),
        cardElevated = Color(0xFF12362D),
        border = Color(0xFF1D5245),
        bottomBar = Color(0xE609211B),
        primary = Color(0xFF10B981),
        sky = Color(0xFF34D399),
        secondary = Color(0xFF14B8A6),
        soft = Color(0xFF5EEAD4),
        cyan = Color(0xFF2DD4BF)
    ),
    CRIMSON_SUNSET(
        labelAr = "قرمزي ووردي",
        subtitleAr = "أحمر داكن أنيق",
        bgTop = Color(0xFF14080E),
        bgMid = Color(0xFF1F0B17),
        bgBottom = Color(0xFF240E1D),
        heroStart = Color(0xFF7F1D1D),
        heroMid = Color(0xFF9D174D),
        heroEnd = Color(0xFF4C0519),
        card = Color(0xFF28111E),
        cardElevated = Color(0xFF351728),
        border = Color(0xFF5B2340),
        bottomBar = Color(0xE6200D18),
        primary = Color(0xFFF43F5E),
        sky = Color(0xFFFB7185),
        secondary = Color(0xFFEC4899),
        soft = Color(0xFFF472B6),
        cyan = Color(0xFFFDBA74)
    ),
    AMBER_GOLD(
        labelAr = "ذهبي وعنبر",
        subtitleAr = "دافئ ليلي",
        bgTop = Color(0xFF120E06),
        bgMid = Color(0xFF1B1408),
        bgBottom = Color(0xFF21180B),
        heroStart = Color(0xFF78350F),
        heroMid = Color(0xFFB45309),
        heroEnd = Color(0xFF451A03),
        card = Color(0xFF261C0D),
        cardElevated = Color(0xFF332511),
        border = Color(0xFF5C431C),
        bottomBar = Color(0xE61F170A),
        primary = Color(0xFFF59E0B),
        sky = Color(0xFFFBBF24),
        secondary = Color(0xFFEA580C),
        soft = Color(0xFFFDBA74),
        cyan = Color(0xFFFDE047)
    ),
    AMOLED_PURPLE(
        labelAr = "أسود AMOLED",
        subtitleAr = "أسود نقي وبنفسجي",
        bgTop = Color(0xFF000000),
        bgMid = Color(0xFF05020A),
        bgBottom = Color(0xFF090412),
        heroStart = Color(0xFF2E1065),
        heroMid = Color(0xFF4C1D95),
        heroEnd = Color(0xFF140829),
        card = Color(0xFF0E0A16),
        cardElevated = Color(0xFF171024),
        border = Color(0xFF31214F),
        bottomBar = Color(0xEB0A0710),
        primary = Color(0xFF8B5CF6),
        sky = Color(0xFFA78BFA),
        secondary = Color(0xFFD946EF),
        soft = Color(0xFFE879F9),
        cyan = Color(0xFF38BDF8)
    ),
    AUTO_SHIFT(
        labelAr = "متغير تلقائياً",
        subtitleAr = "يتنقل بين الألوان بسلاسة",
        bgTop = Color(0xFF090D1A),
        bgMid = Color(0xFF0E1328),
        bgBottom = Color(0xFF141132),
        heroStart = Color(0xFF1A2552),
        heroMid = Color(0xFF2A1D5C),
        heroEnd = Color(0xFF141E45),
        card = Color(0xFF131B36),
        cardElevated = Color(0xFF192244),
        border = Color(0xFF283463),
        bottomBar = Color(0xE6101730),
        primary = Color(0xFF3B82F6),
        sky = Color(0xFF60A5FA),
        secondary = Color(0xFF8B5CF6),
        soft = Color(0xFFA78BFA),
        cyan = Color(0xFF22D3EE)
    );

    companion object {
        val staticPresets: List<DarkThemePalette> = entries.filter { it != AUTO_SHIFT }
        fun fromName(name: String?): DarkThemePalette =
            entries.firstOrNull { it.name == name } ?: MIDNIGHT_VIOLET
    }
}

// Reactive palette accents — updated cleanly when DarkThemePalette changes
object NcColors {
    val MidnightBg = Color(0xFF090D1A)
    val MidnightBgAlt = Color(0xFF0F152B)
    val MidnightCard = Color(0xFF131B36)
    val MidnightCardElevated = Color(0xFF192244)
    val MidnightBorder = Color(0xFF283463)
    val MidnightTextPrimary = Color(0xFFF3F6FF)
    val MidnightTextSecondary = Color(0xFFA0AECB)

    // Dynamic brand accents (updated cleanly by NetControlTheme)
    var ElectricBlue by mutableStateOf(Color(0xFF3B82F6))
        internal set
    var SkyBlue by mutableStateOf(Color(0xFF60A5FA))
        internal set
    var RoyalViolet by mutableStateOf(Color(0xFF8B5CF6))
        internal set
    var SoftViolet by mutableStateOf(Color(0xFFA78BFA))
        internal set
    var CyanGlow by mutableStateOf(Color(0xFF22D3EE))
        internal set

    // Semantic Status (kept consistent for clarity)
    val SuccessGreen = Color(0xFF10B981)
    val WarningAmber = Color(0xFFF59E0B)
    val DangerRose = Color(0xFFEF4444)

    // Light fallback palette (optional toggle)
    val LightBg = Color(0xFFF1F4FF)
    val LightCard = Color(0xFFFFFFFF)
    val LightBorder = Color(0xFFDCE2F7)
    val LightTextPrimary = Color(0xFF131B36)
    val LightTextSecondary = Color(0xFF5A6587)

    internal fun applyDarkPalette(p: DarkThemePalette) {
        ElectricBlue = p.primary
        SkyBlue = p.sky
        RoyalViolet = p.secondary
        SoftViolet = p.soft
        CyanGlow = p.cyan
    }

    internal fun applyLightDefaults() {
        ElectricBlue = Color(0xFF2563EB)
        SkyBlue = Color(0xFF2563EB)
        RoyalViolet = Color(0xFF7C3AED)
        SoftViolet = Color(0xFF7C3AED)
        CyanGlow = Color(0xFF0891B2)
    }
}

enum class ThemeMode(val labelAr: String) {
    DARK("ليلي"),
    LIGHT("نهاري"),
    SYSTEM("النظام");

    companion object {
        fun fromName(name: String?): ThemeMode =
            entries.firstOrNull { it.name == name } ?: DARK
    }
}

data class NcExtendedColors(
    val bgBrush: Brush,
    val heroBrush: Brush,
    val accentBrush: Brush,
    val glassRimBrush: Brush,
    val glassSheenBrush: Brush,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val orbAccent: Color,
    val orbStrength: Float = 0.78f,
    val glassBlurPercent: Int = 78,
    val cardColor: Color,
    val cardElevatedColor: Color,
    val cardBorderColor: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val bottomBarColor: Color,
    val isDark: Boolean,
    val activePalette: DarkThemePalette = DarkThemePalette.MIDNIGHT_VIOLET
)

val LocalNcColors = compositionLocalOf {
    darkExtendedColors(DarkThemePalette.MIDNIGHT_VIOLET)
}

private fun darkGlassRimBrush(primary: Color, secondary: Color) = Brush.linearGradient(
    listOf(
        Color.White.copy(alpha = 0.28f),
        primary.copy(alpha = 0.16f),
        Color.White.copy(alpha = 0.05f),
        secondary.copy(alpha = 0.20f)
    )
)

private val DarkGlassSheenBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.10f),
        Color.White.copy(alpha = 0.03f),
        Color.Transparent
    )
)

private val LightGlassRimBrush = Brush.linearGradient(
    listOf(
        Color.White.copy(alpha = 0.90f),
        Color(0xFF93C5FD).copy(alpha = 0.35f),
        Color.White.copy(alpha = 0.45f)
    )
)

private val LightGlassSheenBrush = Brush.verticalGradient(
    listOf(
        Color.White.copy(alpha = 0.55f),
        Color.White.copy(alpha = 0.12f),
        Color.Transparent
    )
)

private fun darkExtendedColors(p: DarkThemePalette) = NcExtendedColors(
    bgBrush = Brush.verticalGradient(listOf(p.bgTop, p.bgMid, p.bgBottom)),
    heroBrush = Brush.linearGradient(
        listOf(
            p.heroStart.copy(alpha = 0.80f),
            p.heroMid.copy(alpha = 0.72f),
            p.heroEnd.copy(alpha = 0.84f)
        )
    ),
    accentBrush = Brush.horizontalGradient(listOf(p.primary, p.secondary)),
    glassRimBrush = darkGlassRimBrush(p.primary, p.secondary),
    glassSheenBrush = DarkGlassSheenBrush,
    orbPrimary = p.primary,
    orbSecondary = p.secondary,
    orbAccent = p.cyan,
    cardColor = p.card.copy(alpha = 0.62f),
    cardElevatedColor = p.cardElevated.copy(alpha = 0.94f),
    cardBorderColor = p.border.copy(alpha = 0.72f),
    textPrimary = NcColors.MidnightTextPrimary,
    textSecondary = NcColors.MidnightTextSecondary,
    bottomBarColor = p.bottomBar.copy(alpha = 0.76f),
    isDark = true,
    activePalette = p
)

private val DarkExtendedCache = DarkThemePalette.staticPresets.associateWith { darkExtendedColors(it) }

private val DarkSchemeCache = DarkThemePalette.staticPresets.associateWith { p ->
    darkColorScheme(
        primary = p.primary,
        onPrimary = Color.White,
        secondary = p.secondary,
        onSecondary = Color.White,
        tertiary = p.cyan,
        background = p.bgTop,
        onBackground = NcColors.MidnightTextPrimary,
        surface = p.card,
        onSurface = NcColors.MidnightTextPrimary,
        surfaceVariant = p.cardElevated,
        onSurfaceVariant = NcColors.MidnightTextSecondary,
        outline = p.border,
        error = NcColors.DangerRose
    )
}

private val LightExtendedCached = NcExtendedColors(
    bgBrush = Brush.verticalGradient(
        listOf(Color(0xFFE7EEFF), Color(0xFFF1ECFF), Color(0xFFE4F2FF))
    ),
    heroBrush = Brush.linearGradient(
        listOf(Color(0xDD2563EB), Color(0xCC6D28D9))
    ),
    accentBrush = Brush.horizontalGradient(
        listOf(Color(0xFF2563EB), Color(0xFF7C3AED))
    ),
    glassRimBrush = LightGlassRimBrush,
    glassSheenBrush = LightGlassSheenBrush,
    orbPrimary = Color(0xFF3B82F6),
    orbSecondary = Color(0xFF8B5CF6),
    orbAccent = Color(0xFF06B6D4),
    cardColor = NcColors.LightCard.copy(alpha = 0.78f),
    cardElevatedColor = Color(0xF5F7F9FF),
    cardBorderColor = NcColors.LightBorder,
    textPrimary = NcColors.LightTextPrimary,
    textSecondary = NcColors.LightTextSecondary,
    bottomBarColor = Color(0xD8FFFFFF),
    isDark = false,
    activePalette = DarkThemePalette.MIDNIGHT_VIOLET
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF2563EB),
    onPrimary = Color.White,
    secondary = Color(0xFF7C3AED),
    onSecondary = Color.White,
    tertiary = Color(0xFF0891B2),
    background = NcColors.LightBg,
    onBackground = NcColors.LightTextPrimary,
    surface = NcColors.LightCard,
    onSurface = NcColors.LightTextPrimary,
    surfaceVariant = Color(0xFFE8EDFF),
    onSurfaceVariant = NcColors.LightTextSecondary,
    outline = NcColors.LightBorder,
    error = NcColors.DangerRose
)

private val AppTypography = Typography(
    headlineSmall = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
    titleLarge = TextStyle(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 25.sp),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Normal, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Normal, lineHeight = 19.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, lineHeight = 14.sp)
)

@Composable
fun NetControlTheme(
    darkTheme: Boolean = true,
    darkPalette: DarkThemePalette = DarkThemePalette.MIDNIGHT_VIOLET,
    glassBlurPercent: Int = 78,
    content: @Composable () -> Unit
) {
    val cyclePresets = remember { DarkThemePalette.staticPresets }
    var cycleIndex by remember { mutableIntStateOf(0) }

    LaunchedEffect(darkTheme, darkPalette) {
        if (darkTheme && darkPalette == DarkThemePalette.AUTO_SHIFT) {
            while (true) {
                delay(8_000L)
                cycleIndex = (cycleIndex + 1) % cyclePresets.size
            }
        }
    }

    val effectiveDark = if (darkPalette == DarkThemePalette.AUTO_SHIFT) {
        cyclePresets[cycleIndex]
    } else {
        darkPalette
    }

    LaunchedEffect(darkTheme, effectiveDark) {
        if (darkTheme) NcColors.applyDarkPalette(effectiveDark) else NcColors.applyLightDefaults()
    }

    val clampedBlur = glassBlurPercent.coerceIn(0, 100)
    // Quantize to 2% steps so dragging the slider stays silky-smooth at 120Hz
    val blurStep = (clampedBlur / 2) * 2
    val extended = remember(darkTheme, effectiveDark, blurStep) {
        val ratio = blurStep / 100f
        if (darkTheme) {
            val base = DarkExtendedCache[effectiveDark] ?: darkExtendedColors(effectiveDark)
            // 0% -> solid (0.98), 78% -> frosted (0.54), 100% -> ultra-glass (0.42)
            val cardAlpha = (0.98f - ratio * 0.56f).coerceIn(0.42f, 0.98f)
            val barAlpha = (0.98f - ratio * 0.44f).coerceIn(0.54f, 0.98f)
            base.copy(
                cardColor = effectiveDark.card.copy(alpha = cardAlpha),
                bottomBarColor = effectiveDark.bottomBar.copy(alpha = barAlpha),
                orbStrength = ratio,
                glassBlurPercent = blurStep
            )
        } else {
            val cardAlpha = (0.98f - ratio * 0.34f).coerceIn(0.64f, 0.98f)
            val barAlpha = (0.98f - ratio * 0.28f).coerceIn(0.70f, 0.98f)
            LightExtendedCached.copy(
                cardColor = NcColors.LightCard.copy(alpha = cardAlpha),
                bottomBarColor = Color.White.copy(alpha = barAlpha),
                orbStrength = ratio,
                glassBlurPercent = blurStep
            )
        }
    }

    val scheme = if (darkTheme) {
        DarkSchemeCache[effectiveDark] ?: DarkSchemeCache.getValue(DarkThemePalette.MIDNIGHT_VIOLET)
    } else {
        LightColorScheme
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides LayoutDirection.Rtl,
        LocalNcColors provides extended
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            content = content
        )
    }
}
