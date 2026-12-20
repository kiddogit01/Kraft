package com.kraft.mobile

import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kraft.mobile.editor.BoxCollider
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.PrimitiveKind
import com.kraft.mobile.editor.readImportedGlb
import com.kraft.mobile.editor.RigidBody
import com.kraft.mobile.editor.ProjectStore
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

private val StudioBackground = Color(0xFF0D1019)
private val StudioPanel = Color(0xFF171D2A)
private val StudioPanelRaised = Color(0xFF20283A)
internal val StudioText = Color(0xFFE1E7F2)
internal val StudioMuted = Color(0xFFA4AEC2)
private val StudioAccent = Color(0xFF83A9FF)
private const val MAX_LUA_SOURCE_BYTES = 64 * 1024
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

@Composable
internal fun KraftStudioScreen(
    viewportController: FilamentSceneController,
    initialProject: KraftProject,
    orientationMode: StudioOrientationMode,
    onOrientationModeChange: (StudioOrientationMode) -> Unit,
) {
    val context = LocalContext.current
    var project by remember { mutableStateOf(initialProject) }
    var selectedId by remember { mutableStateOf(project.objects.firstOrNull()?.id) }
    var sceneRevision by remember { mutableIntStateOf(0) }
    var isPreview by remember { mutableStateOf(false) }
    var isDirty by remember { mutableStateOf(false) }
    var showNewProjectDialog by remember { mutableStateOf(false) }
    var showOpenProjectDialog by remember { mutableStateOf(false) }
    var showOrientationDialog by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("Mon jeu") }
    var useStarterScene by remember { mutableStateOf(true) }
    var pendingDelete by remember { mutableStateOf<SceneObject?>(null) }
    var isImportingModel by remember { mutableStateOf(false) }
    val coroutineScope = rememberCoroutineScope()
    val importModelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !isImportingModel) {
            coroutineScope.launch {
                isImportingModel = true
                try {
                    require(project.objects.size < 512) { "La scène a atteint la limite de 512 objets." }
                    val imported = withContext(Dispatchers.IO) { readImportedGlb(context, uri) }
                    val alreadyStored = project.assets.values.sumOf { it.size.toLong() }
                    require(alreadyStored + imported.bytes.size <= 256L * 1024 * 1024) {
                        "Les modèles 3D du projet dépasseraient 256 Mio au total."
                    }
                    val assetName = "${UUID.randomUUID()}.glb"
                    val objectName = imported.displayName.trim().ifBlank { "Modèle 3D" }.take(48)
                    val importedIndex = project.objects.count { it.modelAsset != null }
                    val importPosition = if (project.objects.isEmpty()) Vec3() else {
                        Vec3(1.5f + (importedIndex % 3) * 1.5f, 0f, (importedIndex / 3) * 1.5f)
                    }
                    val obj = SceneObject(
                        name = objectName,
                        primitive = PrimitiveKind.CUBE,
                        position = importPosition,
                        modelAsset = assetName,
                    )
                    project.assets[assetName] = imported.bytes
                    project.objects += obj
                    selectedId = obj.id
                    sceneRevision += 1
                    isDirty = true
                    Toast.makeText(context, "Modèle « $objectName » importé dans la scène.", Toast.LENGTH_SHORT).show()
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    Toast.makeText(context, "Import GLB impossible : ${error.message}", Toast.LENGTH_LONG).show()
                } finally {
                    isImportingModel = false
                }
            }
        }
    }

    SideEffect {
        viewportController.updateScene(project, sceneRevision, isPreview)
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, project.id, sceneRevision) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                runCatching { ProjectStore.save(context, project) }
                    .onSuccess { isDirty = false }
                    .onFailure { error ->
                        Toast.makeText(context, "Autosauvegarde impossible : ${error.message}", Toast.LENGTH_LONG).show()
                    }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun saveProject(showMessage: Boolean = true): Boolean {
        val result = runCatching { ProjectStore.save(context, project) }
        result.onSuccess {
            isDirty = false
            if (showMessage) Toast.makeText(context, "Projet sauvegardé sur cet appareil", Toast.LENGTH_SHORT).show()
        }.onFailure { error ->
            Toast.makeText(context, "Sauvegarde impossible : ${error.message}", Toast.LENGTH_LONG).show()
        }
        return result.isSuccess
    }

    fun replaceProject(next: KraftProject) {
        project = next
        selectedId = next.objects.firstOrNull()?.id
        isPreview = false
        sceneRevision += 1
        isDirty = true
        runCatching { ProjectStore.save(context, next) }
            .onSuccess { isDirty = false }
            .onFailure { error -> Toast.makeText(context, "Projet créé mais non sauvegardé : ${error.message}", Toast.LENGTH_LONG).show() }
    }

    fun addObject(kind: PrimitiveKind) {
        if (project.objects.size >= 512) {
            Toast.makeText(context, "La scène a atteint la limite de 512 objets.", Toast.LENGTH_SHORT).show()
            return
        }
        val nonPlanes = project.objects.count { it.primitive != PrimitiveKind.PLANE }
        val x = when (nonPlanes % 3) {
            0 -> 0f
            1 -> 1.15f
            else -> -1.15f
        }
        val z = (nonPlanes / 3) * 1.15f
        val obj = when (kind) {
            PrimitiveKind.PLANE -> SceneObject(
                name = "Plan ${project.objects.size + 1}",
                primitive = kind,
                position = Vec3(0f, -0.52f, 0f),
                scale = Vec3(3f, 1f, 3f),
                color = AndroidColor.rgb(75, 87, 105),
            )
            PrimitiveKind.CUBE -> SceneObject(
                name = "Cube ${project.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = AndroidColor.rgb(232, 112, 48),
            )
            PrimitiveKind.SPHERE -> SceneObject(
                name = "Sphère ${project.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = AndroidColor.rgb(77, 158, 255),
            )
        }
        project.objects += obj
        selectedId = obj.id
        sceneRevision += 1
        isDirty = true
    }

    Column(Modifier.fillMaxSize().background(StudioBackground)) {
        StudioTopBar(
            projectName = project.name,
            dirty = isDirty,
            onOpen = { showOpenProjectDialog = true },
            onSave = { saveProject() },
        )
        if (!isPreview) {
            Row(
                modifier = Modifier.fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .background(StudioPanel)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompactButton("Nouveau", onClick = {
                    newProjectName = "Mon jeu"
                    useStarterScene = true
                    showNewProjectDialog = true
                })
                CompactButton("+ Cube", onClick = { addObject(PrimitiveKind.CUBE) }, accent = true)
                CompactButton("+ Plan", onClick = { addObject(PrimitiveKind.PLANE) })
                CompactButton("+ Sphère", onClick = { addObject(PrimitiveKind.SPHERE) })
                CompactButton(
                    if (isImportingModel) "Lecture GLB…" else "Importer GLB",
                    onClick = { importModelLauncher.launch(arrayOf("*/*")) },
                    enabled = !isImportingModel,
                )
                CompactButton("Rotation · ${orientationMode.title}", onClick = { showOrientationDialog = true })
                CompactButton("Aperçu ▶", onClick = { isPreview = true }, accent = true)
            }
        } else {
            Row(
                Modifier.fillMaxWidth().background(StudioPanel).padding(8.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                CompactButton("■ Arrêter l’aperçu", onClick = { isPreview = false }, accent = true)
            }
        }

        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).background(StudioBackground),
        ) {
            AndroidView(
                factory = { viewContext -> viewportController.createSurfaceView(viewContext) },
                modifier = Modifier.fillMaxSize(),
            )
            if (project.objects.isEmpty() && viewportController.errorMessage == null) {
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
            viewportController.errorMessage?.let { message ->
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

        if (!isPreview) {
            EditorPanel(
                project = project,
                selectedId = selectedId,
                sceneRevision = sceneRevision,
                onSelect = { selectedId = it },
                onApply = { objectId, name, position, rotation, scale, spin, metallic, roughness ->
                    val obj = project.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                    obj.name = name.trim().ifBlank { obj.name }.take(48)
                    obj.position = position
                    obj.rotationDegrees = rotation
                    obj.scale = Vec3(scale.x.coerceIn(0.01f, 100f), scale.y.coerceIn(0.01f, 100f), scale.z.coerceIn(0.01f, 100f))
                    obj.spinDegreesPerSecond = spin.coerceIn(-1440f, 1440f)
                    obj.metallicFactor = metallic.coerceIn(0f, 1f)
                    obj.roughnessFactor = roughness.coerceIn(0f, 1f)
                    sceneRevision += 1
                    isDirty = true
                },
                onColor = { objectId, color ->
                    project.objects.firstOrNull { it.id == objectId }?.color = color
                    sceneRevision += 1
                    isDirty = true
                },
                onPhysics = { objectId, rigidBody, boxCollider ->
                    val obj = project.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                    obj.rigidBody = rigidBody
                    obj.boxCollider = boxCollider
                    sceneRevision += 1
                    isDirty = true
                },
                onScript = { objectId, source ->
                    val obj = project.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                    if (source != null && ('\u0000' in source || source.toByteArray(Charsets.UTF_8).size > MAX_LUA_SOURCE_BYTES)) {
                        Toast.makeText(context, "Un script Lua est limité à 64 Kio sans caractère nul.", Toast.LENGTH_SHORT).show()
                        return@EditorPanel
                    }
                    if (!source.isNullOrEmpty() && obj.scriptSource.isNullOrEmpty() &&
                        project.objects.count { !it.scriptSource.isNullOrEmpty() } >= 64) {
                        Toast.makeText(context, "La scène est limitée à 64 scripts Lua non vides.", Toast.LENGTH_SHORT).show()
                        return@EditorPanel
                    }
                    obj.scriptSource = source
                    sceneRevision += 1
                    isDirty = true
                },
                onDuplicate = { objectId ->
                    if (project.objects.size >= 512) {
                        Toast.makeText(context, "La scène a atteint la limite de 512 objets.", Toast.LENGTH_SHORT).show()
                        return@EditorPanel
                    }
                    val source = project.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                    val clone = source.copy(
                        id = UUID.randomUUID().toString(),
                        name = "${source.name} copie".take(48),
                        position = source.position.copy(x = source.position.x + 1.1f),
                        rotationDegrees = source.rotationDegrees.copy(),
                        scale = source.scale.copy(),
                        rigidBody = source.rigidBody?.let { it.copy(velocity = it.velocity.copy()) },
                        boxCollider = source.boxCollider?.let { it.copy(size = it.size.copy(), center = it.center.copy()) },
                    )
                    project.objects += clone
                    selectedId = clone.id
                    sceneRevision += 1
                    isDirty = true
                },
                onDelete = { objectId ->
                    pendingDelete = project.objects.firstOrNull { it.id == objectId }
                },
            )
        }
    }

    if (showNewProjectDialog) {
        AlertDialog(
            onDismissRequest = { showNewProjectDialog = false },
            title = { Text("Créer un projet") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newProjectName,
                        onValueChange = { newProjectName = it.take(48) },
                        label = { Text("Nom du projet") },
                        singleLine = true,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = useStarterScene, onCheckedChange = { useStarterScene = it })
                        Text("Charger une scène de départ (sol + objets + rotation)", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (isDirty && !saveProject(showMessage = false)) return@TextButton
                    val name = newProjectName.trim().ifBlank { "Mon jeu" }
                    replaceProject(if (useStarterScene) KraftProject.starter(name) else KraftProject.empty(name))
                    showNewProjectDialog = false
                }) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { showNewProjectDialog = false }) { Text("Annuler") } },
        )
    }

    if (showOpenProjectDialog) {
        val projects = ProjectStore.list(context)
        AlertDialog(
            onDismissRequest = { showOpenProjectDialog = false },
            title = { Text("Ouvrir un projet") },
            text = {
                if (projects.isEmpty()) {
                    Text("Aucun projet sauvegardé sur cet appareil.")
                } else {
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        projects.forEach { summary ->
                            TextButton(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    if (isDirty && !saveProject(showMessage = false)) return@TextButton
                                    val opened = ProjectStore.load(context, summary.id)
                                    if (opened != null) {
                                        project = opened
                                        selectedId = opened.objects.firstOrNull()?.id
                                        sceneRevision += 1
                                        isDirty = false
                                        isPreview = false
                                    } else {
                                        Toast.makeText(context, "Le projet n’a pas pu être ouvert.", Toast.LENGTH_LONG).show()
                                    }
                                    showOpenProjectDialog = false
                                },
                            ) {
                                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
                                    Text(summary.name, color = StudioText)
                                    Text("${summary.id.take(8)} · stockage local", color = StudioMuted, fontSize = 10.sp)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOpenProjectDialog = false }) { Text("Fermer") } },
        )
    }

    if (showOrientationDialog) {
        AlertDialog(
            onDismissRequest = { showOrientationDialog = false },
            title = { Text("Orientation de l’éditeur") },
            text = {
                Column {
                    StudioOrientationMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable {
                                onOrientationModeChange(mode)
                                showOrientationDialog = false
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = orientationMode == mode,
                                onClick = {
                                    onOrientationModeChange(mode)
                                    showOrientationDialog = false
                                },
                            )
                            Column {
                                Text(mode.title, color = StudioText)
                                Text(
                                    when (mode) {
                                        StudioOrientationMode.AUTOMATIC -> "Suit le capteur du téléphone."
                                        StudioOrientationMode.PORTRAIT -> "Verrouille l’écran en portrait."
                                        StudioOrientationMode.LANDSCAPE -> "Verrouille l’écran en paysage."
                                    },
                                    color = StudioMuted,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOrientationDialog = false }) { Text("Fermer") } },
        )
    }

    pendingDelete?.let { obj ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Supprimer ${obj.name} ?") },
            text = { Text("L’objet sera retiré de la scène. Cette action sera sauvegardée avec le projet.") },
            confirmButton = {
                TextButton(onClick = {
                    project.objects.removeAll { it.id == obj.id }
                    if (selectedId == obj.id) selectedId = project.objects.firstOrNull()?.id
                    sceneRevision += 1
                    isDirty = true
                    pendingDelete = null
                }) { Text("Supprimer", color = Color(0xFFFF7777)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Annuler") } },
        )
    }
}

@Composable
private fun StudioTopBar(projectName: String, dirty: Boolean, onOpen: () -> Unit, onSave: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(StudioPanel).padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("KRAFT STUDIO", color = StudioText, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text(projectName + if (dirty) "  • non sauvegardé" else "", color = StudioMuted, fontSize = 10.sp, maxLines = 1)
        }
        TextButton(onClick = onOpen) { Text("Ouvrir", fontSize = 11.sp) }
        TextButton(onClick = onSave) { Text("Sauver", fontSize = 11.sp) }
    }
}

@Composable
internal fun CompactButton(text: String, onClick: () -> Unit, accent: Boolean = false, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(36.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (accent) StudioAccent else StudioPanelRaised,
            contentColor = if (accent) Color(0xFF111826) else StudioText,
        ),
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun EditorPanel(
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
            Text("Ajoute une primitive ou importe un modèle GLB autonome depuis la barre d’outils.", color = StudioMuted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
        } else {
            LazyRow(
                modifier = Modifier.fillMaxWidth().height(62.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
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
                                (if (obj.modelAsset != null) "Modèle GLB" else obj.primitive.label) +
                                    (if (obj.spinDegreesPerSecond != 0f) " · Spin" else "") +
                                    (if (obj.rigidBody != null) " · Body" else "") +
                                    (if (obj.boxCollider != null) " · Box" else "") +
                                    (if (obj.scriptSource != null) " · Lua" else ""),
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

@Composable
private fun ObjectInspector(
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
            label = { Text("Nom de l’objet") },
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
                "Le modèle importé conserve ses matériaux et ses nœuds glTF; son premier clip d’animation joue dans l’aperçu."
            } else {
                "Spin et Rigidbody/BoxCollider agissent en mode Play; collisions et gravité passent par le runtime natif C++."
            },
            color = StudioMuted,
            fontSize = 10.sp,
        )
        PhysicsInspector(obj, sceneRevision, onPhysics)
    }
}

@Composable
internal fun AxisFieldRow(
    label: String,
    x: String,
    onX: (String) -> Unit,
    y: String,
    onY: (String) -> Unit,
    z: String,
    onZ: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = StudioMuted, fontSize = 10.sp, modifier = Modifier.width(66.dp))
        AxisField("X", x, onX, Modifier.weight(1f))
        AxisField("Y", y, onY, Modifier.weight(1f))
        AxisField("Z", z, onZ, Modifier.weight(1f))
    }
}

@Composable
private fun AxisField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { incoming ->
            if (incoming.length <= 12 && incoming.all { it.isDigit() || it in ".-" }) onValueChange(incoming)
        },
        modifier = modifier.heightIn(min = 52.dp),
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
    )
}

private fun Float.asText(): String = if (this % 1f == 0f) toInt().toString() else String.format(Locale.US, "%.2f", this)
