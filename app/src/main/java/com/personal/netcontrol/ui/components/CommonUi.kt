package com.personal.netcontrol.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.personal.netcontrol.ui.theme.LocalNcColors
import com.personal.netcontrol.ui.theme.NcColors

private val ButtonTopHighlight = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.20f), Color.Transparent)
)
private val ButtonDisabledHighlight = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.05f), Color.Transparent)
)
private val TileBgBrush = Brush.verticalGradient(
    listOf(Color.White.copy(alpha = 0.14f), Color.White.copy(alpha = 0.05f))
)
private val TileBorderBrush = Brush.linearGradient(
    listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.08f))
)

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    contentPadding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val nc = LocalNcColors.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val innerContent: @Composable () -> Unit = {
        Column(
            modifier = Modifier
                .background(nc.glassSheenBrush)
                .padding(contentPadding),
            content = content
        )
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = nc.cardColor,
            border = BorderStroke(1.dp, nc.glassRimBrush),
            tonalElevation = 0.dp,
            content = innerContent
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = nc.cardColor,
            border = BorderStroke(1.dp, nc.glassRimBrush),
            tonalElevation = 0.dp,
            content = innerContent
        )
    }
}

@Composable
fun GradientButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    brush: Brush? = null
) {
    val nc = LocalNcColors.current
    val activeBrush = brush ?: nc.accentBrush
    val shape = remember { RoundedCornerShape(16.dp) }
    val disabledBrush = remember { Brush.horizontalGradient(listOf(Color(0xFF334155), Color(0xFF334155))) }
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(if (enabled) activeBrush else disabledBrush)
            .background(if (enabled) ButtonTopHighlight else ButtonDisabledHighlight)
            .border(1.dp, Color.White.copy(alpha = if (enabled) 0.26f else 0.10f), shape)
            .clickable(enabled = enabled && !loading, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 20.dp)
        ) {
            if (loading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    color = Color.White,
                    strokeWidth = 2.2.dp
                )
            } else if (icon != null) {
                Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
            }
            Text(
                text = text,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun IconBadge(
    icon: ImageVector,
    tint: Color,
    size: Dp = 44.dp,
    cornerRadius: Dp = 14.dp
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fillBrush = remember(tint) {
        Brush.linearGradient(listOf(tint.copy(alpha = 0.26f), tint.copy(alpha = 0.10f)))
    }
    val rimBrush = remember(tint) {
        Brush.linearGradient(listOf(Color.White.copy(alpha = 0.30f), tint.copy(alpha = 0.32f)))
    }
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(fillBrush)
            .border(1.dp, rimBrush, shape),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f))
    }
}

