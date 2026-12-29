package com.personal.netcontrol.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.ui.components.GlassCard
import com.personal.netcontrol.ui.components.ScreenTopBar
import com.personal.netcontrol.ui.theme.DarkThemePalette
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors
import com.personal.netcontrol.ui.theme.ThemeMode
import com.personal.netcontrol.viewmodel.AppUiState
import kotlin.math.roundToInt

@Composable
fun AppearanceSettingsScreen(
    state: AppUiState,
    onSelectPalette: (DarkThemePalette) -> Unit,
    onSelectThemeMode: (ThemeMode) -> Unit,
    onChangeGlassBlur: (Int) -> Unit,
    onToggleHighRefresh: (Boolean) -> Unit,
    onToggleShowFps: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val nc = LocalNcColors.current
    val presetChoices = listOf(
        DarkThemePalette.EMERALD_TEAL to "زمردي",
        DarkThemePalette.MIDNIGHT_VIOLET to "بنفسجي",
        DarkThemePalette.OCEAN_CYAN to "سماوي",
        DarkThemePalette.AMBER_GOLD to "كهرماني",
        DarkThemePalette.CRIMSON_SUNSET to "قرمزي",
        DarkThemePalette.AMOLED_PURPLE to "AMOLED"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        ScreenTopBar(
            title = "الإعدادات والمظهر",
            onBack = onBack
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Text(
                    text = "تخصيص لون التطبيق، الثيم الزجاجي، والأداء 120Hz",
                    color = nc.textSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            // Card 1: Theme Color Picker (2-column pill grid + Auto shift)
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "لون البرنامج (الثيم الرئيسي)",
                                color = nc.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                text = "اختر اللون المفضل ويُطبق فوراً على كل شاشات التطبيق",
                                color = nc.textSecondary,
                                fontSize = 12.sp
                            )
                        }

                        presetChoices.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                pair.forEach { (palette, shortLabel) ->
                                    ThemeColorPill(
                                        label = shortLabel,
                                        swatchColor = palette.primary,
                                        selected = state.darkPalette == palette,
                                        onClick = { onSelectPalette(palette) },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        // Auto-shifting dynamic palette option
                        val isAuto = state.darkPalette == DarkThemePalette.AUTO_SHIFT
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { onSelectPalette(DarkThemePalette.AUTO_SHIFT) },
                            shape = RoundedCornerShape(50),
                            color = if (isAuto) NcColors.ElectricBlue.copy(alpha = 0.25f) else nc.cardElevatedColor.copy(alpha = 0.6f),
                            border = BorderStroke(
                                if (isAuto) 1.5.dp else 1.dp,
                                if (isAuto) NcColors.SkyBlue else Color.White.copy(alpha = 0.16f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.sweepGradient(
                                                listOf(
                                                    Color(0xFF3B82F6),
                                                    Color(0xFF10B981),
                                                    Color(0xFFF59E0B),
                                                    Color(0xFFF43F5E),
                                                    Color(0xFF8B5CF6),
                                                    Color(0xFF3B82F6)
                                                )
                                            )
                                        )
                                        .border(1.5.dp, Color.White, CircleShape)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "متغير تلقائياً (تنقل سلس بين الألوان)",
                                    color = nc.textPrimary,
                                    fontWeight = if (isAuto) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            }

            // Card 2: Dark / Light / System + Glass Blur intensity slider
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text(
                            text = "الوضع الليلي والنهاري",
                            color = nc.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ThemeModePill(
                                label = "ليلي",
                                icon = Icons.Rounded.DarkMode,
                                selected = state.themeMode == ThemeMode.DARK,
                                onClick = { onSelectThemeMode(ThemeMode.DARK) },
                                modifier = Modifier.weight(1f)
                            )
                            ThemeModePill(
                                label = "نهاري",
                                icon = Icons.Rounded.LightMode,
                                selected = state.themeMode == ThemeMode.LIGHT,
                                onClick = { onSelectThemeMode(ThemeMode.LIGHT) },
                                modifier = Modifier.weight(1f)
                            )
                            ThemeModePill(
                                label = "النظام",
                                icon = Icons.Rounded.Settings,
                                selected = state.themeMode == ThemeMode.SYSTEM,
                                onClick = { onSelectThemeMode(ThemeMode.SYSTEM) },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "شدة التمويه الزجاجي (Glass Blur): ${state.glassBlurPercent}%",
                                color = nc.textPrimary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Slider(
                                value = state.glassBlurPercent.toFloat(),
                                onValueChange = { onChangeGlassBlur(it.roundToInt()) },
                                valueRange = 0f..100f,
                                colors = SliderDefaults.colors(
                                    thumbColor = NcColors.CyanGlow,
                                    activeTrackColor = NcColors.CyanGlow,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                                )
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("معتم", color = nc.textSecondary, fontSize = 11.sp)
                                Text("زجاجي فائق", color = nc.textSecondary, fontSize = 11.sp)
                            }
                        }
                    }
                }
            }

            // Card 3: Display Performance (120Hz) + Live FPS/Hz toggle
            item {
                GlassCard(cornerRadius = 24.dp, contentPadding = 18.dp) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            text = "أداء الشاشة (120Hz)",
                            color = nc.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "أقصى تردد تدعمه شاشتك الآن: ${state.maxDisplayHz} Hz",
                            color = NcColors.SoftViolet,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "تفعيل وضع ${state.maxDisplayHz} هرتز السلس تلقائياً",
                                color = nc.textPrimary,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = state.highRefreshEnabled,
                                onCheckedChange = onToggleHighRefresh,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = NcColors.CyanGlow,
                                    checkedTrackColor = NcColors.CyanGlow.copy(alpha = 0.35f)
                                )
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "عرض مؤشر الإطارات الحي (FPS / Hz)",
                                color = nc.textPrimary,
                                fontSize = 13.5.sp,
                                modifier = Modifier.weight(1f)
                            )
                            Switch(
                                checked = state.showFpsOverlay,
                                onCheckedChange = onToggleShowFps,
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = NcColors.CyanGlow,
                                    checkedTrackColor = NcColors.CyanGlow.copy(alpha = 0.35f)
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ThemeColorPill(
    label: String,
    swatchColor: Color,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    Surface(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) swatchColor.copy(alpha = 0.78f) else Color.Black.copy(alpha = 0.42f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) Color.White.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.16f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .background(swatchColor)
                    .border(2.dp, Color.White, CircleShape)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                color = if (selected) Color.White else nc.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun ThemeModePill(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) NcColors.SoftViolet.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.42f),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.16f)
        )
    ) {
        Row(
            modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) Color.White else NcColors.SoftViolet,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                color = if (selected) Color.White else nc.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                maxLines = 1
            )
        }
    }
}
