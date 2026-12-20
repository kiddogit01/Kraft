package com.kraft.mobile

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.BoxCollider
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.RigidBody
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3

/**
 * Bottom editing panel: object hierarchy (selection) + inspector for the
 * selected object. Portrait phones get a compact height; larger screens more.
 */
@Composable
internal fun EditorPanel(
    project: KraftProject,
    selectedId: String?,
    sceneRevision: Int,
    onSelect: (String) -> Unit,
    onApply: (String, String, Vec3, Vec3, Vec3, Float, Float, Float) -> Unit,
    onColor: (String, Int) -> Unit,
    onPhysics: (String, RigidBody?, BoxCollider?) -> Unit,
    onScript: (String, String?) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    val compactHeight = LocalConfiguration.current.screenHeightDp < 500
    Column(
        Modifier.fillMaxWidth().heightIn(
            min = if (compactHeight) 140.dp else 230.dp,
            max = if (compactHeight) 250.dp else 380.dp,
        ).background(StudioPanel).verticalScroll(rememberScrollState()).padding(bottom = 12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 14.dp, end = 12.dp, top = 12.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("HIÉRARCHIE", color = StudioText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(8.dp))
            Text("${project.objects.size} objets", color = StudioMuted, fontSize = 10.sp)
        }
        if (project.objects.isEmpty()) {
            Text(
                "Ajoute une primitive ou importe un modèle GLB autonome depuis la barre d'outils.",
                color = StudioMuted,
                fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            )
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth().height(62.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                items(project.objects, key = { it.id }) { obj ->
                    val selected = obj.id == selectedId
                    Surface(
                        modifier = Modifier.height(52.dp).clickable { onSelect(obj.id) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) Color(0xFF31405B) else StudioPanelRaised,
                        border = if (selected) BorderStroke(1.dp, StudioAccent) else null,
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.Center) {
                            Text(obj.name, color = StudioText, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                objectSummary(obj),
                                color = StudioMuted,
                                fontSize = 9.sp,
                            )
                        }
                    }
                }
            }
        }

        val selected = project.objects.firstOrNull { it.id == selectedId }
        if (selected != null) {
            ObjectInspector(
                obj = selected,
                sceneRevision = sceneRevision,
                onApply = onApply,
                onColor = onColor,
                onPhysics = onPhysics,
                onScript = onScript,
                onDuplicate = onDuplicate,
                onDelete = onDelete,
            )
        }
    }
}

private fun objectSummary(obj: SceneObject): String =
    (if (obj.modelAsset != null) "Modèle GLB" else obj.primitive.label) +
        (if (obj.spinDegreesPerSecond != 0f) " · Spin" else "") +
        (if (obj.rigidBody != null) " · Body" else "") +
        (if (obj.boxCollider != null) " · Box" else "") +
        (if (obj.scriptSource != null) " · Lua" else "")
