package com.kraft.mobile.editor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * kraft-project document tests: schema authority, v1 → v2 migration and validation.
 * These run on the JVM with real org.json / android.graphics implementations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class KraftProjectSchemaTest {

    private fun v1Document(
        components: String = """
            {"type": "Transform", "position": [1.0, 2.0, 3.0], "rotationDegrees": [0.0, 45.0, 0.0], "scale": [1.0, 1.0, 1.0]},
            {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFF0000",
             "metallicFactor": 0.4, "roughnessFactor": 0.25, "modelAsset": "crate-9.glb"},
            {"type": "FutureComponent", "enabled": true, "level": 3}
        """.trimIndent(),
    ): String = """
        {
          "format": "kraft-project",
          "version": 1,
          "projectId": "migration-001",
          "name": "Migration",
          "scene": {"objects": [
            {"id": "crate-001", "name": "Caisse", "components": [
              $components
            ]}
          ]}
        }
    """.trimIndent()

    @Test
    fun starterProjectRoundTripsWithoutLoss() {
        val original = KraftProject.starter("Aller-retour")
        val loaded = KraftProject.fromJson(JSONObject(original.toJson().toString()))
        assertEquals(original.id, loaded.id)
        assertEquals(original.name, loaded.name)
        assertEquals(original.objects.size, loaded.objects.size)
        val ground = loaded.objects[0]
        assertEquals("Sol", ground.name)
        assertEquals(PrimitiveKind.PLANE, ground.primitive)
        assertEquals(-0.52f, ground.position.y, 0.0001f)
        val cube = loaded.objects[1]
        assertEquals(70f, cube.spinDegreesPerSecond, 0.0001f)
        assertEquals(2, original.toJson().getInt("version"))
    }

    @Test
    fun versionOneDocumentMigratesToVersionTwoWithFullFidelity() {
        val loaded = KraftProject.fromJson(JSONObject(v1Document()))
        val crate = loaded.objects.single()
        assertEquals(0.4f, crate.metallicFactor, 0.0001f)
        assertEquals(0.25f, crate.roughnessFactor, 0.0001f)
        assertEquals("crate-9.glb", crate.modelAsset)
        assertEquals(1, crate.extraComponents.size)
        assertTrue(crate.extraComponents.single().contains("FutureComponent"))

        val saved = loaded.toJson()
        assertEquals(2, saved.getInt("version"))
        val components = saved.getJSONObject("scene").getJSONArray("objects")
            .getJSONObject(0).getJSONArray("components")
        var sawMaterial = false
        var sawUnknown = false
        for (index in 0 until components.length()) {
            val component = components.getJSONObject(index)
            when (component.optString("type")) {
                "MeshRenderer" -> {
                    assertEquals(0.4, component.getDouble("metallicFactor"), 0.0001)
                    assertEquals(0.25, component.getDouble("roughnessFactor"), 0.0001)
                    assertEquals("crate-9.glb", component.getString("modelAsset"))
                    sawMaterial = true
                }
                "FutureComponent" -> {
                    assertEquals(3, component.getInt("level"))
                    sawUnknown = true
                }
            }
        }
        assertTrue(sawMaterial)
        assertTrue(sawUnknown)

        // A second load/save cycle is stable: no drift, no data loss.
        val reloaded = KraftProject.fromJson(JSONObject(saved.toString()))
        assertEquals(saved.toString(), reloaded.toJson().toString())
    }

    @Test
    fun versionOneWithoutMaterialFieldsUsesDocumentedDefaults() {
        val minimal = """
            {"format": "kraft-project", "version": 1, "projectId": "min-1", "name": "Minimal",
             "scene": {"objects": [
               {"id": "m1", "name": "M", "components": [
                 {"type": "Transform", "position": [0,0,0], "rotationDegrees": [0,0,0], "scale": [1,1,1]},
                 {"type": "MeshRenderer", "primitive": "sphere", "colorArgb": "#FF112233"}
               ]}
             ]}}
        """.trimIndent()
        val loaded = KraftProject.fromJson(JSONObject(minimal))
        val object1 = loaded.objects.single()
        assertEquals(0f, object1.metallicFactor, 0.0001f)
        assertEquals(0.68f, object1.roughnessFactor, 0.0001f)
        assertEquals(null, object1.modelAsset)
    }

    @Test
    fun rejectsUnsupportedVersionsAndFormats() {
        assertThrows(IllegalArgumentException::class.java) {
            KraftProject.fromJson(JSONObject(
                """{"format": "kraft-project", "version": 99, "scene": {"objects": []}}""",
            ))
        }
        assertThrows(IllegalArgumentException::class.java) {
            KraftProject.fromJson(JSONObject(
                """{"format": "other", "version": 2, "scene": {"objects": []}}""",
            ))
        }
    }

    @Test
    fun rejectsInvalidMaterialsAssetsAndIds() {
        assertThrows(IllegalArgumentException::class.java) {
            KraftProject.fromJson(JSONObject(v1Document(
                """
                {"type": "Transform", "position": [0,0,0], "rotationDegrees": [0,0,0], "scale": [1,1,1]},
                {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFFFFFF", "metallicFactor": 1.5}
                """.trimIndent(),
            )))
        }
        assertThrows(IllegalArgumentException::class.java) {
            KraftProject.fromJson(JSONObject(v1Document(
                """
                {"type": "Transform", "position": [0,0,0], "rotationDegrees": [0,0,0], "scale": [1,1,1]},
                {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFFFFFF", "modelAsset": "../evil.glb"}
                """.trimIndent(),
            )))
        }
        val duplicate = """
            {"format": "kraft-project", "version": 1, "projectId": "dup-1", "name": "Dup",
             "scene": {"objects": [
               {"id": "same", "name": "A", "components": []},
               {"id": "same", "name": "B", "components": []}
             ]}}
        """.trimIndent()
        assertThrows(IllegalArgumentException::class.java) {
            KraftProject.fromJson(JSONObject(duplicate))
        }
    }

    @Test
    fun saveValidationEnforcesDocumentedLimits() {
        val project = KraftProject.starter("Limites")
        project.objects[0] = project.objects[0].copy(id = "same")
        project.objects[1] = project.objects[1].copy(id = "same")
        val store = org.robolectric.RuntimeEnvironment.getApplication()
        assertThrows(IllegalArgumentException::class.java) {
            ProjectStore.save(store, project)
        }
        assertFalse(ProjectStore.list(store).any { it.name == "Limites" })
    }

    @Test
    fun v2DocumentIsAcceptedAsInput() {
        val v2 = KraftProject.starter("V2").toJson().toString()
        val loaded = KraftProject.fromJson(JSONObject(v2))
        assertEquals("V2", loaded.name)
        assertNotNull(loaded.objects.firstOrNull())
        assertEquals(2, JSONObject(v2).getInt("version"))
    }
}
