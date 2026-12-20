package com.kraft.mobile.editor

import android.content.Context
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** Save / load / restore tests for the private project store (atomic writes). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ProjectStoreTest {

    private val context: Context
        get() = RuntimeEnvironment.getApplication()

    private fun projectDir(): File = File(context.filesDir, "kraft-projects")

    @Test
    fun saveThenLoadRestoresTheSameProject() {
        val project = KraftProject.starter("Restauration")
        project.objects[0].position.y = -1.25f
        project.objects[1].scriptSource = "function on_update(dt) end"
        ProjectStore.save(context, project)

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull(loaded)
        assertEquals(project.id, loaded!!.id)
        assertEquals("Restauration", loaded.name)
        assertEquals(project.objects.size, loaded.objects.size)
        assertEquals(-1.25f, loaded.objects[0].position.y, 0.0001f)
        assertEquals("function on_update(dt) end", loaded.objects[1].scriptSource)
        assertEquals(2, loaded.toJson().getInt("version"))
    }

    @Test
    fun saveOverwritesPreviousContentWithoutLosingNewEdits() {
        val project = KraftProject.starter("Édition")
        ProjectStore.save(context, project)
        project.objects[1].position.x = 4.5f
        project.name = "Édition v2"
        ProjectStore.save(context, project)

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull(loaded)
        assertEquals("Édition v2", loaded!!.name)
        assertEquals(4.5f, loaded.objects[1].position.x, 0.0001f)
        // Only one document file per project: no .tmp/.backup leftovers.
        val files = projectDir().listFiles { f -> f.name.startsWith(project.id) }.orEmpty()
        assertEquals(1, files.size)
        assertEquals("${project.id}.kraft.json", files[0].name)
    }

    @Test
    fun loadMissingOrCorruptProjectReturnsNullWithoutThrowing() {
        assertNull(ProjectStore.load(context, "no-such-project"))
        val corrupt = File(projectDir(), "corrupt-1.kraft.json").apply {
            parentFile?.mkdirs()
            writeText("{ this is not json")
        }
        assertNull(ProjectStore.load(context, "corrupt-1"))
        assertTrue(corrupt.exists())
        assertFalse(ProjectStore.list(context).any { it.id == "corrupt-1" })
    }

    @Test
    fun listReturnsProjectsNewestFirst() {
        ProjectStore.save(context, KraftProject.empty("Premier"))
        Thread.sleep(10)
        ProjectStore.save(context, KraftProject.empty("Second"))
        val summaries = ProjectStore.list(context)
        assertEquals(listOf("Second", "Premier"), summaries.map { it.name })
    }

    @Test
    fun saveRejectsDuplicateIdsAndOversizedScripts() {
        val duplicate = KraftProject.starter("Duplicata")
        duplicate.objects[0] = duplicate.objects[0].copy(id = "same-id")
        duplicate.objects[1] = duplicate.objects[1].copy(id = "same-id")
        assertThrows(IllegalArgumentException::class.java) {
            ProjectStore.save(context, duplicate)
        }

        val oversized = KraftProject.starter("Script géant")
        oversized.objects[1].scriptSource = "a".repeat(64 * 1024 + 1)
        assertThrows(IllegalArgumentException::class.java) {
            ProjectStore.save(context, oversized)
        }
    }

    @Test
    fun v1DocumentOnDiskIsMigratedOnNextSave() {
        // A file written by the previous release (format version 1).
        val id = "legacy-project1"
        val legacy = JSONObject()
            .put("format", "kraft-project")
            .put("version", 1)
            .put("projectId", id)
            .put("name", "Hérité")
            .put(
                "scene",
                JSONObject().put(
                    "objects",
                    org.json.JSONArray().put(
                        JSONObject().put("id", "old-1").put("name", "Ancien").put(
                            "components",
                            org.json.JSONArray()
                                .put(
                                    JSONObject()
                                        .put("type", "Transform")
                                        .put("position", org.json.JSONArray(listOf(1, 2, 3)))
                                        .put("rotationDegrees", org.json.JSONArray(listOf(0, 0, 0)))
                                        .put("scale", org.json.JSONArray(listOf(1, 1, 1))),
                                )
                                .put(
                                    JSONObject()
                                        .put("type", "MeshRenderer")
                                        .put("primitive", "cube")
                                        .put("colorArgb", "#FFE87030")
                                        .put("metallicFactor", 0.3)
                                        .put("roughnessFactor", 0.7),
                                )
                                .put(JSONObject().put("type", "FutureComponent").put("flag", true)),
                        ),
                    ),
                ),
            )
        projectDir().mkdirs()
        File(projectDir(), "$id.kraft.json").writeText(legacy.toString())

        val loaded = ProjectStore.load(context, id)
        assertNotNull(loaded)
        assertEquals("Hérité", loaded!!.name)
        assertEquals(0.3f, loaded.objects[0].metallicFactor, 0.0001f)
        assertEquals(1, loaded.objects[0].extraComponents.size)

        ProjectStore.save(context, loaded)
        val migrated = JSONObject(File(projectDir(), "$id.kraft.json").readText())
        assertEquals(2, migrated.getInt("version"))
        val components = migrated.getJSONObject("scene").getJSONArray("objects")
            .getJSONObject(0).getJSONArray("components")
        var sawUnknown = false
        for (index in 0 until components.length()) {
            if (components.getJSONObject(index).optString("type") == "FutureComponent") sawUnknown = true
        }
        assertTrue(sawUnknown)
    }

    @Test
    fun loadMaterializesProjectAssetsForReferencedGlb() {
        val project = KraftProject.empty("Avec modèle")
        val assetName = "model-abc.glb"
        project.assets[assetName] = byteArrayOf(1, 2, 3, 4)
        project.objects += SceneObject(name = "Modèle", modelAsset = assetName)
        ProjectStore.save(context, project)

        val loaded = ProjectStore.load(context, project.id)
        assertNotNull(loaded)
        assertTrue(loaded!!.assets.containsKey(assetName))
        assertTrue(loaded.objects[0].modelAsset == assetName)
    }
}
