package com.kraft.mobile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.BoxCollider
import com.kraft.mobile.editor.PrimitiveKind
import com.kraft.mobile.editor.RigidBody
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3

@Composable
internal fun PhysicsInspector(
    obj: SceneObject,
    sceneRevision: Int,
    onApply: (String, RigidBody?, BoxCollider?) -> Unit,
) {
    val initialCollider = obj.boxCollider ?: BoxCollider(
        size = if (obj.primitive == PrimitiveKind.PLANE) Vec3(1f, 0.05f, 1f) else Vec3(1f, 1f, 1f),
    )
    var hasBody by remember(obj.id, sceneRevision) { mutableStateOf(obj.rigidBody != null) }
    var hasCollider by remember(obj.id, sceneRevision) { mutableStateOf(obj.boxCollider != null) }
    var mass by remember(obj.id, sceneRevision) { mutableStateOf((obj.rigidBody?.mass ?: 1f).asText()) }
    var useGravity by remember(obj.id, sceneRevision) { mutableStateOf(obj.rigidBody?.useGravity ?: true) }
    var isKinematic by remember(obj.id, sceneRevision) { mutableStateOf(obj.rigidBody?.isKinematic ?: false) }
    var sx by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.size.x.asText()) }
    var sy by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.size.y.asText()) }
    var sz by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.size.z.asText()) }
    var cx by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.center.x.asText()) }
    var cy by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.center.y.asText()) }
    var cz by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.center.z.asText()) }
    var isTrigger by remember(obj.id, sceneRevision) { mutableStateOf(initialCollider.isTrigger) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("PHYSIQUE · runtime C++", color = StudioText, fontSize = 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = hasBody, onCheckedChange = { hasBody = it })
            Text("RigidBody", color = StudioText, fontSize = 11.sp)
            Spacer(Modifier.width(12.dp))
            Checkbox(checked = hasCollider, onCheckedChange = { hasCollider = it })
            Text("BoxCollider", color = StudioText, fontSize = 11.sp)
        }
        if (hasBody) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = mass,
                    onValueChange = { incoming ->
                        if (incoming.length <= 12 && incoming.all { it.isDigit() || it in ".-" }) mass = incoming
                    },
                    modifier = Modifier.width(112.dp),
                    label = { Text("Masse kg") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useGravity, onCheckedChange = { useGravity = it })
                    Text("Gravité", color = StudioMuted, fontSize = 10.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isKinematic, onCheckedChange = { isKinematic = it })
                    Text("Cinématique", color = StudioMuted, fontSize = 10.sp)
                }
            }
        }
        if (hasCollider) {
            AxisFieldRow("Taille", sx, { sx = it }, sy, { sy = it }, sz, { sz = it })
            AxisFieldRow("Centre", cx, { cx = it }, cy, { cy = it }, cz, { cz = it })
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isTrigger, onCheckedChange = { isTrigger = it })
                Text("Déclencheur (sans réponse physique)", color = StudioMuted, fontSize = 10.sp)
            }
        }
        CompactButton("Appliquer physique", onClick = {
            val body = if (hasBody) {
                RigidBody(
                    mass = (mass.toFloatOrNull() ?: obj.rigidBody?.mass ?: 1f).coerceIn(0.001f, 1_000_000f),
                    useGravity = useGravity,
                    isKinematic = isKinematic,
                    velocity = obj.rigidBody?.velocity?.copy() ?: Vec3(),
                )
            } else null
            val collider = if (hasCollider) {
                BoxCollider(
                    size = Vec3(
                        (sx.toFloatOrNull() ?: initialCollider.size.x).coerceIn(0.01f, 100f),
                        (sy.toFloatOrNull() ?: initialCollider.size.y).coerceIn(0.01f, 100f),
                        (sz.toFloatOrNull() ?: initialCollider.size.z).coerceIn(0.01f, 100f),
                    ),
                    center = Vec3(
                        (cx.toFloatOrNull() ?: initialCollider.center.x).coerceIn(-100f, 100f),
                        (cy.toFloatOrNull() ?: initialCollider.center.y).coerceIn(-100f, 100f),
                        (cz.toFloatOrNull() ?: initialCollider.center.z).coerceIn(-100f, 100f),
                    ),
                    isTrigger = isTrigger,
                )
            } else null
            onApply(obj.id, body, collider)
        }, accent = hasBody || hasCollider)
    }
}

private fun Float.asText(): String =
    if (this % 1f == 0f) toInt().toString() else String.format(java.util.Locale.US, "%.2f", this)
