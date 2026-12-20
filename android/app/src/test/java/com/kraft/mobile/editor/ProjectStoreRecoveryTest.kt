package com.kraft.mobile.editor

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * Crash-recovery tests for the project store: a corrupt or missing primary
 * document must fall back to the last valid copy (`.backup`, then `.tmp`).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProjectStoreRecoveryTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private fun projectDir(): File = File(context.filesDir, "kraft-projects")

    private fun primaryFile(id: String): File = File(projectDir(), "$id.kraft.json")

    @Test
    fun corruptPrimaryFallsBackToBackup() {
        val project = KraftProject.starter("Récupération backup")
        ProjectStore.save(context, project)
        val primary = primaryFile(project.id)
        val backup = File(projectDir(), "${project.id}.backup")
        primary.copyTo(backup, overwrite = true)
        primary.writeText("{ JSON corrompu — crash pendant l'écriture ")

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull("le backup doit être utilisé quand le principal est corrompu", loaded)
        assertEquals("Récupération backup", loaded!!.name)
        assertEquals(project.objects.size, loaded.objects.size)
    }

    @Test
    fun missingPrimaryLoadsTmpCopy() {
        val project = KraftProject.starter("Récupération tmp")
        ProjectStore.save(context, project)
        val primary = primaryFile(project.id)
        val tmp = File(projectDir(), "${project.id}.tmp")
        primary.copyTo(tmp, overwrite = true)
        primary.delete()

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull("un .tmp valide doit être récupéré", loaded)
        assertEquals("Récupération tmp", loaded!!.name)
    }

    @Test
    fun primaryIsValidWinsOverFallbacks() {
        val project = KraftProject.starter("Principal valide")
        ProjectStore.save(context, project)
        val primary = primaryFile(project.id)
        File(projectDir(), "${project.id}.backup").writeText(
            KraftProject.starter("Ancien backup").toJson().toString(),
        )

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull(loaded)
        assertEquals("Principal valide", loaded!!.name)
    }

    @Test
    fun everythingCorruptReturnsNullWithoutThrowing() {
        val project = KraftProject.starter("Perdu")
        ProjectStore.save(context, project)
        primaryFile(project.id).writeText("{{{{")
        File(projectDir(), "${project.id}.backup").writeText("pas du json")

        val loaded = ProjectStore.load(context, project.id)
        assertNull(loaded)
    }

    @Test
    fun loadRejectsMalformedIdentifier() {
        assertNull(ProjectStore.load(context, "../../etc/passwd"))
    }
}
