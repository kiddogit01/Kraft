package com.kraft.mobile

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectStore
import com.kraft.mobile.editor.PrimitiveKind
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3
import com.kraft.mobile.editor.readImportedGlb
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Studio shell: owns the editor state (project, selection, preview flag) and
 * composes the modular panels — top bar, toolbar, viewport, hierarchy,
 * inspector and dialogs. Phone and tablet layouts share this shell; panel
 * sizing logic lives inside each panel.
 */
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
                color = android.graphics.Color.rgb(75, 87, 105),
            )
            PrimitiveKind.CUBE -> SceneObject(
                name = "Cube ${project.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = android.graphics.Color.rgb(232, 112, 48),
            )
            PrimitiveKind.SPHERE -> SceneObject(
                name = "Sphère ${project.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = android.graphics.Color.rgb(77, 158, 255),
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
        StudioToolbar(
            isPreview = isPreview,
            isImportingModel = isImportingModel,
            orientationMode = orientationMode,
            onNewProject = {
                newProjectName = "Mon jeu"
                useStarterScene = true
                showNewProjectDialog = true
            },
            onAddObject = ::addObject,
            onImportGlb = { importModelLauncher.launch(arrayOf("*/*")) },
            onOrientation = { showOrientationDialog = true },
            onStartPreview = { isPreview = true },
            onStopPreview = { isPreview = false },
        )

        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).background(StudioBackground),
        ) {
            AndroidView(
                factory = { viewContext -> viewportController.createSurfaceView(viewContext) },
                modifier = Modifier.fillMaxSize(),
            )
            ViewportOverlay(
                project = project,
                isPreview = isPreview,
                errorMessage = viewportController.errorMessage,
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
                    if (source != null && (source.any { it.code == 0 } || source.toByteArray(Charsets.UTF_8).size > MAX_LUA_SOURCE_BYTES)) {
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
        NewProjectDialog(
            name = newProjectName,
            onNameChange = { newProjectName = it },
            useStarterScene = useStarterScene,
            onStarterSceneChange = { useStarterScene = it },
            onCreate = {
                if (isDirty && !saveProject(showMessage = false)) return@NewProjectDialog
                val name = newProjectName.trim().ifBlank { "Mon jeu" }
                replaceProject(if (useStarterScene) KraftProject.starter(name) else KraftProject.empty(name))
                showNewProjectDialog = false
            },
            onDismiss = { showNewProjectDialog = false },
        )
    }

    if (showOpenProjectDialog) {
        OpenProjectDialog(
            projects = ProjectStore.list(context),
            onOpen = { projectId ->
                if (isDirty && !saveProject(showMessage = false)) return@OpenProjectDialog
                val opened = ProjectStore.load(context, projectId)
                if (opened != null) {
                    project = opened
                    selectedId = opened.objects.firstOrNull()?.id
                    sceneRevision += 1
                    isDirty = false
                    isPreview = false
                } else {
                    Toast.makeText(context, "Le projet n'a pas pu être ouvert.", Toast.LENGTH_LONG).show()
                }
                showOpenProjectDialog = false
            },
            onDismiss = { showOpenProjectDialog = false },
        )
    }

    if (showOrientationDialog) {
        OrientationDialog(
            current = orientationMode,
            onSelect = { mode ->
                onOrientationModeChange(mode)
                showOrientationDialog = false
            },
            onDismiss = { showOrientationDialog = false },
        )
    }

    pendingDelete?.let { obj ->
        DeleteObjectDialog(
            objectName = obj.name,
            onConfirm = {
                project.objects.removeAll { it.id == obj.id }
                if (selectedId == obj.id) selectedId = project.objects.firstOrNull()?.id
                sceneRevision += 1
                isDirty = true
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

/** Edit/preview toolbar: primitives, GLB import, orientation, play controls. */
@Composable
private fun StudioToolbar(
    isPreview: Boolean,
    isImportingModel: Boolean,
    orientationMode: StudioOrientationMode,
    onNewProject: () -> Unit,
    onAddObject: (PrimitiveKind) -> Unit,
    onImportGlb: () -> Unit,
    onOrientation: () -> Unit,
    onStartPreview: () -> Unit,
    onStopPreview: () -> Unit,
) {
    if (!isPreview) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .background(StudioPanel)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CompactButton("Nouveau", onClick = onNewProject)
            CompactButton("+ Cube", onClick = { onAddObject(PrimitiveKind.CUBE) }, accent = true)
            CompactButton("+ Plan", onClick = { onAddObject(PrimitiveKind.PLANE) })
            CompactButton("+ Sphère", onClick = { onAddObject(PrimitiveKind.SPHERE) })
            CompactButton(
                if (isImportingModel) "Lecture GLB…" else "Importer GLB",
                onClick = onImportGlb,
                enabled = !isImportingModel,
            )
            CompactButton("Rotation · ${orientationMode.title}", onClick = onOrientation)
            CompactButton("Aperçu ▶", onClick = onStartPreview, accent = true)
        }
    } else {
        Row(
            Modifier.fillMaxWidth().background(StudioPanel).padding(8.dp),
            horizontalArrangement = Arrangement.End,
        ) {
            CompactButton("■ Arrêter l'aperçu", onClick = onStopPreview, accent = true)
        }
    }
}
