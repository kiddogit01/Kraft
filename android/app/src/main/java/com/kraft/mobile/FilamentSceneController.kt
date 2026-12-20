package com.kraft.mobile

import android.content.Context
import android.graphics.Color
import android.util.Log
import android.view.Choreographer
import android.view.SurfaceView
import android.view.View
import com.google.android.filament.EntityManager
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.Skybox
import com.google.android.filament.Viewport
import com.google.android.filament.View as FilamentView
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import com.google.android.filament.utils.Manipulator
import com.google.android.filament.utils.ModelViewer
import com.kraft.mobile.editor.GlbSceneBuilder
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.NativeSceneRuntime
import com.kraft.mobile.editor.SceneObject
import com.kraft.mobile.editor.Vec3
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/** Owns the Filament viewport, project-to-GLB bridge, native physics session and preview loop. */
class FilamentSceneController {
    private data class ImportedModel(
        val asset: FilamentAsset,
        val rootEntity: Int,
        val normalizationMatrix: FloatArray,
        var animationTime: Float = 0f,
    )

    private data class RuntimeTransform(val position: Vec3, val rotation: Vec3, val scale: Vec3)

    private var surface: SurfaceView? = null
    private var viewer: ModelViewer? = null
    private var currentBuffer: ByteBuffer? = null
    private var importedMaterialProvider: UbershaderProvider? = null
    private var importedAssetLoader: AssetLoader? = null
    private var importedResourceLoader: ResourceLoader? = null
    private val importedModels = mutableMapOf<String, ImportedModel>()
    private var project: KraftProject? = null
    private var projectRevision = -1
    private var renderedRevision = -1
    private var previewMode = false
    private var lastFrameTimeNanos = 0L
    private var activityResumed = false
    private var frameScheduled = false
    private val spinOffsets = mutableMapOf<String, Float>()
    private var nativeRuntimeHandle = 0L
    private var renderError by mutableStateOf<String?>(null)
    private var runtimeError by mutableStateOf<String?>(null)
    val errorMessage: String? get() = renderError ?: runtimeError

    /**
     * Device-facing render diagnostics, shown as a chip in the viewport so a
     * black screen can be attributed precisely on a real device: surface
     * attached, Filament engine created, first image actually presented.
     */
    data class ViewportStatus(
        val surfaceAttached: Boolean = false,
        val engineReady: Boolean = false,
        val imageRendered: Boolean = false,
        val lastStage: String = "démarrage",
    )

    var status by mutableStateOf(ViewportStatus())
        private set
    private var imageRenderedOnce = false

    private fun publishStatus(stage: String) {
        status = ViewportStatus(
            surfaceAttached = surface?.isAttachedToWindow == true,
            engineReady = viewer != null,
            imageRendered = imageRenderedOnce,
            lastStage = stage,
        )
        Log.i("KraftViewport", "statut: $status")
    }

