package com.kraft.mobile

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.kraft.mobile.editor.AutosavePhase
import com.kraft.mobile.editor.AutosaveStatus
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectAutosaver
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
 * Studio shell: owns the editor state (project, selection, preview flag,
 * autosave, open panel) and composes the modular pieces — top bar, toolbar,
 * viewport, hierarchy/inspector overlay and dialogs.
 *
 * Mobile-first layout: the viewport always spans the full width and the whole
 * space between the tool bars; the hierarchy+inspector panel opens as a
 * closable overlay sheet at the bottom of the viewport instead of permanently
 * pushing it away. Every document change is autosaved through [ProjectAutosaver];
 * the manual save button stays as a complement.
 */
@Composable
internal fun KraftStudioScreen(
    viewportController: FilamentSceneController,
    projectId: String,
    orientationMode: StudioOrientationMode,
    onOrientationModeChange: (StudioOrientationMode) -> Unit,
    onExit: () -> Unit,
) {
    val context = LocalContext.current
    var project by remember(projectId) { mutableStateOf(ProjectStore.load(context, projectId)) }
    var selectedId by remember(projectId) { mutableStateOf(project?.objects?.firstOrNull()?.id) }
    var sceneRevision by remember(projectId) { mutableIntStateOf(0) }
    var isPreview by remember(projectId) { mutableStateOf(false) }
    var isPanelOpen by remember(projectId) { mutableStateOf(false) }
    var showNewProjectDialog by remember(projectId) { mutableStateOf(false) }
    var showOpenProjectDialog by remember(projectId) { mutableStateOf(false) }
    var showOrientationDialog by remember(projectId) { mutableStateOf(false) }
    var newProjectName by remember(projectId) { mutableStateOf("Mon jeu") }
    var useStarterScene by remember(projectId) { mutableStateOf(true) }
    var pendingDelete by remember(projectId) { mutableStateOf<SceneObject?>(null) }
    var isImportingModel by remember(projectId) { mutableStateOf(false) }
    var autosaveStatus by remember(projectId) { mutableStateOf(AutosaveStatus()) }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    val autosaver = remember(projectId) {
        ProjectAutosaver(context, onStatus = { next -> autosaveStatus = next })
    }

    val loadedProject = project
    if (loadedProject == null) {
        LaunchedEffect(projectId) { onExit() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Le projet n'a pas pu être ouvert.", color = StudioMuted)
        }
        return
    }

    fun markDirty() {
        autosaver.noteChange(loadedProject)
    }

    fun saveProject(showMessage: Boolean = true): Boolean {
        val ok = autosaver.flushNow(loadedProject)
        if (showMessage) {
            Toast.makeText(
                context,
                if (ok) "Projet sauvegardé sur cet appareil" else "Sauvegarde impossible : ${autosaveStatus.message ?: ""}",
                Toast.LENGTH_SHORT,
            ).show()
        }
        return ok
    }

    fun replaceProject(next: KraftProject) {
        if (autosaveStatus.phase != AutosavePhase.IDLE) {
            autosaver.flushNow(loadedProject)
        }
        project = next
        selectedId = next.objects.firstOrNull()?.id
        isPreview = false
        isPanelOpen = false
        sceneRevision += 1
        val ok = autosaver.flushNow(next)
        if (!ok) {
            Toast.makeText(context, "Projet créé mais non sauvegardé : ${autosaveStatus.message ?: ""}", Toast.LENGTH_LONG).show()
        }
    }

    fun addObject(kind: PrimitiveKind) {
        if (loadedProject.objects.size >= 512) {
            Toast.makeText(context, "La scène a atteint la limite de 512 objets.", Toast.LENGTH_SHORT).show()
            return
        }
        val nonPlanes = loadedProject.objects.count { it.primitive != PrimitiveKind.PLANE }
        val x = when (nonPlanes % 3) {
            0 -> 0f
            1 -> 1.15f
            else -> -1.15f
        }
        val z = (nonPlanes / 3) * 1.15f
        val obj = when (kind) {
            PrimitiveKind.PLANE -> SceneObject(
                name = "Plan ${loadedProject.objects.size + 1}",
                primitive = kind,
                position = Vec3(0f, -0.52f, 0f),
                scale = Vec3(3f, 1f, 3f),
                color = android.graphics.Color.rgb(75, 87, 105),
            )
            PrimitiveKind.CUBE -> SceneObject(
                name = "Cube ${loadedProject.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = android.graphics.Color.rgb(232, 112, 48),
            )
            PrimitiveKind.SPHERE -> SceneObject(
                name = "Sphère ${loadedProject.objects.size + 1}",
                primitive = kind,
                position = Vec3(x, 0f, z),
                color = android.graphics.Color.rgb(77, 158, 255),
            )
        }
        loadedProject.objects += obj
        selectedId = obj.id
        sceneRevision += 1
        markDirty()
    }

    val importModelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !isImportingModel) {
            coroutineScope.launch {
                isImportingModel = true
                try {
                    require(loadedProject.objects.size < 512) { "La scène a atteint la limite de 512 objets." }
                    val imported = withContext(Dispatchers.IO) { readImportedGlb(context, uri) }
                    val alreadyStored = loadedProject.assets.values.sumOf { it.size.toLong() }
                    require(alreadyStored + imported.bytes.size <= 256L * 1024 * 1024) {
                        "Les modèles 3D du projet dépasseraient 256 Mio au total."
                    }
                    val assetName = "${UUID.randomUUID()}.glb"
                    val objectName = imported.displayName.trim().ifBlank { "Modèle 3D" }.take(48)
                    val importedIndex = loadedProject.objects.count { it.modelAsset != null }
                    val importPosition = if (loadedProject.objects.isEmpty()) Vec3() else {
                        Vec3(1.5f + (importedIndex % 3) * 1.5f, 0f, (importedIndex / 3) * 1.5f)
                    }
                    val obj = SceneObject(
                        name = objectName,
                        primitive = PrimitiveKind.CUBE,
                        position = importPosition,
                        modelAsset = assetName,
                    )
                    loadedProject.assets[assetName] = imported.bytes
                    loadedProject.objects += obj
                    selectedId = obj.id
                    sceneRevision += 1
                    markDirty()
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
        viewportController.updateScene(loadedProject, sceneRevision, isPreview)
    }

    DisposableEffect(lifecycleOwner, projectId) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewportController.resume()
                Lifecycle.Event.ON_STOP -> {
                    // Final synchronous write before the process can be killed:
                    // crash/close protection on top of the debounced autosave.
                    autosaver.flushNow(loadedProject)
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            autosaver.shutdown()
        }
    }

    BackHandler {
        autosaver.flushNow(loadedProject)
        onExit()
    }

    Column(Modifier.fillMaxSize().background(StudioBackground)) {
        StudioTopBar(
            projectName = loadedProject.name,
            dirty = autosaveStatus.phase != AutosavePhase.IDLE,
            autosaveStatus = autosaveStatus,
            onHome = {
                autosaver.flushNow(loadedProject)
                onExit()
            },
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
                project = loadedProject,
                isPreview = isPreview,
                errorMessage = viewportController.errorMessage,
                status = viewportController.status,
                onRetry = { viewportController.retry(context) },
            )

            // Hierarchy + inspector as a closable overlay sheet: the viewport
            // stays visible above it and regains the full area when closed.
            if (isPanelOpen && !isPreview) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.5f),
                ) {
                    EditorPanel(
                        project = loadedProject,
                        selectedId = selectedId,
                        sceneRevision = sceneRevision,
                        onSelect = { selectedId = it },
                        onApply = { objectId, name, position, rotation, scale, spin, metallic, roughness ->
                            val obj = loadedProject.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                            obj.name = name.trim().ifBlank { obj.name }.take(48)
                            obj.position = position
                            obj.rotationDegrees = rotation
                            obj.scale = Vec3(scale.x.coerceIn(0.01f, 100f), scale.y.coerceIn(0.01f, 100f), scale.z.coerceIn(0.01f, 100f))
                            obj.spinDegreesPerSecond = spin.coerceIn(-1440f, 1440f)
                            obj.metallicFactor = metallic.coerceIn(0f, 1f)
                            obj.roughnessFactor = roughness.coerceIn(0f, 1f)
                            sceneRevision += 1
                            markDirty()
                        },
                        onColor = { objectId, color ->
                            loadedProject.objects.firstOrNull { it.id == objectId }?.color = color
                            sceneRevision += 1
                            markDirty()
                        },
                        onPhysics = { objectId, rigidBody, boxCollider ->
                            val obj = loadedProject.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                            obj.rigidBody = rigidBody
                            obj.boxCollider = boxCollider
                            sceneRevision += 1
                            markDirty()
                        },
                        onScript = { objectId, source ->
                            val obj = loadedProject.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                            if (source != null && (source.any { it.code == 0 } || source.toByteArray(Charsets.UTF_8).size > MAX_LUA_SOURCE_BYTES)) {
                                Toast.makeText(context, "Un script Lua est limité à 64 Kio sans caractère nul.", Toast.LENGTH_SHORT).show()
                                return@EditorPanel
                            }
                            if (!source.isNullOrEmpty() && obj.scriptSource.isNullOrEmpty() &&
                                loadedProject.objects.count { !it.scriptSource.isNullOrEmpty() } >= 64
                            ) {
                                Toast.makeText(context, "La scène est limitée à 64 scripts Lua non vides.", Toast.LENGTH_SHORT).show()
                                return@EditorPanel
                            }
                            obj.scriptSource = source
                            sceneRevision += 1
                            markDirty()
                        },
                        onDuplicate = { objectId ->
                            if (loadedProject.objects.size >= 512) {
                                Toast.makeText(context, "La scène a atteint la limite de 512 objets.", Toast.LENGTH_SHORT).show()
                                return@EditorPanel
                            }
                            val source = loadedProject.objects.firstOrNull { it.id == objectId } ?: return@EditorPanel
                            val clone = source.copy(
                                id = UUID.randomUUID().toString(),
                                name = "${source.name} copie".take(48),
                                position = source.position.copy(x = source.position.x + 1.1f),
                                rotationDegrees = source.rotationDegrees.copy(),
                                scale = source.scale.copy(),
                                rigidBody = source.rigidBody?.let { it.copy(velocity = it.velocity.copy()) },
                                boxCollider = source.boxCollider?.let { it.copy(size = it.size.copy(), center = it.center.copy()) },
                            )
                            loadedProject.objects += clone
                            selectedId = clone.id
                            sceneRevision += 1
                            markDirty()
                        },
                        onDelete = { objectId ->
                            pendingDelete = loadedProject.objects.firstOrNull { it.id == objectId }
                        },
                    )
                }
            }
        }

        // Panel switcher: thumb-reachable bar, viewport untouched when closed.
        if (!isPreview) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(StudioPanel)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CompactButton(
                    text = if (isPanelOpen) "Fermer le panneau ▾" else "Objets & inspecteur ▴",
                    onClick = { isPanelOpen = !isPanelOpen },
                    accent = isPanelOpen,
                    modifier = Modifier.weight(1f),
                )
                val selectedName = loadedProject.objects.firstOrNull { it.id == selectedId }?.name
                Text(
                    selectedName?.let { "Sélection : $it" } ?: "${loadedProject.objects.size} objet(s)",
                    color = StudioMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                )
            }
        }
    }

    if (showNewProjectDialog) {
        NewProjectDialog(
            name = newProjectName,
            onNameChange = { newProjectName = it },
            useStarterScene = useStarterScene,
            onStarterSceneChange = { useStarterScene = it },
            onCreate = {
                if (autosaveStatus.phase != AutosavePhase.IDLE && !saveProject(showMessage = false)) return@NewProjectDialog
                val name = newProjectName.trim().ifBlank { "Mon jeu" }
                replaceProject(if (useStarterScene) KraftProject.starter(name) else KraftProject.empty(name))
                showNewProjectDialog = false
            },
            onDismiss = { showNewProjectDialog = false },
        )
    }

    if (showOpenProjectDialog) {
        OpenProjectDialog(
            projects = remember { ProjectStore.list(context) },
            onOpen = { nextId ->
                if (autosaveStatus.phase != AutosavePhase.IDLE && !saveProject(showMessage = false)) return@OpenProjectDialog
                val opened = ProjectStore.load(context, nextId)
                if (opened != null) {
                    project = opened
                    selectedId = opened.objects.firstOrNull()?.id
                    sceneRevision += 1
                    isPreview = false
                    isPanelOpen = false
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
                loadedProject.objects.removeAll { it.id == obj.id }
                if (selectedId == obj.id) selectedId = loadedProject.objects.firstOrNull()?.id
                sceneRevision += 1
                markDirty()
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
