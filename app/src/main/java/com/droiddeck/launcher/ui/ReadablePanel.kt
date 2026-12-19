package com.droiddeck.launcher.ui

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

internal fun readablePanelText(background: Color, preferred: Color): Color {
    val surface = background.copy(alpha = 1f)
    val base = surface.luminance() + 0.05f
    val text = preferred.compositeOver(surface).luminance() + 0.05f
    if (maxOf(base, text) / minOf(base, text) >= 4.5f) return preferred
    return if (base / 0.05f >= 1.05f / base) Color.Black else Color.White
}

@Composable
internal fun ReadablePanel(content: @Composable () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val foreground = readablePanelText(colors.surface, colors.onSurface)
    val secondary = readablePanelText(colors.surface, colors.onSurfaceVariant)
    MaterialTheme(colorScheme = colors.copy(onSurface = foreground, onSurfaceVariant = secondary,
        onPrimary = readablePanelText(colors.primary, colors.onPrimary))) {
        CompositionLocalProvider(LocalContentColor provides foreground, content = content)
    }
}
