package com.kraft.mobile

import android.content.Context
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.google.android.filament.utils.Utils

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

/**
 * Launcher activity. Starts on the HOME screen (see [KraftApp]): no project is
 * seeded or loaded automatically — the editor opens only after an explicit
 * create/open action from the user.
 *
 * Edge-to-edge (targetSdk 35 default): the app draws behind the system bars, so
 * every screen pads its content with `WindowInsets.safeDrawing` to keep the UI
 * out of the status bar, display cutouts and the navigation bar (gesture mode
 * included). System bar colors are not forced and the status bar is never hidden.
 */
class MainActivity : ComponentActivity() {
    companion object {
        init {
            Utils.init()
        }
    }

    private lateinit var viewportController: FilamentSceneController
    private var orientationMode by mutableStateOf(StudioOrientationMode.AUTOMATIC)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        orientationMode = StudioOrientationMode.load(this)
        requestedOrientation = orientationMode.requestedOrientation
        viewportController = FilamentSceneController()
        setContent {
            MaterialTheme(colorScheme = kraftStudioColorScheme()) {
                KraftApp(
                    viewportController = viewportController,
                    orientationMode = orientationMode,
                    onOrientationModeChange = ::applyOrientationMode,
                )
            }
        }
    }

    private fun applyOrientationMode(mode: StudioOrientationMode) {
        orientationMode = mode
        StudioOrientationMode.save(this, mode)
        requestedOrientation = mode.requestedOrientation
    }

    override fun onResume() {
        super.onResume()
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

/**
 * Root of the UI: mandatory home screen ⇄ editor router. The initial state is
 * always [StudioRoute.Home]; the editor is entered only through
 * [StudioRouter.openProject] (explicit create or open).
 */
@Composable
internal fun KraftApp(
    viewportController: FilamentSceneController,
    orientationMode: StudioOrientationMode,
    onOrientationModeChange: (StudioOrientationMode) -> Unit,
) {
    val router = rememberSaveable(saver = StudioRouter.Saver) { StudioRouter() }
    Surface(Modifier.fillMaxSize(), color = Color(0xFF0D1019)) {
        Box(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)) {
            when (val route = router.current) {
                StudioRoute.Home -> HomeScreen(
                    orientationMode = orientationMode,
                    onOrientationModeChange = onOrientationModeChange,
                    onOpenProject = { id -> router.openProject(id) },
                )
                is StudioRoute.Editor -> KraftStudioScreen(
                    viewportController = viewportController,
                    projectId = route.projectId,
                    orientationMode = orientationMode,
                    onOrientationModeChange = onOrientationModeChange,
                    onExit = { router.closeEditor() },
                )
            }
        }
    }
}
