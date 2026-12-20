package com.kraft.mobile

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.activity.compose.setContent
import com.google.android.filament.utils.Utils
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectStore

class MainActivity : ComponentActivity() {
    companion object {
        init { Utils.init() }
    }

    private lateinit var viewportController: FilamentSceneController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = android.graphics.Color.rgb(13, 16, 25)
        window.navigationBarColor = android.graphics.Color.rgb(13, 16, 25)
        viewportController = FilamentSceneController()

        val project = ProjectStore.loadMostRecent(this) ?: KraftProject.empty("Mon jeu").also {
            runCatching { ProjectStore.save(this, it) }
        }

        setContent {
            MaterialTheme(colorScheme = kraftStudioColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D1019)) {
                    KraftStudioScreen(viewportController, project)
                }
            }
        }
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

@Composable
private fun kraftStudioColorScheme() = darkColorScheme(
    primary = Color(0xFF83A9FF),
    onPrimary = Color(0xFF111826),
    secondary = Color(0xFF54C791),
    background = Color(0xFF0D1019),
    surface = Color(0xFF171D2A),
    onSurface = Color(0xFFE1E7F2),
)