@Composable
fun QuickActionTile(
    title: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = remember { RoundedCornerShape(16.dp) }
    val iconShape = remember { RoundedCornerShape(11.dp) }
    Column(
        modifier = modifier
            .clip(shape)
            .background(TileBgBrush)
            .border(1.dp, TileBorderBrush, shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(iconShape)
                .background(tint.copy(alpha = 0.24f))
                .border(1.dp, Color.White.copy(alpha = 0.18f), iconShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            text = title,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SettingsRowCard(
    title: String,
    subtitle: String? = null,
    icon: ImageVector,
    iconTint: Color,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null
) {
    val nc = LocalNcColors.current
    GlassCard(
        cornerRadius = 18.dp,
        contentPadding = 12.dp,
        onClick = onClick
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconBadge(icon = icon, tint = iconTint, size = 42.dp, cornerRadius = 13.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    color = nc.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        color = nc.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (trailing != null) {
                trailing()
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                    contentDescription = null,
                    tint = nc.textSecondary,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    val nc = LocalNcColors.current
    Text(
        text = text,
        color = nc.textSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Bold,
        modifier = modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp)
    )
}

@Composable
fun ScreenTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    val nc = LocalNcColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(nc.cardColor)
                    .border(1.dp, nc.cardBorderColor, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "رجوع",
                    tint = nc.textPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Text(
            text = title,
            color = nc.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

@Composable
fun RoundIconButton(
    icon: ImageVector,
    onClick: () -> Unit,
    tint: Color? = null,
    contentDescription: String? = null
) {
    val nc = LocalNcColors.current
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(nc.cardColor)
            .background(nc.glassSheenBrush)
            .border(1.dp, nc.glassRimBrush, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint ?: nc.textPrimary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun PillSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(nc.cardColor)
            .background(nc.glassSheenBrush)
            .border(1.dp, nc.glassRimBrush, RoundedCornerShape(16.dp))
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) nc.accentBrush else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                    )
                    .then(
                        if (selected) Modifier
                            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.18f), Color.Transparent)))
                            .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        else Modifier
                    )
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (selected) Color.White else nc.textSecondary,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun StatusPill(
    text: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(text = text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun FloatingBottomNav(
    currentRoute: String,
    connectedDevicesCount: Int,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val nc = LocalNcColors.current
    val items = listOf(
        Triple("dashboard", "الرئيسية", Icons.Rounded.Home),
        Triple("devices", "الأجهزة", Icons.Rounded.Devices),
        Triple("wifi", "الواي فاي", Icons.Rounded.Wifi),
        Triple("tools", "الأدوات", Icons.Rounded.Tune)
    )
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(66.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(nc.bottomBarColor)
                .background(nc.glassSheenBrush)
                .border(1.dp, nc.glassRimBrush, RoundedCornerShape(24.dp))
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (route, label, icon) ->
                val selected = currentRoute == route
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            if (selected) Brush.horizontalGradient(
                                listOf(
                                    NcColors.ElectricBlue.copy(alpha = 0.28f),
                                    NcColors.RoyalViolet.copy(alpha = 0.28f)
                                )
                            ) else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                        )
                        .then(
                            if (selected) Modifier.border(
                                1.dp,
                                Color.White.copy(alpha = 0.24f),
                                RoundedCornerShape(16.dp)
                            ) else Modifier
                        )
                        .clickable { onNavigate(route) },
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = if (selected) NcColors.SkyBlue else nc.textSecondary,
                                modifier = Modifier.size(22.dp)
                            )
                            if (route == "devices" && connectedDevicesCount > 0) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 8.dp, y = (-4).dp)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(NcColors.DangerRose),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (connectedDevicesCount > 9) "9+" else connectedDevicesCount.toString(),
                                        color = Color.White,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                        Text(
                            text = label,
                            color = if (selected) nc.textPrimary else nc.textSecondary,
                            fontSize = 10.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VendorLogoAvatar(
    brand: String,
    isDemo: Boolean = false,
    size: Dp = 52.dp,
    cornerRadius: Dp = 15.dp,
    modifier: Modifier = Modifier
) {
    val key = if (isDemo) "demo" else brand.trim().lowercase()
    val bgBrush = when {
        key == "demo" -> Brush.linearGradient(listOf(Color(0xFF7C3AED), Color(0xFF2563EB)))
        key.contains("zyxel") -> Brush.linearGradient(listOf(Color(0xFF0A2E6E), Color(0xFF0284C7)))
        key.contains("huawei") -> Brush.linearGradient(listOf(Color(0xFFDC1C2E), Color(0xFF991B1B)))
        key.contains("zte") -> Brush.linearGradient(listOf(Color(0xFF0077D4), Color(0xFF004C97)))
        key.contains("fiberhome") -> Brush.linearGradient(listOf(Color(0xFF00A3E0), Color(0xFF0B4F9C)))
        key.contains("nokia") -> Brush.linearGradient(listOf(Color(0xFF005AFF), Color(0xFF124191)))
        key.contains("tp-link") || key.contains("tplink") -> Brush.linearGradient(listOf(Color(0xFF22B8CF), Color(0xFF0891B2)))
        key.contains("gpon") -> Brush.linearGradient(listOf(Color(0xFF1E3A8A), Color(0xFF06B6D4)))
        else -> Brush.linearGradient(listOf(NcColors.ElectricBlue, NcColors.RoyalViolet))
    }
    val borderColor = when {
        key.contains("huawei") -> Color(0xFFFF8A8A).copy(alpha = 0.45f)
        key.contains("tp-link") || key.contains("tplink") -> Color(0xFF99F6E4).copy(alpha = 0.5f)
        else -> Color.White.copy(alpha = 0.24f)
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgBrush)
            .border(1.dp, borderColor, RoundedCornerShape(cornerRadius)),
        contentAlignment = Alignment.Center
    ) {
        when {
            key == "demo" -> {
                Icon(
                    imageVector = Icons.Rounded.Science,
                    contentDescription = "Demo",
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
            key.contains("huawei") -> {
                // Iconic 8-petal Huawei fan mark + tiny wordmark on larger avatars
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Canvas(modifier = Modifier.size(if (size >= 48.dp) size * 0.50f else size * 0.62f)) {
                        val w = this.size.width
                        val h = this.size.height
                        val pivot = Offset(w / 2f, h * 0.90f)
                        val angles = listOf(-66f, -44f, -22f, -10f, 10f, 22f, 44f, 66f)
                        val scales = listOf(0.56f, 0.72f, 0.88f, 0.98f, 0.98f, 0.88f, 0.72f, 0.56f)
                        angles.forEachIndexed { idx, deg ->
                            val petalH = h * 0.78f * scales[idx]
                            val petalW = w * 0.135f
                            rotate(degrees = deg, pivot = pivot) {
                                val path = Path().apply {
                                    moveTo(pivot.x, pivot.y)
                                    cubicTo(
                                        pivot.x - petalW * 0.9f, pivot.y - petalH * 0.45f,
                                        pivot.x - petalW * 0.7f, pivot.y - petalH,
                                        pivot.x, pivot.y - petalH
                                    )
                                    cubicTo(
                                        pivot.x + petalW * 0.7f, pivot.y - petalH,
                                        pivot.x + petalW * 0.9f, pivot.y - petalH * 0.45f,
                                        pivot.x, pivot.y
                                    )
                                    close()
                                }
                                drawPath(path = path, color = Color.White)
                            }
                        }
                    }
                    if (size >= 48.dp) {
                        Spacer(Modifier.height(1.dp))
                        Text(
                            text = "HUAWEI",
                            color = Color.White,
                            fontSize = (size.value * 0.125f).sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.6.sp,
                            maxLines = 1
                        )
                    }
                }
            }
            key.contains("zyxel") -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "ZYXEL",
                        color = Color.White,
                        fontSize = (size.value * 0.21f).sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.6.sp,
                        maxLines = 1
                    )
                    Canvas(
                        modifier = Modifier
                            .width(size * 0.64f)
                            .height(size * 0.14f)
                    ) {
                        val path = Path().apply {
                            moveTo(0f, this@Canvas.size.height * 0.65f)
                            quadraticTo(
                                this@Canvas.size.width * 0.5f, -this@Canvas.size.height * 0.35f,
                                this@Canvas.size.width, this@Canvas.size.height * 0.45f
                            )
                        }
                        drawPath(
                            path = path,
                            color = Color(0xFF38BDF8),
                            style = Stroke(width = this@Canvas.size.height * 0.48f, cap = StrokeCap.Round)
                        )
                    }
                }
            }
            key.contains("zte") -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = "ZTE",
                        color = Color.White,
                        fontSize = (size.value * 0.30f).sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.2.sp,
                        maxLines = 1
                    )
                    Box(
                        modifier = Modifier
                            .width(size * 0.56f)
                            .height(2.5.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF38BDF8))
                    )
                }
            }
            key.contains("nokia") -> {
                Text(
                    text = "NOKIA",
                    color = Color.White,
                    fontSize = (size.value * 0.215f).sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.9.sp,
                    maxLines = 1
                )
            }
            key.contains("fiberhome") -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Canvas(modifier = Modifier.size(size * 0.40f)) {
                        val sw = this.size.minDimension * 0.16f
                        drawArc(
                            color = Color.White,
                            startAngle = -145f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(sw, sw),
                            size = Size(this.size.width - sw * 2, this.size.height - sw * 2),
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = Color(0xFF7DD3FC),
                            startAngle = -135f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(this.size.width * 0.26f, this.size.height * 0.36f),
                            size = Size(this.size.width * 0.48f, this.size.height * 0.48f),
                            style = Stroke(width = sw * 0.9f, cap = StrokeCap.Round)
                        )
                        drawCircle(
                            color = Color(0xFFFF8A00),
                            radius = sw * 0.65f,
                            center = Offset(this.size.width / 2f, this.size.height * 0.78f)
                        )
                    }
                    Text(
                        text = "FH",
                        color = Color.White,
                        fontSize = (size.value * 0.19f).sp,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                }
            }
            key.contains("tp-link") || key.contains("tplink") -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Canvas(modifier = Modifier.size(size * 0.42f)) {
                        val sw = this.size.minDimension * 0.20f
                        drawArc(
                            color = Color.White,
                            startAngle = -180f,
                            sweepAngle = 210f,
                            useCenter = false,
                            topLeft = Offset(sw / 2f, sw / 2f),
                            size = Size(this.size.width - sw, this.size.height - sw),
                            style = Stroke(width = sw, cap = StrokeCap.Round)
                        )
                        drawCircle(
                            color = Color.White,
                            radius = sw * 0.65f,
                            center = Offset(this.size.width * 0.56f, this.size.height * 0.56f)
                        )
                    }
                    Text(
                        text = "tp-link",
                        color = Color.White,
                        fontSize = (size.value * 0.145f).sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
            }
            key.contains("gpon") -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Router,
                        contentDescription = "GPON",
                        tint = Color.White,
                        modifier = Modifier.size(size * 0.40f)
                    )
                    Text(
                        text = "GPON",
                        color = Color(0xFF67E8F9),
                        fontSize = (size.value * 0.165f).sp,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 0.4.sp,
                        maxLines = 1
                    )
                }
            }
            else -> {
                Icon(
                    imageVector = Icons.Rounded.Router,
                    contentDescription = brand,
                    tint = Color.White,
                    modifier = Modifier.size(size * 0.52f)
                )
            }
        }
    }
}

