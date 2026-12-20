package com.kraft.mobile

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.ProjectSummary

/** Dialog: create a new project (optional starter scene). */
@Composable
internal fun NewProjectDialog(
    name: String,
    onNameChange: (String) -> Unit,
    useStarterScene: Boolean,
    onStarterSceneChange: (Boolean) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Créer un projet") },
        text = {
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { onNameChange(it.take(48)) },
                    label = { Text("Nom du projet") },
                    singleLine = true,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = useStarterScene, onCheckedChange = onStarterSceneChange)
                    Text("Charger une scène de départ (sol + objets + rotation)", fontSize = 12.sp)
                }
            }
        },
        confirmButton = { TextButton(onClick = onCreate) { Text("Créer") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}

/** Dialog: list and open saved projects. */
@Composable
internal fun OpenProjectDialog(
    projects: List<ProjectSummary>,
    onOpen: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ouvrir un projet") },
        text = {
            if (projects.isEmpty()) {
                Text("Aucun projet sauvegardé sur cet appareil.")
            } else {
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                    projects.forEach { summary ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpen(summary.id) },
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
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}

/** Dialog: editor orientation preference (Auto / Portrait / Landscape). */
@Composable
internal fun OrientationDialog(
    current: StudioOrientationMode,
    onSelect: (StudioOrientationMode) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Orientation de l'éditeur") },
        text = {
            Column {
                StudioOrientationMode.entries.forEach { mode ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onSelect(mode) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = current == mode,
                            onClick = { onSelect(mode) },
                        )
                        Column {
                            Text(mode.title, color = StudioText)
                            Text(
                                when (mode) {
                                    StudioOrientationMode.AUTOMATIC -> "Suit le capteur du téléphone."
                                    StudioOrientationMode.PORTRAIT -> "Verrouille l'écran en portrait."
                                    StudioOrientationMode.LANDSCAPE -> "Verrouille l'écran en paysage."
                                },
                                color = StudioMuted,
                                fontSize = 10.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Fermer") } },
    )
}

/** Dialog: confirm object deletion. */
@Composable
internal fun DeleteObjectDialog(
    objectName: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Supprimer $objectName ?") },
        text = { Text("L'objet sera retiré de la scène. Cette action sera sauvegardée avec le projet.") },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("Supprimer", color = Color(0xFFFF7777)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
    )
}
