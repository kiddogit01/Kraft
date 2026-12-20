package com.kraft.mobile.editor

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** The generated scene GLB must stay a valid, self-contained glTF 2.0 document. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GlbSceneBuilderTest {

    private fun jsonChunk(bytes: ByteArray): JSONObject {
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, header.int) // "glTF"
        assertEquals(2, header.int)
        assertEquals(bytes.size, header.int)
        val jsonLength = header.int
        assertEquals(0x4E4F534A, header.int) // "JSON"
        val text = String(bytes, 20, jsonLength, Charsets.UTF_8).trimEnd { it.code <= 0x20 }
        return JSONObject(text)
    }

    @Test
    fun starterSceneBuildsAValidSelfContainedGlb() {
        val project = KraftProject.starter("Scène test")
        val bytes = GlbSceneBuilder.build(project)
        // Throws when the GLB is not valid, self-contained glTF 2.0.
        GlbSceneBuilder.validateImportedGlb(bytes)

        val json = jsonChunk(bytes)
        assertEquals("2.0", json.getJSONObject("asset").getString("version"))
        assertEquals("Kraft Studio", json.getJSONObject("asset").getString("generator"))

        val materials = json.getJSONArray("materials")
        assertEquals(project.objects.size, materials.length())
        val groundMaterial = materials.getJSONObject(0)
        assertEquals(0.0, groundMaterial.getJSONObject("pbrMetallicRoughness")
            .getDouble("metallicFactor"), 0.0001)
        assertEquals(0.68, groundMaterial.getJSONObject("pbrMetallicRoughness")
            .getDouble("roughnessFactor"), 0.0001)

        val nodes = json.getJSONArray("nodes")
        assertEquals(project.objects.size, nodes.length())
        for (index in 0 until nodes.length()) {
            val node = nodes.getJSONObject(index)
            assertTrue(node.getString("name").startsWith("kraft_"))
            assertTrue(node.has("translation"))
            assertTrue(node.has("rotation"))
            assertTrue(node.has("scale"))
        }
    }

    @Test
    fun primitiveMaterialsCarryEditedPbrFactors() {
        val project = KraftProject.starter("PBR")
        project.objects[1].metallicFactor = 0.9f
        project.objects[1].roughnessFactor = 0.15f
        val json = jsonChunk(GlbSceneBuilder.build(project))
        val cubeMaterial = json.getJSONArray("materials").getJSONObject(1)
        val pbr = cubeMaterial.getJSONObject("pbrMetallicRoughness")
        assertEquals(0.9, pbr.getDouble("metallicFactor"), 0.0001)
        assertEquals(0.15, pbr.getDouble("roughnessFactor"), 0.0001)
    }

    @Test
    fun validateRejectsGarbageAndTruncatedFiles() {
        assertThrows(IllegalArgumentException::class.java) {
            GlbSceneBuilder.validateImportedGlb(byteArrayOf(1, 2, 3))
        }
        val valid = GlbSceneBuilder.build(KraftProject.starter("Tronqué"))
        val truncated = valid.copyOf(valid.size - 16)
        assertThrows(IllegalArgumentException::class.java) {
            GlbSceneBuilder.validateImportedGlb(truncated)
        }
    }

    @Test
    fun validateRejectsExternalBufferReferences() {
        // Minimal glTF 2.0 shell that points at an external .bin — must be refused.
        val json = """{"asset":{"version":"2.0"},"buffers":[{"uri":"scene.bin","byteLength":4}]}"""
        val jsonBytes = json.toByteArray(Charsets.UTF_8)
        val padded = jsonBytes + ByteArray((4 - jsonBytes.size % 4) % 4) { 0x20 }
        val total = 12 + 8 + padded.size
        val bytes = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67)
            .putInt(2)
            .putInt(total)
            .putInt(padded.size)
            .putInt(0x4E4F534A)
            .put(padded)
            .array()
        assertThrows(IllegalArgumentException::class.java) {
            GlbSceneBuilder.validateImportedGlb(bytes)
        }
    }
}