@Composable
fun DarkPalettePickerDialog(
    selected: com.personal.netcontrol.ui.theme.DarkThemePalette,
    isDarkMode: Boolean,
    onSelect: (com.personal.netcontrol.ui.theme.DarkThemePalette) -> Unit,
    onDismiss: () -> Unit
) {
    val nc = LocalNcColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = nc.cardElevatedColor,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(Icons.Rounded.Palette, null, tint = NcColors.SkyBlue)
                Text("ألوان الوضع الليلي", color = nc.textPrimary, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    if (isDarkMode) "اختر ثيم الألوان المفضل أو فعّل التغيير التلقائي:"
                    else "اختيار أي لون سيفعّل الوضع الليلي تلقائياً:",
                    color = nc.textSecondary,
                    fontSize = 12.sp
                )
                com.personal.netcontrol.ui.theme.DarkThemePalette.entries.forEach { palette ->
                    val isActive = isDarkMode && palette == selected
                    val swatchBrush = if (palette == com.personal.netcontrol.ui.theme.DarkThemePalette.AUTO_SHIFT) {
                        Brush.sweepGradient(
                            listOf(
                                Color(0xFF3B82F6),
                                Color(0xFF06B6D4),
                                Color(0xFF10B981),
                                Color(0xFFF59E0B),
                                Color(0xFFF43F5E),
                                Color(0xFF8B5CF6),
                                Color(0xFF3B82F6)
                            )
                        )
                    } else {
                        Brush.linearGradient(listOf(palette.primary, palette.secondary))
                    }
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelect(palette) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isActive) palette.primary.copy(alpha = 0.18f) else nc.cardColor,
                        border = BorderStroke(
                            if (isActive) 1.5.dp else 1.dp,
                            if (isActive) palette.primary else nc.cardBorderColor.copy(alpha = 0.65f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(swatchBrush)
                                    .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (palette == com.personal.netcontrol.ui.theme.DarkThemePalette.AUTO_SHIFT) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else if (isActive) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = palette.labelAr,
                                    color = nc.textPrimary,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = palette.subtitleAr,
                                    color = nc.textSecondary,
                                    fontSize = 11.sp
                                )
                            }
                            if (isActive) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = palette.sky,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("تم", color = NcColors.SkyBlue, fontWeight = FontWeight.Bold)
            }
        }
    )
}