    private val choreographer = Choreographer.getInstance()
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            // Owners (pause/detach) cancel the callback; resume/attach reschedule.
            // A failed render attempt does NOT stop the loop: scheduleFrame below
            // keeps the Choreographer alive until pause or detach.
            if (!activityResumed || surface?.isAttachedToWindow != true || viewer == null) return
            updateBehaviors(frameTimeNanos)
            val current = viewer ?: return
            val presented = try {
                current.render(frameTimeNanos)
            } catch (error: Throwable) {
                renderError = "Échec du rendu : ${error.message ?: error.javaClass.simpleName}"
                Log.e("KraftViewport", "render a échoué", error)
                false
            }
            if (presented && !imageRenderedOnce) {
                imageRenderedOnce = true
                Log.i("KraftViewport", "première image présentée (t=$frameTimeNanos)")
                publishStatus("image reçue")
            }
            scheduleFrame()
        }
    }

    fun createSurfaceView(context: Context): SurfaceView = SurfaceView(context).also { view ->
        surface = view
        view.setBackgroundColor(Color.rgb(13, 16, 25))
        view.setOnTouchListener { _, event ->
            viewer?.onTouchEvent(event)
            true
        }
        view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (view.width > 0 && view.height > 0) ensureViewer(context, view)
        }
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                Log.i("KraftViewport", "SurfaceView attachée ${view.width}x${view.height}")
                ensureViewer(context, view)
                if (previewMode && nativeRuntimeHandle == 0L) startNativeRuntime()
                scheduleFrame()
                publishStatus("surface attachée")
            }

            override fun onViewDetachedFromWindow(v: View) {
                choreographer.removeFrameCallback(frameCallback)
                frameScheduled = false
                imageRenderedOnce = false
                // Release separately loaded GLBs before ModelViewer destroys the shared engine.
                destroyImportedResources()
                // ModelViewer registers its own detach handler and destroys its Filament engine.
                viewer = null
                currentBuffer = null
                renderedRevision = -1
                spinOffsets.clear()
                stopNativeRuntime()
                publishStatus("surface détachée")
            }
        })
        view.post { ensureViewer(context, view) }
    }

    fun updateScene(nextProject: KraftProject, revision: Int, preview: Boolean) {
        val wasPreview = previewMode
        val documentChanged = projectRevision != revision
        project = nextProject
        projectRevision = revision
        previewMode = preview

        if (documentChanged && nativeRuntimeHandle != 0L) stopNativeRuntime()
        val currentSurface = surface
        if (currentSurface != null && currentSurface.width > 0 && currentSurface.height > 0) {
            ensureViewer(currentSurface.context, currentSurface)
        }
        if (renderedRevision != projectRevision && viewer != null) {
            rebuildScene()
        }
        if (wasPreview && !previewMode) {
            lastFrameTimeNanos = 0L
            spinOffsets.clear()
            project?.objects?.forEach { applyTransform(it, 0f) }
        }
        if (previewMode && (!wasPreview || documentChanged)) startNativeRuntime()
        if (!previewMode && nativeRuntimeHandle != 0L) stopNativeRuntime()
        if (previewMode != wasPreview) lastFrameTimeNanos = 0L
        scheduleFrame()
    }

    fun resume() {
        activityResumed = true
        surface?.let { current ->
            if (current.width > 0 && current.height > 0) ensureViewer(current.context, current)
        }
        scheduleFrame()
    }

    fun pause() {
        activityResumed = false
        choreographer.removeFrameCallback(frameCallback)
        frameScheduled = false
        lastFrameTimeNanos = 0L
    }

    fun dispose() {
        pause()
        destroyImportedResources()
        // The SurfaceView detach callback owns ModelViewer's native-resource teardown.
        surface = null
        viewer = null
        currentBuffer = null
        stopNativeRuntime()
    }

    private fun startNativeRuntime() {
        stopNativeRuntime()
        runtimeError = null
        val currentProject = project ?: return
        try {
            val json = currentProject.toJson().toString().toByteArray(Charsets.UTF_8)
            nativeRuntimeHandle = NativeSceneRuntime.create(json)
            check(nativeRuntimeHandle != 0L) { "Le runtime natif n'a retourné aucune session." }
            consumeScriptDiagnostics()
        } catch (error: Throwable) {
            nativeRuntimeHandle = 0L
            renderError = "Le runtime C++ n'a pas pu démarrer : ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun stopNativeRuntime() {
        val handle = nativeRuntimeHandle
        nativeRuntimeHandle = 0L
        if (handle != 0L) runCatching { NativeSceneRuntime.destroy(handle) }
        runtimeError = null
    }

    private fun consumeScriptDiagnostics() {
        val handle = nativeRuntimeHandle
        if (handle == 0L) return
        val bytes = runCatching { NativeSceneRuntime.consumeScriptErrors(handle) }.getOrNull() ?: return
        val message = String(bytes, Charsets.UTF_8).trim()
        if (message.isNotEmpty()) runtimeError = "Erreur(s) de script Lua :\n${message.take(1200)}"
    }

    private fun clearImportedModels() {
        val scene = viewer?.scene
        val loader = importedAssetLoader
        importedModels.values.forEach { model ->
            runCatching { scene?.removeEntities(model.asset.entities) }
            if (loader != null) runCatching { loader.destroyAsset(model.asset) }
        }
        importedModels.clear()
    }

    private fun destroyImportedResources() {
        clearImportedModels()
        runCatching { importedResourceLoader?.destroy() }
        importedResourceLoader = null
        runCatching { importedAssetLoader?.destroy() }
        importedAssetLoader = null
        importedMaterialProvider?.let { provider ->
            runCatching { provider.destroyMaterials() }
            runCatching { provider.destroy() }
        }
        importedMaterialProvider = null
    }

    private fun ensureViewer(context: Context, target: SurfaceView) {
        if (viewer != null || target.width <= 0 || target.height <= 0 || !target.isAttachedToWindow) return
        try {
            // Camera homes on the world origin: primitive transforms are true world
            // coordinates (no scene normalization), matching what the inspector shows.
            val manipulator = Manipulator.Builder()
                .targetPosition(0f, 0f, 0f)
                .orbitHomePosition(0f, 0f, 6f)
                .viewport(target.width, target.height)
                .build(Manipulator.Mode.ORBIT)
            val created = ModelViewer(target, manipulator = manipulator)
            created.scene.skybox = Skybox.Builder()
                .color(0.05f, 0.06f, 0.085f, 1.0f)
                .build(created.engine)
            // Explicit viewport + lens projection at creation time: never depend
            // solely on a later surfaceChanged to make the projection non-degenerate.
            created.view.setViewport(Viewport(0, 0, target.width, target.height))
            created.camera.setLensProjection(
                28.0,
                target.width.toDouble() / target.height.toDouble(),
                0.05,
                1000.0,
            )
            // Lighting: ModelViewer creates only a vertical SUN and NO indirect
            // light, which leaves every camera-facing face at N·L = 0 (pure black
            // against the near-black skybox). Angle the sun toward the camera and
            // add a uniform ambient fill. Documented in docs/render-consistency.md.
            val sunInstance = created.engine.lightManager.getInstance(created.light)
            if (sunInstance != 0) {
                created.engine.lightManager.setDirection(sunInstance, -0.45f, -0.75f, -0.49f)
            }
            created.scene.indirectLight = IndirectLight.Builder()
                .intensity(20_000f)
                .build(created.engine)
            created.view.antiAliasing = FilamentView.AntiAliasing.FXAA
            created.view.isPostProcessingEnabled = true
            viewer = created
            Log.i("KraftViewport", "ModelViewer créé ${target.width}x${target.height}")
            val modelMaterialProvider = UbershaderProvider(created.engine)
            importedMaterialProvider = modelMaterialProvider
            importedAssetLoader = AssetLoader(created.engine, modelMaterialProvider, EntityManager.get())
            importedResourceLoader = ResourceLoader(created.engine)
            renderedRevision = -1
            project?.let { rebuildScene() }
            renderError = null
            scheduleFrame()
            publishStatus("moteur prêt")
        } catch (error: Throwable) {
            renderError = "Filament n'a pas pu démarrer : ${error.message ?: error.javaClass.simpleName}"
            Log.e("KraftViewport", "échec d'initialisation Filament", error)
            publishStatus("échec moteur")
        }
    }

    /**
     * Manual recovery entry point (viewport error chip): re-attempts engine
     * creation or a failed scene rebuild on the existing surface.
     */
    fun retry(context: Context) {
        val current = surface ?: return
        if (current.width > 0 && current.height > 0 && current.isAttachedToWindow) {
            if (viewer == null) {
                ensureViewer(context, current)
            } else if (renderedRevision != projectRevision) {
                rebuildScene()
            }
        }
        scheduleFrame()
    }

    private fun rebuildScene() {
        val currentViewer = viewer ?: return
        val currentProject = project ?: return
        try {
            spinOffsets.clear()
            lastFrameTimeNanos = 0L
            clearImportedModels()
            if (currentProject.objects.none { it.modelAsset == null }) {
                currentViewer.destroyModel()
                currentViewer.clearRootTransform()
                currentBuffer = null
            } else {
                val bytes = GlbSceneBuilder.build(currentProject)
                currentBuffer = ByteBuffer.allocateDirect(bytes.size)
                    .order(ByteOrder.nativeOrder())
                    .apply {
                        put(bytes)
                        rewind()
                    }
                currentViewer.loadModelGlb(currentBuffer!!)
                // No transformToUnitCube(): project coordinates stay WYSIWYG so the
                // values edited in the inspector are the rendered world coordinates.
            }
            currentProject.objects.filter { it.modelAsset != null }.forEach { obj ->
                loadImportedModel(currentViewer, currentProject, obj)
            }
            renderedRevision = projectRevision
            renderError = null
            Log.i("KraftViewport", "scène reconstruite (révision $projectRevision)")
        } catch (error: Throwable) {
            renderError = "Impossible de charger la scène : ${error.message ?: error.javaClass.simpleName}"
            Log.e("KraftViewport", "échec de reconstruction de la scène", error)
            publishStatus("échec scène")
        }
    }

    private fun loadImportedModel(currentViewer: ModelViewer, currentProject: KraftProject, obj: SceneObject) {
        val assetName = obj.modelAsset ?: return
        val bytes = currentProject.assets[assetName]
            ?: error("Le modèle 3D ${obj.name} n'est pas présent dans le dossier du projet.")
        val loader = importedAssetLoader ?: error("Le chargeur de modèles Filament n'est pas initialisé.")
        val resources = importedResourceLoader ?: error("Le gestionnaire de ressources Filament n'est pas initialisé.")
        val buffer = ByteBuffer.allocateDirect(bytes.size)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(bytes)
                rewind()
            }
        val asset = loader.createAsset(buffer)
            ?: error("Filament n'a pas pu lire ${obj.name}. Vérifie que le GLB est autonome.")
        try {
            require(asset.resourceUris.isEmpty()) {
                "Le modèle ${obj.name} référence des fichiers externes. Réexporte-le en GLB autonome avec textures intégrées."
            }
            resources.loadResources(asset)
            asset.releaseSourceData()
            currentViewer.scene.addEntities(asset.entities)
            val rootEntity = asset.root
            val transformInstance = currentViewer.engine.transformManager.getInstance(rootEntity)
            check(transformInstance != 0) { "Le nœud racine de ${obj.name} n'a pas de transformation." }
            val normalization = normalizeAssetMatrix(asset)
            currentViewer.engine.transformManager.setTransform(
                transformInstance,
                multiplyMatrices(matrix(obj, 0f, null), normalization),
            )
            importedModels[obj.id] = ImportedModel(asset, rootEntity, normalization)
        } catch (error: Throwable) {
            runCatching { currentViewer.scene.removeEntities(asset.entities) }
            runCatching { loader.destroyAsset(asset) }
            throw error
        }
    }

    private fun updateBehaviors(frameTimeNanos: Long) {
        if (!previewMode) {
            lastFrameTimeNanos = 0L
            return
        }
        val previous = lastFrameTimeNanos
        lastFrameTimeNanos = frameTimeNanos
        if (previous == 0L) return
        val deltaSeconds = ((frameTimeNanos - previous).coerceAtLeast(0L) / 1_000_000_000.0)
            .toFloat().coerceAtMost(0.05f)
        if (deltaSeconds <= 0f) return
        val currentProject = project ?: return
        importedModels.values.forEach { model ->
            val animator = model.asset.instance.animator
            if (animator.animationCount > 0) {
                val duration = animator.getAnimationDuration(0)
                model.animationTime += deltaSeconds
                val animationTime = if (duration > 0f) model.animationTime % duration else model.animationTime
                animator.applyAnimation(0, animationTime)
                animator.updateBoneMatrices()
            }
        }
        val runtimeUpdates = if (nativeRuntimeHandle != 0L) {
            runCatching { NativeSceneRuntime.step(nativeRuntimeHandle, deltaSeconds) }
                .onFailure { error ->
                    renderError = "Échec du runtime C++ : ${error.message ?: error.javaClass.simpleName}"
                    stopNativeRuntime()
                }
                .getOrNull()
                ?.let(::parseRuntimeTransforms)
                ?.also { consumeScriptDiagnostics() }
        } else null

        currentProject.objects.forEach { obj ->
            var spinOffset = spinOffsets[obj.id] ?: 0f
            if (obj.spinDegreesPerSecond != 0f) {
                spinOffset = (spinOffset + obj.spinDegreesPerSecond * deltaSeconds) % 360f
                spinOffsets[obj.id] = spinOffset
            }
            val runtimeTransform = runtimeUpdates?.get(obj.id)
            if (obj.spinDegreesPerSecond != 0f || runtimeTransform != null) {
                applyTransform(
                    obj,
                    spinOffset,
                    runtimeTransform?.position,
                    runtimeTransform?.rotation,
                    runtimeTransform?.scale,
                )
            }
        }
    }

    /**
     * Unpacks the native `Object[]{ String[] ids, float[] packed }` payload into a map
     * keyed by scene object ID. Returns null when the payload shape is inconsistent —
     * a mismatched payload must never be applied by array position.
     */
    private fun parseRuntimeTransforms(payload: Array<out Any?>): Map<String, RuntimeTransform>? {
        val ids = payload.getOrNull(0) as? Array<*> ?: return null
        val values = payload.getOrNull(1) as? FloatArray ?: return null
        if (values.size != ids.size * 9) return null
        val updates = HashMap<String, RuntimeTransform>(ids.size)
        for (index in ids.indices) {
            val id = ids[index] as? String ?: return null
            val offset = index * 9
            updates[id] = RuntimeTransform(
                position = Vec3(values[offset], values[offset + 1], values[offset + 2]),
                rotation = Vec3(values[offset + 3], values[offset + 4], values[offset + 5]),
                scale = Vec3(values[offset + 6], values[offset + 7], values[offset + 8]),
            )
        }
        return updates
    }

    private fun applyTransform(
        obj: SceneObject,
        extraYawDegrees: Float,
        positionOverride: Vec3? = null,
        rotationOverride: Vec3? = null,
        scaleOverride: Vec3? = null,
    ) {
        val currentViewer = viewer ?: return
        val manager = currentViewer.engine.transformManager
        val imported = importedModels[obj.id]
        if (imported != null) {
            val instance = manager.getInstance(imported.rootEntity)
            if (instance != 0) {
                manager.setTransform(
                    instance,
                    multiplyMatrices(
                        matrix(obj, extraYawDegrees, positionOverride, rotationOverride, scaleOverride),
                        imported.normalizationMatrix,
                    ),
                )
            }
            return
        }
        val asset = currentViewer.asset ?: return
        val entity = asset.getFirstEntityByName(GlbSceneBuilder.entityName(obj))
        if (entity == 0) return
        val instance = manager.getInstance(entity)
        if (instance == 0) return
        manager.setTransform(
            instance,
            matrix(obj, extraYawDegrees, positionOverride, rotationOverride, scaleOverride),
        )
    }

    /** Column-major TRS matrix, matching Filament's TransformManager API. */
    private fun matrix(
        obj: SceneObject,
        extraYawDegrees: Float,
        positionOverride: Vec3?,
        rotationOverride: Vec3? = null,
        scaleOverride: Vec3? = null,
    ): FloatArray {
        val position = positionOverride ?: obj.position
        val rotation = rotationOverride ?: obj.rotationDegrees
        val scale = scaleOverride ?: obj.scale
        val halfX = Math.toRadians(rotation.x.toDouble()).toFloat() * 0.5f
        val halfY = Math.toRadians((rotation.y + extraYawDegrees).toDouble()).toFloat() * 0.5f
        val halfZ = Math.toRadians(rotation.z.toDouble()).toFloat() * 0.5f
        val sx = sin(halfX); val cx = cos(halfX)
        val sy = sin(halfY); val cy = cos(halfY)
        val sz = sin(halfZ); val cz = cos(halfZ)

        val qx = sx * cy * cz - cx * sy * sz
        val qy = cx * sy * cz + sx * cy * sz
        val qz = cx * cy * sz - sx * sy * cz
        val qw = cx * cy * cz + sx * sy * sz
        val xx = qx * qx; val yy = qy * qy; val zz = qz * qz
        val xy = qx * qy; val xz = qx * qz; val yz = qy * qz
        val xw = qx * qw; val yw = qy * qw; val zw = qz * qw
        val scaleX = max(0.01f, scale.x)
        val scaleY = max(0.01f, scale.y)
        val scaleZ = max(0.01f, scale.z)

        return floatArrayOf(
            (1f - 2f * (yy + zz)) * scaleX,
            (2f * (xy + zw)) * scaleX,
            (2f * (xz - yw)) * scaleX,
            0f,
            (2f * (xy - zw)) * scaleY,
            (1f - 2f * (xx + zz)) * scaleY,
            (2f * (yz + xw)) * scaleY,
            0f,
            (2f * (xz + yw)) * scaleZ,
            (2f * (yz - xw)) * scaleZ,
            (1f - 2f * (xx + yy)) * scaleZ,
            0f,
            position.x,
            position.y,
            position.z,
            1f,
        )
    }

    private fun normalizeAssetMatrix(asset: FilamentAsset): FloatArray {
        val bounds = asset.boundingBox
        val center = bounds.center
        val halfExtent = bounds.halfExtent
        val largestDimension = max(max(halfExtent[0], halfExtent[1]), halfExtent[2]) * 2f
        val scale = if (largestDimension.isFinite() && largestDimension > 1e-5f) 1f / largestDimension else 1f
        return floatArrayOf(
            scale, 0f, 0f, 0f,
            0f, scale, 0f, 0f,
            0f, 0f, scale, 0f,
            -center[0] * scale, -center[1] * scale, -center[2] * scale, 1f,
        )
    }

    /** Multiplies column-major 4x4 matrices, applying the right-hand matrix first. */
    private fun multiplyMatrices(left: FloatArray, right: FloatArray): FloatArray {
        val result = FloatArray(16)
        for (column in 0..3) {
            for (row in 0..3) {
                var value = 0f
                for (axis in 0..3) value += left[axis * 4 + row] * right[column * 4 + axis]
                result[column * 4 + row] = value
            }
        }
        return result
    }

    private fun scheduleFrame() {
        if (!activityResumed || surface?.isAttachedToWindow != true || viewer == null || frameScheduled) return
        frameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }
}
