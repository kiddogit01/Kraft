package com.kraft.mobile.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.ByteArrayOutputStream

internal data class ImportedGlb(val displayName: String, val bytes: ByteArray)

internal fun readImportedGlb(context: Context, uri: Uri): ImportedGlb {
    val displayName = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (index >= 0) cursor.getString(index) else null
            } else null
        }
    }.getOrNull().orEmpty().ifBlank { "Modele.glb" }
    require(displayName.substringAfterLast('/').endsWith(".glb", ignoreCase = true)) {
        "Choisis un fichier .glb. Les fichiers .gltf avec ressources séparées ne sont pas encore pris en charge."
    }

    val output = ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    context.contentResolver.openInputStream(uri)?.use { input ->
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size().toLong() + count <= MAX_IMPORTED_GLB_BYTES) {
                "Le modèle dépasse la limite de 128 Mio."
            }
            output.write(buffer, 0, count)
        }
    } ?: error("Impossible de lire le fichier sélectionné.")

    val bytes = output.toByteArray()
    GlbSceneBuilder.validateImportedGlb(bytes)
    return ImportedGlb(displayName.substringAfterLast('/').removeSuffixIgnoreCase(".glb"), bytes)
}

private const val MAX_IMPORTED_GLB_BYTES = 128L * 1024 * 1024

private fun String.removeSuffixIgnoreCase(suffix: String): String =
    if (endsWith(suffix, ignoreCase = true)) dropLast(suffix.length) else this
