package com.kraft.mobile

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.KraftProject
import com.kraft.mobile.editor.ProjectStore
import com.kraft.mobile.editor.ProjectSummary
import java.io.File
import java.text.DateFormat
import java.util.Date

/**
 * Mandatory application home screen. The editor is reachable ONLY from here,
 * after the user explicitly creates or opens a project — no project is loaded
 * or seeded automatically at startup.
 */
@Composable
internal fun HomeScreen(
    orientationMode: StudioOrientationMode,
    onOrientationModeChange: (StudioOrientationMode) -> Unit,
    onOpenProject: (String) -> Unit,
) {
    val context = LocalContext.current
    var showNewProject by remember { mutableStateOf(false) }
    var newProjectName by remember { mutableStateOf("Mon jeu") }
    var useStarterScene by remember { mutableStateOf(true) }
    var showSettings by remember { mutableStateOf(false) }

    // Fresh list on every entry to this screen (state is re-created when the
    // route switches back from the editor).
    val projects = remember { ProjectStore.list(context) }
    val recents = projects.take(3)
    val dateFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("KRAFT STUDIO", color = StudioText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text("Moteur de jeu 3D · éditeur Android", color = StudioMuted, fontSize = 13.sp)
        Spacer(Modifier.height(26.dp))

        Button(
            onClick = { showNewProject = true },
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = StudioAccent, contentColor = Color(0xFF111826)),
        ) {
            Text("＋  Nouveau projet", fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }

        Spacer(Modifier.height(26.dp))

        if (projects.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = StudioPanel,
            ) {
                Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Aucun projet pour l'instant", color = StudioText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Crée ton premier jeu : la scène s'ouvrira dans l'éditeur.",
                        color = StudioMuted,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        if (recents.isNotEmpty()) {
            SectionHeader("RÉCENTS")
            recents.forEach { summary ->
                ProjectRow(summary, dateFormat.format(Date(summary.modifiedAt))) { onOpenProject(summary.id) }
            }
            Spacer(Modifier.height(14.dp))
        }

        if (projects.size > recents.size) {
            SectionHeader("TOUS LES PROJETS")
            projects.drop(recents.size).forEach { summary ->
                ProjectRow(summary, dateFormat.format(Date(summary.modifiedAt))) { onOpenProject(summary.id) }
            }
            Spacer(Modifier.height(14.dp))
        }

        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { showSettings = true },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(14.dp),
        ) {
            Text("Paramètres", fontSize = 14.sp)
        }

        Spacer(Modifier.height(22.dp))
        Text(aboutLine(context), color = StudioMuted, fontSize = 10.sp)
    }

    if (showNewProject) {
        NewProjectDialog(
            name = newProjectName,
            onNameChange = { newProjectName = it },
            useStarterScene = useStarterScene,
            onStarterSceneChange = { useStarterScene = it },
            onCreate = {
                val name = newProjectName.trim().ifBlank { "Mon jeu" }
                val project = if (useStarterScene) KraftProject.starter(name) else KraftProject.empty(name)
                val saved = runCatching { ProjectStore.save(context, project) }
                if (saved.isSuccess) {
                    showNewProject = false
                    onOpenProject(project.id)
                } else {
                    // Keep the dialog open: the failure is surfaced by the exception
                    // message rather than silently dropping the creation.
                    saved.exceptionOrNull()?.let { error ->
                        android.widget.Toast.makeText(
                            context,
                            "Création impossible : ${error.message}",
                            android.widget.Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            },
            onDismiss = { showNewProject = false },
        )
    }

    if (showSettings) {
        SettingsDialog(
            current = orientationMode,
            onOrientationSelect = onOrientationModeChange,
            onDismiss = { showSettings = false },
        )
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        title,
        color = StudioMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.fillMaxWidth().padding(start = 2.dp, top = 14.dp, bottom = 8.dp),
    )
}

@Composable
private fun ProjectRow(summary: ProjectSummary, modifiedLabel: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp).clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = StudioPanel,
    ) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(summary.name, color = StudioText, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                Text("Modifié · $modifiedLabel", color = StudioMuted, fontSize = 10.sp, maxLines = 1)
            }
            Text("Ouvrir ›", color = StudioAccent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Real application settings: orientation, local storage usage, about. */
@Composable
private fun SettingsDialog(
    current: StudioOrientationMode,
    onOrientationSelect: (StudioOrientationMode) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val storageLine = remember { storageUsageLine(context) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Paramètres") },
        text = {
            Column {
                Text("Orientation de l'éditeur", color = StudioText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                StudioOrientationMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onOrientationSelect(mode) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = current == mode, onClick = { onOrientationSelect(mode) })
                        Text(mode.title, color = StudioText, fontSize = 13.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Stockage local", color = StudioText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(storageLine, color = StudioMuted, fontSize = 12.sp)
                Spacer(Modifier.height(10.dp))
                Text("À propos", color = StudioText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Text(aboutLine(context), color = StudioMuted, fontSize = 11.sp)
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}

private fun aboutLine(context: Context): String {
    val version = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"
    return "Kraft Studio $version · moteur C++ + Filament 1.75.1 · licence MIT"
}

private fun storageUsageLine(context: Context): String {
    val projects = ProjectStore.list(context)
    val projectsDir = File(context.filesDir, "kraft-projects")
    val assetsDir = File(context.filesDir, "kraft-project-assets")
    val bytes = (projectsDir.listFiles()?.sumOf { it.length() } ?: 0L) +
        (assetsDir.listFiles()?.sumOf { dir -> dir.listFiles()?.sumOf { it.length() } ?: 0L } ?: 0L)
    val size = when {
        bytes >= 1024 * 1024 -> String.format(java.util.Locale.FRANCE, "%.1f Mio", bytes / (1024.0 * 1024.0))
        bytes >= 1024 -> String.format(java.util.Locale.FRANCE, "%.0f Kio", bytes / 1024.0)
        else -> "$bytes o"
    }
    return "${projects.size} projet(s) · $size sur cet appareil"
}
