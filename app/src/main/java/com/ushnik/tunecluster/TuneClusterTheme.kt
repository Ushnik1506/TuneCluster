package com.ushnik.tunecluster

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val ObsidianBg = Color(0xFF0E0E16)
val CardSurface = Color(0xFF181826)
val CardSurfaceAlt = Color(0xFF222236)
val NeonGreen = Color(0xFF1ED760)
val ElectricPurple = Color(0xFFA855F7)
val CyberCyan = Color(0xFF38BDF8)
val WarmAmber = Color(0xFFFBBF24)
val NeonPink = Color(0xFFF472B6)
val MintTeal = Color(0xFF34D399)

val ClusterAccentColors = listOf(
    NeonGreen,
    ElectricPurple,
    CyberCyan,
    WarmAmber,
    NeonPink,
    MintTeal
)

private val TuneClusterDarkColors = darkColorScheme(
    primary = NeonGreen,
    onPrimary = Color(0xFF06210E),
    primaryContainer = Color(0xFF123822),
    onPrimaryContainer = NeonGreen,
    secondary = ElectricPurple,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2E1A47),
    onSecondaryContainer = Color(0xFFE9D5FF),
    background = ObsidianBg,
    onBackground = Color(0xFFF3F4F6),
    surface = CardSurface,
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = CardSurfaceAlt,
    onSurfaceVariant = Color(0xFF9CA3AF),
    outline = Color(0xFF374151)
)

@Composable
fun TuneClusterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TuneClusterDarkColors,
        content = content
    )
}