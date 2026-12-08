package com.openjarvis.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VoidColor {
    val Void950 = Color(0xFF080B14)
    val Void900 = Color(0xFF0D1220)
    val Void800 = Color(0xFF151D30)
    val Void700 = Color(0xFF202B42)
    val Void600 = Color(0xFF2C3A55)
    val TextPrimary = Color(0xFFF4F6FC)
    val TextSecondary = Color(0xFF9AA7BD)
    val TextDisabled = Color(0xFF65718A)
    val Violet = Color(0xFF8B5CF6)
    val VioletDim = Color(0xFF5B3AA8)
    val Cyan = Color(0xFF22D3EE)
    val Green = Color(0xFF34D399)
    val Amber = Color(0xFFFBBF24)
    val Red = Color(0xFFFB7185)
    val BorderGlow = Color(0x668B5CF6)
    val BorderSubtle = Color(0x332D3A55)
}

private val JarvisDarkScheme = darkColorScheme(
    primary = VoidColor.Violet,
    secondary = VoidColor.Cyan,
    background = VoidColor.Void950,
    surface = VoidColor.Void900,
    onPrimary = Color.White,
    onSecondary = VoidColor.Void950,
    onBackground = VoidColor.TextPrimary,
    onSurface = VoidColor.TextPrimary
)

@Composable
fun OpenJarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkScheme,
        typography = MaterialTheme.typography,
        content = content
    )
}