/**
 * Ultra-fast 120Hz ambient glowing orbs baked ONCE into a tiny 144x288 texture per palette change.
 * Hardware bilinear upscaling eliminates banding while dropping GPU cost from 3 full-screen shaders
 * to a single ~0.05ms textured quad blit.
 */
@Composable
fun GlassAmbientBackdrop(modifier: Modifier = Modifier) {
    val nc = LocalNcColors.current
    val orbBitmap = remember(nc.orbPrimary, nc.orbSecondary, nc.orbAccent, nc.isDark, nc.orbStrength) {
        val bw = 144
        val bh = 288
        val img = ImageBitmap(bw, bh)
        val canvas = ComposeCanvas(img)
        val sz = Size(bw.toFloat(), bh.toFloat())
        val strength = nc.orbStrength.coerceIn(0f, 1f)
        val orbAlpha = (if (nc.isDark) 0.08f else 0.06f) + strength * (if (nc.isDark) 0.30f else 0.18f)
        val accentAlpha = (if (nc.isDark) 0.05f else 0.04f) + strength * (if (nc.isDark) 0.22f else 0.14f)
        val paint = Paint()

        fun drawOrb(color: Color, cx: Float, cy: Float, radius: Float) {
            val center = Offset(cx, cy)
            val brush = Brush.radialGradient(
                colors = listOf(color, Color.Transparent),
                center = center,
                radius = radius
            ) as androidx.compose.ui.graphics.ShaderBrush
            brush.applyTo(sz, paint, 1f)
            canvas.drawCircle(center, radius, paint)
        }

        drawOrb(nc.orbPrimary.copy(alpha = orbAlpha), bw * 0.15f, bh * 0.12f, bw * 0.72f)
        drawOrb(nc.orbSecondary.copy(alpha = orbAlpha), bw * 0.88f, bh * 0.42f, bw * 0.68f)
        drawOrb(nc.orbAccent.copy(alpha = accentAlpha), bw * 0.30f, bh * 0.88f, bw * 0.66f)
        img
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        drawImage(
            image = orbBitmap,
            dstSize = IntSize(size.width.toInt().coerceAtLeast(1), size.height.toInt().coerceAtLeast(1)),
            filterQuality = FilterQuality.Low
        )
    }
}




