package com.dan1eidtj.mayas.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.dan1eidtj.mayas.core.ui.theme.MayasTheme

object MayasColors {
    val Bg: Color @Composable get() = MayasTheme.Background
    val Card: Color @Composable get() = MayasTheme.Surface
    val Accent: Color @Composable get() = MayasTheme.Accent
    val Accent2: Color @Composable get() = MayasTheme.AccentLight
    val Text: Color @Composable get() = MayasTheme.TextPrimary
    val SubText: Color @Composable get() = MayasTheme.TextSecondary
}

@Composable
fun Modifier.mayasCard(): Modifier {
    val surface = MayasTheme.Surface
    val elevatedSurface = MayasTheme.ElevatedSurface
    return this
        .clip(RoundedCornerShape(26.dp))
        .background(Brush.verticalGradient(listOf(elevatedSurface, surface)))
}
