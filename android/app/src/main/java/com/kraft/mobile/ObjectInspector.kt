package com.kraft.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.BoxCollider
import com.kraft.mobile.editor.RigidBody
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3

internal const val MAX_LUA_SOURCE_BYTES = 64 * 1024

private val DefaultLuaScript = """
    function on_update(dt)
        kraft.rotate(0, 90 * dt, 0)
    end
""".trimIndent()

private val ObjectPalette = listOf(
    0xFFE87030.toInt(),
    0xFF4D9EFF.toInt(),
    0xFF54C791.toInt(),
    0xFFE6EAF2.toInt(),
    0xFFFFD166.toInt(),
)

/** Property inspector for the selected object: transform, material, script, physics. */
@Composable
internal fun ObjectInspector(
    obj: SceneObject,
    sceneRevision: Int,
    onApply: (String, String, Vec3, Vec3, Vec3, Float, Float, Float) -> Unit,
    onColor: (String, Int) -> Unit,
    onPhysics: (String, RigidBody?, BoxCollider?) -> Unit,
    onScript: (String, String?) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
) {
    var name by remember(obj.id, sceneRevision) { mutableStateOf(obj.name) }
    var px by remember(obj.id, sceneRevision) { mutableStateOf(obj.position.x.asText()) }
    var py by remember(obj.id, sceneRevision) { mutableStateOf(obj.position.y.asText()) }
    var pz by remember(obj.id, sceneRevision) { mutableStateOf(obj.position.z.asText()) }
    var rx by remember(obj.id, sceneRevision) { mutableStateOf(obj.rotationDegrees.x.asText()) }
    var ry by remember(obj.id, sceneRevision) { mutableStateOf(obj.rotationDegrees.y.asText()) }
    var rz by remember(obj.id, sceneRevision) { mutableStateOf(obj.rotationDegrees.z.asText()) }
    var sx by remember(obj.id, sceneRevision) { mutableStateOf(obj.scale.x.asText()) }
    var sy by remember(obj.id, sceneRevision) { mutableStateOf(obj.scale.y.asText()) }
    var sz by remember(obj.id, sceneRevision) { mutableStateOf(obj.scale.z.asText()) }
    var spin by remember(obj.id, sceneRevision) { mutableStateOf(obj.spinDegreesPerSecond.asText()) }
    var metallic by remember(obj.id, sceneRevision) { mutableStateOf(obj.metallicFactor) }
    var roughness by remember(obj.id, sceneRevision) { mutableStateOf(obj.roughnessFactor) }
    var scriptSource by remember(obj.id, obj.scriptSource) { mutableStateOf(obj.scriptSource ?: "") }
    val scriptSourceBytes = scriptSource.toByteArray(Charsets.UTF_8).size
    val scriptSourceValid = '\u0000' !in scriptSource && scriptSourceBytes <= MAX_LUA_SOURCE_BYTES

    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text("INSPECTEUR · ${obj.name}", color = StudioText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(48) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            label = { Text("Nom de l'objet") },
            singleLine = true,
        )
        AxisFieldRow("Position", px, { px = it }, py, { py = it }, pz, { pz = it })
        AxisFieldRow("Rotation °", rx, { rx = it }, ry, { ry = it }, rz, { rz = it })
        AxisFieldRow("Échelle", sx, { sx = it }, sy, { sy = it }, sz, { sz = it })
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Comportement", color = StudioMuted, fontSize = 10.sp)
            OutlinedTextField(
                value = spin,
                onValueChange = { spin = it },
                modifier = Modifier.width(108.dp).heightIn(min = 52.dp),
                label = { Text("Spin °/s") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            )
            Text("0 = aucun", color = StudioMuted, fontSize = 10.sp)
        }
        if (obj.modelAsset == null) {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                ObjectPalette.forEach { colorValue ->
                    val chosen = obj.color == colorValue
                    Box(
                        Modifier.size(31.dp).clip(CircleShape).background(Color(colorValue))
                            .border(if (chosen) 2.dp else 1.dp, if (chosen) StudioText else StudioMuted, CircleShape)
                            .clickable { onColor(obj.id, colorValue) },
                    )
                }
                Text("Couleur du rendu", color = StudioMuted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterVertically).padding(start = 3.dp))
            }
        } else {
            Text("Modèle GLB autonome · matériaux et animations glTF conservés.", color = StudioMuted, fontSize = 10.sp)
        }
        if (obj.modelAsset == null) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("SURFACE PBR · modifie les paramètres du matériau", color = StudioMuted, fontSize = 10.sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Métallique ${metallic.asText()}", color = StudioMuted, fontSize = 10.sp, modifier = Modifier.width(112.dp))
                    Slider(value = metallic, onValueChange = { metallic = it }, valueRange = 0f..1f)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Rugosité ${roughness.asText()}", color = StudioMuted, fontSize = 10.sp, modifier = Modifier.width(112.dp))
                    Slider(value = roughness, onValueChange = { roughness = it }, valueRange = 0f..1f)
                }
            }
        }
        if (obj.scriptSource == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("SCRIPT LUA · comportement par objet", color = StudioMuted, fontSize = 10.sp, modifier = Modifier.weight(1f))
                CompactButton("Ajouter Lua", onClick = { onScript(obj.id, DefaultLuaScript) }, accent = true)
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("ÉDITEUR LUA · on_start() et on_update(dt)", color = StudioMuted, fontSize = 10.sp)
                OutlinedTextField(
                    value = scriptSource,
                    onValueChange = { incoming ->
                        if (incoming.length <= MAX_LUA_SOURCE_BYTES) scriptSource = incoming
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 130.dp, max = 240.dp),
                    label = { Text("Code Lua") },
                    textStyle = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = StudioText),
                    minLines = 6,
                    maxLines = 12,
                )
                Text(
                    if (scriptSourceValid) "$scriptSourceBytes / $MAX_LUA_SOURCE_BYTES octets · limite 50 000 instructions par appel"
                    else "Le script doit rester sous 64 Kio et ne pas contenir de caractère nul.",
                    color = if (scriptSourceValid) StudioMuted else Color(0xFFFF7777),
                    fontSize = 9.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CompactButton(
                        "Enregistrer Lua",
                        onClick = { onScript(obj.id, scriptSource) },
                        enabled = scriptSourceValid,
                        accent = true,
                    )
                    CompactButton("Retirer Lua", onClick = { onScript(obj.id, null) })
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CompactButton(
                "Appliquer",
                onClick = {
                    onApply(
                        obj.id,
                        name,
                        Vec3(px.toFloatOrNull() ?: obj.position.x, py.toFloatOrNull() ?: obj.position.y, pz.toFloatOrNull() ?: obj.position.z),
                        Vec3(rx.toFloatOrNull() ?: obj.rotationDegrees.x, ry.toFloatOrNull() ?: obj.rotationDegrees.y, rz.toFloatOrNull() ?: obj.rotationDegrees.z),
                        Vec3(sx.toFloatOrNull() ?: obj.scale.x, sy.toFloatOrNull() ?: obj.scale.y, sz.toFloatOrNull() ?: obj.scale.z),
                        spin.toFloatOrNull() ?: obj.spinDegreesPerSecond,
                        metallic,
                        roughness,
                    )
                },
                accent = true,
            )
            CompactButton("Dupliquer", onClick = { onDuplicate(obj.id) })
            CompactButton("Supprimer", onClick = { onDelete(obj.id) })
        }
        Text(
            if (obj.modelAsset != null) {
                "Le modèle importé conserve ses matériaux et ses nœuds glTF; son premier clip d'animation joue dans l'aperçu."
            } else {
                "Spin et Rigidbody/BoxCollider agissent en mode Play; collisions et gravité passent par le runtime natif C++."
            },
            color = StudioMuted,
            fontSize = 10.sp,
        )
        PhysicsInspector(obj, sceneRevision, onPhysics)
    }
}
