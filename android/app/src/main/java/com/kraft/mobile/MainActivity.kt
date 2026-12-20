package com.kraft.mobile

import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.activity.compose.setContent
import com.google.android.filament.utils.Utils
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectStore

internal enum class StudioOrientationMode(
    val preferenceValue: String,
    val title: String,
    val requestedOrientation: Int,
) {
    AUTOMATIC("automatic", "Auto", ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR),
    PORTRAIT("portrait", "Portrait", ActivityInfo.SCREEN_ORIENTATION_PORTRAIT),
    LANDSCAPE("landscape", "Paysage", ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);

    companion object {
        private const val PREFERENCES = "kraft_studio_preferences"
        private const val ORIENTATION_KEY = "editor_orientation"

        fun load(context: Context): StudioOrientationMode {
            val stored = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .getString(ORIENTATION_KEY, AUTOMATIC.preferenceValue)
            return entries.firstOrNull { it.preferenceValue == stored } ?: AUTOMATIC
        }

        fun save(context: Context, mode: StudioOrientationMode) {
            context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit().putString(ORIENTATION_KEY, mode.preferenceValue).apply()
        }
    }
}

class MainActivity : ComponentActivity() {
    companion object {
        init { Utils.init() }
    }

    private lateinit var viewportController: FilamentSceneController
    private var orientationMode by mutableStateOf(StudioOrientationMode.AUTOMATIC)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = android.graphics.Color.rgb(13, 16, 25)
        window.navigationBarColor = android.graphics.Color.rgb(13, 16, 25)
        orientationMode = StudioOrientationMode.load(this)
        requestedOrientation = orientationMode.requestedOrientation
        hideStatusBar()
        viewportController = FilamentSceneController()

        val savedProject = ProjectStore.loadMostRecent(this)
        val settings = getSharedPreferences("kraft_studio_preferences", MODE_PRIVATE)
        val seededStarterBefore = settings.getBoolean("starter_scene_seeded", false)
        val shouldSeedStarter = savedProject == null ||
            (!seededStarterBefore && savedProject.name == "Mon jeu" && savedProject.objects.isEmpty())
        val project = if (shouldSeedStarter) {
            val starter = KraftProject.starter(savedProject?.name ?: "Mon jeu").let { created ->
                savedProject?.let { created.copy(id = it.id) } ?: created
            }
            runCatching { ProjectStore.save(this, starter) }
                .onSuccess { settings.edit().putBoolean("starter_scene_seeded", true).apply() }
            starter
        } else {
            if (!seededStarterBefore) settings.edit().putBoolean("starter_scene_seeded", true).apply()
            savedProject ?: KraftProject.starter("Mon jeu")
        }

        setContent {
            MaterialTheme(colorScheme = kraftStudioColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D1019)) {
                    KraftStudioScreen(
                        viewportController = viewportController,
                        initialProject = project,
                        orientationMode = orientationMode,
                        onOrientationModeChange = ::applyOrientationMode,
                    )
                }
            }
        }
    }

    private fun applyOrientationMode(mode: StudioOrientationMode) {
        orientationMode = mode
        StudioOrientationMode.save(this, mode)
        requestedOrientation = mode.requestedOrientation
        hideStatusBar()
    }

    private fun hideStatusBar() {
        WindowInsetsControllerCompat(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideStatusBar()
    }

    override fun onResume() {
        super.onResume()
        hideStatusBar()
        if (::viewportController.isInitialized) viewportController.resume()
    }

    override fun onPause() {
        if (::viewportController.isInitialized) viewportController.pause()
        super.onPause()
    }

    override fun onDestroy() {
        if (::viewportController.isInitialized) viewportController.dispose()
        super.onDestroy()
    }
}

@Composable
private fun kraftStudioColorScheme() = darkColorScheme(
    primary = Color(0xFF83A9FF),
    onPrimary = Color(0xFF111826),
    secondary = Color(0xFF54C791),
    background = Color(0xFF0D1019),
    surface = Color(0xFF171D2A),
    onSurface = Color(0xFFE1E7F2),
)
