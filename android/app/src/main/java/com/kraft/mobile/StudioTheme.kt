package com.kraft.mobile

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/**
 * Shared dark studio palette. Every editor panel draws from these tokens so the
 * phone and tablet layouts stay visually identical.
 */
internal val StudioBackground = Color(0xFF0D1019)
internal val StudioPanel = Color(0xFF171D2A)
internal val StudioPanelRaised = Color(0xFF20283A)
internal val StudioText = Color(0xFFE1E7F2)
internal val StudioMuted = Color(0xFFA4AEC2)
internal val StudioAccent = Color(0xFF83A9FF)

internal fun kraftStudioColorScheme() = darkColorScheme(
    primary = Color(0xFF83A9FF),
    onPrimary = Color(0xFF111826),
    secondary = Color(0xFF54C791),
    background = Color(0xFF0D1019),
    surface = Color(0xFF171D2A),
    onSurface = Color(0xFFE1E7F2),
)
