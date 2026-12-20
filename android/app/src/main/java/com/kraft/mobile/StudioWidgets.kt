package com.kraft.mobile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kraft.mobile.editor.AutosavePhase
import com.kraft.mobile.editor.AutosaveStatus
import java.util.Locale

/** Compact toolbar/button primitive used across every editor panel. */
@Composable
internal fun CompactButton(
    text: String,
    onClick: () -> Unit,
    accent: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(36.dp),
        shape = RoundedCornerShape(10.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (accent) StudioAccent else StudioPanelRaised,
            contentColor = if (accent) Color(0xFF111826) else StudioText,
        ),
    ) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

/**
 * Application header: back-to-home, product/project name, autosave indicator,
 * open/save actions.
 */
@Composable
internal fun StudioTopBar(
    projectName: String,
    dirty: Boolean,
    autosaveStatus: AutosaveStatus?,
    onHome: () -> Unit,
    onOpen: () -> Unit,
    onSave: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().background(StudioPanel).padding(start = 4.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextButton(onClick = onHome) { Text("‹ Accueil", fontSize = 11.sp) }
        Column(Modifier.weight(1f)) {
            Text("KRAFT STUDIO", color = StudioText, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    projectName + if (dirty) "  •" else "",
                    color = if (dirty) StudioAccent else StudioMuted,
                    fontSize = 10.sp,
                    maxLines = 1,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
            autosaveStatus?.let { AutosaveCaption(it) }
        }
        TextButton(onClick = onOpen) { Text("Ouvrir", fontSize = 11.sp) }
        TextButton(onClick = onSave) { Text("Sauver", fontSize = 11.sp) }
    }
}

/** One-line autosave state: pending / saving / saved-with-time / failure. */
@Composable
private fun AutosaveCaption(status: AutosaveStatus) {
    val label: String
    val color: Color
    when (status.phase) {
        AutosavePhase.PENDING -> {
            label = "Modifications non enregistrées…"
            color = StudioMuted
        }
        AutosavePhase.SAVING -> {
            label = "Enregistrement…"
            color = StudioAccent
        }
        AutosavePhase.IDLE -> {
            if (status.lastSavedAtMillis == null) return
            label = "Enregistré · " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                .format(java.util.Date(status.lastSavedAtMillis))
            color = StudioMuted
        }
        AutosavePhase.FAILED -> {
            label = "Échec : " + (status.message ?: "sauvegarde impossible")
            color = Color(0xFFFF7777)
        }
    }
    Text(label, color = color, fontSize = 9.sp, maxLines = 1)
}

/** Three-axis numeric field row (position / rotation / scale). */
@Composable
internal fun AxisFieldRow(
    label: String,
    x: String,
    onX: (String) -> Unit,
    y: String,
    onY: (String) -> Unit,
    z: String,
    onZ: (String) -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = StudioMuted, fontSize = 10.sp, modifier = Modifier.width(66.dp))
        AxisField("X", x, onX, Modifier.weight(1f))
        AxisField("Y", y, onY, Modifier.weight(1f))
        AxisField("Z", z, onZ, Modifier.weight(1f))
    }
}

@Composable
internal fun AxisField(label: String, value: String, onValueChange: (String) -> Unit, modifier: Modifier) {
    OutlinedTextField(
        value = value,
        onValueChange = { incoming ->
            if (incoming.length <= 12 && incoming.all { it.isDigit() || it in ".-" }) onValueChange(incoming)
        },
        modifier = modifier.heightIn(min = 52.dp),
        label = { Text(label, fontSize = 9.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
    )
}

/** Shared numeric formatting for inspector fields. */
internal fun Float.asText(): String =
    if (this % 1f == 0f) toInt().toString() else String.format(Locale.US, "%.2f", this)
