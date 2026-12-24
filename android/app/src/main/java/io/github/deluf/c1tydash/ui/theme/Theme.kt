package io.github.deluf.c1tydash.ui.theme

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density

/** CarPlay-like dark palette. */
object Dash {
    val Background = Color(0xFF000000)
    val Card = Color(0xFF1C1C1E)
    val CardHigh = Color(0xFF2C2C2E)
    val Track = Color(0xFF3A3A3C)
    val Text = Color.White
    val TextDim = Color(0xFFA1A1A8)
    val Blue = Color(0xFF0A84FF)
    val BlueBright = Color(0xFF2B95FF)
    val Grey = Color(0xFF545458)
    val Green = Color(0xFF30D158)
    val Orange = Color(0xFFFF9F0A)
    val Red = Color(0xFFFF453A)
    val RedDark = Color(0xFF4A1512)
}

/**
 * The layout is designed for the head unit's 1280x720 panel. Pinning the density makes 1 dp equal
 * 1/1280 of the width, whatever density the manufacturer's ROM reports.
 */
@Composable
fun C1tydashTheme(content: @Composable () -> Unit) {
    val window = LocalWindowInfo.current.containerSize
    val scale = minOf(window.width / 1280f, window.height / 720f)
    val density = if (scale > 0) Density(scale, 1f) else LocalDensity.current
    MaterialTheme(colorScheme = darkColorScheme(primary = Dash.Blue, background = Dash.Background)) {
        CompositionLocalProvider(
            LocalDensity provides density,
            LocalContentColor provides Dash.Text,
            content = content,
        )
    }
}
