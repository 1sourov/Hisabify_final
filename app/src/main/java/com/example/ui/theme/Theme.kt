package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape

private val RetailerLightScheme = lightColorScheme(
    primary = AgroGreenPrimary,
    onPrimary = PureWhite,
    primaryContainer = AgroGreenContainer,
    onPrimaryContainer = AgroGreenOnContainer,
    secondary = InkBlack,
    onSecondary = PureWhite,
    secondaryContainer = SlateBorder,
    onSecondaryContainer = InkBlack,
    tertiary = AgroGreenDark,
    onTertiary = PureWhite,
    background = SoftPaper,
    onBackground = InkBlack,
    surface = PureWhite,
    onSurface = InkBlack,
    surfaceVariant = ColorTokens.RetailerSurfaceVariant,
    onSurfaceVariant = MutedSlate,
    outline = SlateBorder,
    error = DueRed,
    onError = PureWhite,
    errorContainer = DueRedBg,
    onErrorContainer = DueRed
)

private val RetailerDarkScheme = darkColorScheme(
    primary = AgroGreenContainer,
    onPrimary = AgroGreenDark,
    primaryContainer = AgroGreenPrimary,
    onPrimaryContainer = PureWhite,
    secondary = PureWhite,
    onSecondary = InkBlack,
    background = InkBlack,
    onBackground = PureWhite,
    surface = CharcoalSurface,
    onSurface = PureWhite,
    surfaceVariant = ColorTokens.RetailerDarkVariant,
    onSurfaceVariant = SlateBorder,
    outline = ColorTokens.RetailerDarkOutline,
    error = DueRedBg,
    onError = DueRed
)

private val AdminLightScheme = lightColorScheme(
    primary = AdminBluePrimary,
    onPrimary = PureWhite,
    primaryContainer = AdminBlueContainer,
    onPrimaryContainer = AdminBlueOnContainer,
    secondary = AdminBlueDark,
    onSecondary = PureWhite,
    secondaryContainer = AdminBlueContainer,
    onSecondaryContainer = AdminBlueOnContainer,
    background = AdminSurface,
    onBackground = InkBlack,
    surface = PureWhite,
    onSurface = InkBlack,
    surfaceVariant = ColorTokens.AdminSurfaceVariant,
    onSurfaceVariant = MutedSlate,
    outline = ColorTokens.AdminOutline,
    error = DueRed,
    onError = PureWhite,
    errorContainer = DueRedBg,
    onErrorContainer = DueRed
)

private object ColorTokens {
    val RetailerSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFEEF3EF)
    val RetailerDarkVariant = androidx.compose.ui.graphics.Color(0xFF252B28)
    val RetailerDarkOutline = androidx.compose.ui.graphics.Color(0xFF3A423D)
    val AdminSurfaceVariant = androidx.compose.ui.graphics.Color(0xFFE8F0FA)
    val AdminOutline = androidx.compose.ui.graphics.Color(0xFFC7D9F0)
}

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun HisabKhataTheme(
    isAdminMode: Boolean = false,
    darkTheme: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        isAdminMode -> AdminLightScheme
        darkTheme -> RetailerDarkScheme
        else -> RetailerLightScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content
    )
}
