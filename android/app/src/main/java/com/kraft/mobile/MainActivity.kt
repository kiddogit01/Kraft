package com.kraft.mobile

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Choreographer
import android.view.Gravity
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import com.google.android.filament.Skybox
import com.google.android.filament.View as FilamentView
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer
import java.nio.ByteOrder

class MainActivity : Activity() {
    companion object {
        // Charge les bibliothèques natives Filament avant la création du moteur.
        init {
            Utils.init()
        }
    }

    private var modelViewer: ModelViewer? = null
    private var modelBuffer: ByteBuffer? = null
    private val choreographer by lazy { Choreographer.getInstance() }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            modelViewer?.render(frameTimeNanos)
            if (!isFinishing) {
                choreographer.postFrameCallback(this)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = Color.rgb(13, 16, 25)
        window.navigationBarColor = Color.rgb(13, 16, 25)

        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(13, 16, 25))
        }
        val surface = SurfaceView(this)
        root.addView(
            surface,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val viewer = ModelViewer(surface)
        modelViewer = viewer
        viewer.scene.skybox = Skybox.Builder()
            .color(0.035f, 0.045f, 0.07f, 1.0f)
            .build(viewer.engine)
        viewer.view.antiAliasing = FilamentView.AntiAliasing.FXAA
        viewer.view.isPostProcessingEnabled = true

        val bytes = assets.open("kraft_scene.glb").use { it.readBytes() }
        modelBuffer = ByteBuffer.allocateDirect(bytes.size)
            .order(ByteOrder.nativeOrder())
            .apply {
                put(bytes)
                rewind()
            }
        viewer.loadModelGlb(modelBuffer!!)
        viewer.transformToUnitCube()

        surface.setOnTouchListener { _, event ->
            viewer.onTouchEvent(event)
            true
        }

        val badge = TextView(this).apply {
            text = "KRAFT   /   APERÇU ANDROID"
            textSize = 12f
            letterSpacing = 0.08f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(Color.rgb(224, 231, 245))
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.argb(210, 24, 30, 44))
                cornerRadius = dp(20).toFloat()
                setStroke(dp(1), Color.argb(100, 130, 151, 188))
            }
        }
        root.addView(
            badge,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            ).apply {
                leftMargin = dp(20)
                topMargin = dp(22)
            },
        )

        val hint = TextView(this).apply {
            text = "Filament  ·  cube + sol\nGlisser pour orbiter  ·  pincer pour zoomer"
            textSize = 13f
            setLineSpacing(dp(3).toFloat(), 1.0f)
            setTextColor(Color.rgb(214, 221, 236))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.argb(205, 24, 30, 44))
                cornerRadius = dp(16).toFloat()
            }
        }
        root.addView(
            hint,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
            ).apply {
                bottomMargin = dp(24)
            },
        )

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        choreographer.postFrameCallback(frameCallback)
    }

    override fun onPause() {
        choreographer.removeFrameCallback(frameCallback)
        super.onPause()
    }

    override fun onDestroy() {
        choreographer.removeFrameCallback(frameCallback)
        // ModelViewer libère l'Engine quand sa SurfaceView est détachée de la fenêtre.
        modelViewer = null
        modelBuffer = null
        super.onDestroy()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
