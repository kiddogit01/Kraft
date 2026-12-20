package com.kraft.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.KraftProject

/**
 * Viewport overlay layer: empty-scene hint, runtime/render error banner and the
 * persistent gesture hint chip. Drawn above the Filament surface inside a Box.
 */
@Composable
internal fun BoxScope.ViewportOverlay(
    project: KraftProject,
    isPreview: Boolean,
    errorMessage: String?,
) {
    if (project.objects.isEmpty() && errorMessage == null) {
        Column(
            Modifier.align(Alignment.Center)
                .clip(RoundedCornerShape(14.dp))
                .background(StudioPanel.copy(alpha = 0.94f))
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Scène vide", color = StudioText, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
            Spacer(Modifier.height(6.dp))
            Text("Ajoute un objet pour commencer ton jeu.", color = StudioMuted, fontSize = 12.sp)
        }
    }
    errorMessage?.let { message ->
        Text(
            message,
            modifier = Modifier.align(Alignment.Center).padding(16.dp)
                .clip(RoundedCornerShape(12.dp)).background(Color(0xFF512A35)).padding(14.dp),
            color = StudioText,
        )
    }
    Text(
        if (isPreview) "APERÇU PLAY · Lua + physique C++" else "VUE 3D · glisser pour orbiter · pincer pour zoomer",
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            .clip(RoundedCornerShape(10.dp)).background(StudioPanel.copy(alpha = 0.9f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        color = StudioMuted,
        fontSize = 10.sp,
    )
}
