package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val FreecodeDarkColorScheme = darkColorScheme(
    primary = VioletGlow500,
    onPrimary = Slate50,
    primaryContainer = Navy800,
    onPrimaryContainer = VioletGlow300,
    secondary = Electric400,
    onSecondary = Obsidian,
    secondaryContainer = Navy850,
    onSecondaryContainer = Electric300,
    tertiary = Emerald400,
    onTertiary = Obsidian,
    tertiaryContainer = Emerald950,
    onTertiaryContainer = Emerald300,
    background = Obsidian,
    onBackground = Slate100,
    surface = Navy950,
    onSurface = Slate100,
    surfaceVariant = Navy900,
    onSurfaceVariant = Slate300,
    surfaceContainerLowest = Obsidian,
    surfaceContainerLow = Navy950,
    surfaceContainer = Navy900,
    surfaceContainerHigh = Navy850,
    surfaceContainerHighest = Navy800,
    outline = IndigoBorder,
    outlineVariant = Navy700,
    error = Rose400,
    onError = Obsidian,
    errorContainer = Rose950,
    onErrorContainer = Rose300
)

val FreecodeShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun FreecodeAiTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = FreecodeDarkColorScheme,
        typography = FreecodeTypography,
        shapes = FreecodeShapes,
        content = content
    )
}
