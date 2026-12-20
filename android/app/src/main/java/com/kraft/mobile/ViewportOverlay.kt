package com.kraft.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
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
 * Viewport overlay layer: empty-scene hint, runtime/render error banner, render
 * diagnostics chip (surface/moteur/image) and the persistent gesture hint chip.
 * Drawn above the Filament surface inside a Box — Android composites siblings
 * over a punch-hole SurfaceView, per the SurfaceView documentation.
 */
@Composable
internal fun BoxScope.ViewportOverlay(
    project: KraftProject,
    isPreview: Boolean,
    errorMessage: String?,
    status: FilamentSceneController.ViewportStatus? = null,
    onRetry: (() -> Unit)? = null,
) {
    status?.let { current ->
        val surfaceMark = if (current.surfaceAttached) "surface ✓" else "surface ✗"
        val engineMark = if (current.engineReady) "moteur ✓" else "moteur ✗"
        val imageMark = if (current.imageRendered) "image ✓" else "image ✗"
        val needsRetry = !current.surfaceAttached || !current.engineReady || !current.imageRendered
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StudioPanel.copy(alpha = 0.9f))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "$surfaceMark · $engineMark · $imageMark",
                color = if (current.imageRendered) StudioMuted else Color(0xFFFFB86B),
                fontSize = 9.sp,
            )
            if (needsRetry && onRetry != null) {
                Spacer(Modifier.width(6.dp))
                Text(
                    "Réessayer",
                    color = StudioAccent,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clip(RoundedCornerShape(6.dp))
                        .background(StudioAccent.copy(alpha = 0.15f))
                        .clickable { onRetry() }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
    }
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
