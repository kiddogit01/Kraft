package com.kraft.mobile

import android.content.Context
import android.graphics.Color
import android.view.Choreographer
import android.view.SurfaceView
import android.view.View
import com.google.android.filament.Skybox
import com.google.android.filament.View as FilamentView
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
    private var surface: SurfaceView? = null
    private var viewer: ModelViewer? = null
    private var currentBuffer: ByteBuffer? = null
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
    val errorMessage: String? get() = renderError

    private val choreographer = Choreographer.getInstance()
    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!activityResumed || surface?.isAttachedToWindow != true || viewer == null) return
            updateBehaviors(frameTimeNanos)
            viewer?.render(frameTimeNanos)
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
                ensureViewer(context, view)
                if (previewMode && nativeRuntimeHandle == 0L) startNativeRuntime()
                scheduleFrame()
            }

            override fun onViewDetachedFromWindow(v: View) {
                choreographer.removeFrameCallback(frameCallback)
                frameScheduled = false
                // ModelViewer registers its own detach handler and destroys its Filament engine.
                viewer = null
                currentBuffer = null
                renderedRevision = -1
                spinOffsets.clear()
                stopNativeRuntime()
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
        // The SurfaceView detach callback owns ModelViewer's native-resource teardown.
        surface = null
        viewer = null
        currentBuffer = null
        stopNativeRuntime()
    }

    private fun startNativeRuntime() {
        stopNativeRuntime()
        val currentProject = project ?: return
        try {
            val json = currentProject.toJson().toString().toByteArray(Charsets.UTF_8)
            nativeRuntimeHandle = NativeSceneRuntime.create(json)
            check(nativeRuntimeHandle != 0L) { "Le runtime natif n'a retourné aucune session." }
        } catch (error: Throwable) {
            nativeRuntimeHandle = 0L
            renderError = "Le runtime C++ n'a pas pu démarrer : ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun stopNativeRuntime() {
        val handle = nativeRuntimeHandle
        nativeRuntimeHandle = 0L
        if (handle != 0L) runCatching { NativeSceneRuntime.destroy(handle) }
    }

    private fun ensureViewer(context: Context, target: SurfaceView) {
        if (viewer != null || target.width <= 0 || target.height <= 0 || !target.isAttachedToWindow) return
        try {
            val created = ModelViewer(target)
            created.scene.skybox = Skybox.Builder()
                .color(0.035f, 0.045f, 0.07f, 1.0f)
                .build(created.engine)
            created.view.antiAliasing = FilamentView.AntiAliasing.FXAA
            created.view.isPostProcessingEnabled = true
            viewer = created
            renderedRevision = -1
            project?.let { rebuildScene() }
            renderError = null
            scheduleFrame()
        } catch (error: Throwable) {
            renderError = "Filament n'a pas pu démarrer : ${error.message ?: error.javaClass.simpleName}"
        }
    }

    private fun rebuildScene() {
        val currentViewer = viewer ?: return
        val currentProject = project ?: return
        try {
            spinOffsets.clear()
            lastFrameTimeNanos = 0L
            if (currentProject.objects.isEmpty()) {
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
                currentViewer.transformToUnitCube()
            }
            renderedRevision = projectRevision
            renderError = null
        } catch (error: Throwable) {
            renderError = "Impossible de charger la scène : ${error.message ?: error.javaClass.simpleName}"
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
        val runtimePositions = if (nativeRuntimeHandle != 0L) {
            runCatching { NativeSceneRuntime.step(nativeRuntimeHandle, deltaSeconds) }
                .onFailure { error ->
                    renderError = "Échec du runtime C++ : ${error.message ?: error.javaClass.simpleName}"
                    stopNativeRuntime()
                }
                .getOrNull()
        } else null

        currentProject.objects.forEachIndexed { index, obj ->
            var spinOffset = spinOffsets[obj.id] ?: 0f
            if (obj.spinDegreesPerSecond != 0f) {
                spinOffset = (spinOffset + obj.spinDegreesPerSecond * deltaSeconds) % 360f
                spinOffsets[obj.id] = spinOffset
            }
            val positionOffset = runtimePositions?.takeIf { it.size >= (index + 1) * 3 }?.let {
                Vec3(it[index * 3], it[index * 3 + 1], it[index * 3 + 2])
            }
            if (obj.spinDegreesPerSecond != 0f || (obj.rigidBody != null && positionOffset != null)) {
                applyTransform(obj, spinOffset, positionOffset)
            }
        }
    }

    private fun applyTransform(obj: SceneObject, extraYawDegrees: Float, positionOverride: Vec3? = null) {
        val currentViewer = viewer ?: return
        val asset = currentViewer.asset ?: return
        val entity = asset.getFirstEntityByName(GlbSceneBuilder.entityName(obj))
        if (entity == 0) return
        val manager = currentViewer.engine.transformManager
        val instance = manager.getInstance(entity)
        if (instance == 0) return
        manager.setTransform(instance, matrix(obj, extraYawDegrees, positionOverride))
    }

    /** Column-major TRS matrix, matching Filament's TransformManager API. */
    private fun matrix(obj: SceneObject, extraYawDegrees: Float, positionOverride: Vec3?): FloatArray {
        val position = positionOverride ?: obj.position
        val halfX = Math.toRadians(obj.rotationDegrees.x.toDouble()).toFloat() * 0.5f
        val halfY = Math.toRadians((obj.rotationDegrees.y + extraYawDegrees).toDouble()).toFloat() * 0.5f
        val halfZ = Math.toRadians(obj.rotationDegrees.z.toDouble()).toFloat() * 0.5f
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
        val scaleX = max(0.01f, obj.scale.x)
        val scaleY = max(0.01f, obj.scale.y)
        val scaleZ = max(0.01f, obj.scale.z)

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

    private fun scheduleFrame() {
        if (!activityResumed || surface?.isAttachedToWindow != true || viewer == null || frameScheduled) return
        frameScheduled = true
        choreographer.postFrameCallback(frameCallback)
    }
}
