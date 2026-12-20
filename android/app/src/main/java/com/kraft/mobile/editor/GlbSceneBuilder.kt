package com.kraft.mobile.editor

import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Builds a self-contained glTF 2.0 scene from the editable project document. */
object GlbSceneBuilder {
    private data class Range(val offset: Int, val length: Int)
    private data class Geometry(val positions: FloatArray, val normals: FloatArray, val indices: IntArray)

    fun validateImportedGlb(bytes: ByteArray) {
        require(bytes.size in 20..(128 * 1024 * 1024)) { "Le fichier GLB est vide ou dépasse 128 Mio." }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(header.int == 0x46546C67) { "Le fichier sélectionné n'est pas un GLB valide." }
        require(header.int == 2) { "Seuls les fichiers GLB glTF 2.0 sont pris en charge." }
        require(header.int == bytes.size) { "La longueur déclarée dans le fichier GLB est incorrecte." }
        val jsonLength = header.int
        require(header.int == 0x4E4F534A && jsonLength > 0 && jsonLength <= bytes.size - 20) {
            "Le bloc JSON du fichier GLB est invalide."
        }
        val jsonText = String(bytes, 20, jsonLength, Charsets.UTF_8).trimEnd { it.code <= 0x20 }
        val json = JSONObject(jsonText)
        require(json.optJSONObject("asset")?.optString("version") == "2.0") {
            "Le fichier ne déclare pas glTF 2.0."
        }
        val buffers = json.optJSONArray("buffers") ?: JSONArray()
        for (index in 0 until buffers.length()) {
            require(!buffers.getJSONObject(index).has("uri")) {
                "Le GLB dépend d'un fichier buffer externe. Réexporte le modèle en GLB autonome."
            }
        }
    }

    fun build(project: KraftProject): ByteArray {
        val binary = ByteArrayOutputStream()
        val bufferViews = JSONArray()
        val accessors = JSONArray()
        val meshes = JSONArray()
        val materials = JSONArray()
        val nodes = JSONArray()
        val sceneNodes = JSONArray()

        project.objects.filter { it.modelAsset == null }.forEach { obj ->
            val geometry = geometry(obj.primitive)
            val positionRange = appendAligned(binary, floatBytes(geometry.positions))
            val normalRange = appendAligned(binary, floatBytes(geometry.normals))
            val indexRange = appendAligned(binary, indexBytes(geometry.indices))

            val positionView = bufferViews.length()
            bufferViews.put(bufferView(positionRange, 34962))
            val normalView = bufferViews.length()
            bufferViews.put(bufferView(normalRange, 34962))
            val indexView = bufferViews.length()
            bufferViews.put(bufferView(indexRange, 34963))

            val vertexCount = geometry.positions.size / 3
            val positionAccessor = accessors.length()
            val (minimum, maximum) = bounds(geometry.positions)
            accessors.put(
                JSONObject()
                    .put("bufferView", positionView)
                    .put("componentType", 5126)
                    .put("count", vertexCount)
                    .put("type", "VEC3")
                    .put("min", minimum)
                    .put("max", maximum),
            )
            val normalAccessor = accessors.length()
            accessors.put(
                JSONObject()
                    .put("bufferView", normalView)
                    .put("componentType", 5126)
                    .put("count", vertexCount)
                    .put("type", "VEC3"),
            )
            val indexAccessor = accessors.length()
            accessors.put(
                JSONObject()
                    .put("bufferView", indexView)
                    .put("componentType", 5123)
                    .put("count", geometry.indices.size)
                    .put("type", "SCALAR")
                    .put("min", JSONArray().put(0))
                    .put("max", JSONArray().put(geometry.indices.maxOrNull() ?: 0)),
            )

            val materialIndex = materials.length()
            val baseColor = JSONArray()
                .put(Color.red(obj.color) / 255.0)
                .put(Color.green(obj.color) / 255.0)
                .put(Color.blue(obj.color) / 255.0)
                .put(1.0)
            materials.put(
                JSONObject()
                    .put("name", "${obj.name} material")
                    .put(
                        "pbrMetallicRoughness",
                        JSONObject()
                            .put("baseColorFactor", baseColor)
                            .put("metallicFactor", obj.metallicFactor.toDouble())
                            .put("roughnessFactor", obj.roughnessFactor.toDouble()),
                    ),
            )

            val meshIndex = meshes.length()
            meshes.put(
                JSONObject()
                    .put("name", obj.name)
                    .put(
                        "primitives",
                        JSONArray().put(
                            JSONObject()
                                .put("attributes", JSONObject().put("POSITION", positionAccessor).put("NORMAL", normalAccessor))
                                .put("indices", indexAccessor)
                                .put("material", materialIndex)
                                .put("mode", 4),
                        ),
                    ),
            )

            nodes.put(
                JSONObject()
                    .put("name", entityName(obj))
                    .put("mesh", meshIndex)
                    .put("translation", vector(obj.position))
                    .put("rotation", quaternion(obj.rotationDegrees))
                    .put("scale", vector(obj.scale)),
            )
            sceneNodes.put(nodes.length() - 1)
        }

        while (binary.size() % 4 != 0) binary.write(0)
        val binaryChunk = binary.toByteArray()
        val root = JSONObject()
            .put("asset", JSONObject().put("version", "2.0").put("generator", "Kraft Studio"))
            .put("scene", 0)
            .put("scenes", JSONArray().put(JSONObject().put("name", project.name).put("nodes", sceneNodes)))
            .put("nodes", nodes)
            .put("meshes", meshes)
            .put("materials", materials)
            .put("buffers", JSONArray().put(JSONObject().put("byteLength", binaryChunk.size)))
            .put("bufferViews", bufferViews)
            .put("accessors", accessors)

        val jsonChunk = root.toString().toByteArray(Charsets.UTF_8).let { raw ->
            raw + ByteArray((4 - raw.size % 4) % 4) { 0x20 }
        }
        val totalLength = 12 + 8 + jsonChunk.size + 8 + binaryChunk.size
        return ByteBuffer.allocate(totalLength)
            .order(ByteOrder.LITTLE_ENDIAN)
            .putInt(0x46546C67) // "glTF"
            .putInt(2)
            .putInt(totalLength)
            .putInt(jsonChunk.size)
            .putInt(0x4E4F534A) // JSON
            .put(jsonChunk)
            .putInt(binaryChunk.size)
            .putInt(0x004E4942) // BIN
            .put(binaryChunk)
            .array()
    }

    fun entityName(obj: SceneObject): String = "kraft_${obj.id}"

    private fun bufferView(range: Range, target: Int): JSONObject =
        JSONObject().put("buffer", 0).put("byteOffset", range.offset).put("byteLength", range.length).put("target", target)

    private fun appendAligned(output: ByteArrayOutputStream, bytes: ByteArray): Range {
        while (output.size() % 4 != 0) output.write(0)
        val range = Range(output.size(), bytes.size)
        output.write(bytes)
        return range
    }

    private fun floatBytes(values: FloatArray): ByteArray =
        ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN).apply {
            values.forEach { putFloat(it) }
        }.array()

    private fun indexBytes(indices: IntArray): ByteArray {
        require(indices.all { it in 0..65535 }) { "Les maillages doivent rester sous 65 536 sommets." }
        val bytes = ByteArray(indices.size * 2)
        indices.forEachIndexed { index, value ->
            bytes[index * 2] = (value and 0xff).toByte()
            bytes[index * 2 + 1] = ((value ushr 8) and 0xff).toByte()
        }
        return bytes
    }

    private fun bounds(values: FloatArray): Pair<JSONArray, JSONArray> {
        val low = floatArrayOf(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)
        val high = floatArrayOf(Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY, Float.NEGATIVE_INFINITY)
        for (index in values.indices step 3) {
            for (axis in 0..2) {
                low[axis] = min(low[axis], values[index + axis])
                high[axis] = max(high[axis], values[index + axis])
            }
        }
        return JSONArray().put(low[0]).put(low[1]).put(low[2]) to
            JSONArray().put(high[0]).put(high[1]).put(high[2])
    }

    private fun vector(value: Vec3): JSONArray = JSONArray().put(value.x).put(value.y).put(value.z)

    private fun quaternion(eulerDegrees: Vec3): JSONArray {
        val halfX = Math.toRadians(eulerDegrees.x.toDouble()).toFloat() * 0.5f
        val halfY = Math.toRadians(eulerDegrees.y.toDouble()).toFloat() * 0.5f
        val halfZ = Math.toRadians(eulerDegrees.z.toDouble()).toFloat() * 0.5f
        val sx = sin(halfX); val cx = cos(halfX)
        val sy = sin(halfY); val cy = cos(halfY)
        val sz = sin(halfZ); val cz = cos(halfZ)
        return JSONArray()
            .put(sx * cy * cz - cx * sy * sz)
            .put(cx * sy * cz + sx * cy * sz)
            .put(cx * cy * sz - sx * sy * cz)
            .put(cx * cy * cz + sx * sy * sz)
    }

    private fun geometry(kind: PrimitiveKind): Geometry = when (kind) {
        PrimitiveKind.CUBE -> cube()
        PrimitiveKind.PLANE -> plane()
        PrimitiveKind.SPHERE -> sphere()
    }

    private fun cube(): Geometry {
        val positions = ArrayList<Float>(72)
        val normals = ArrayList<Float>(72)
        val indices = ArrayList<Int>(36)
        fun face(nx: Float, ny: Float, nz: Float, points: Array<FloatArray>) {
            val base = positions.size / 3
            points.forEach { point ->
                positions.addAll(point.asList())
                normals.addAll(listOf(nx, ny, nz))
            }
            indices.addAll(listOf(base, base + 1, base + 2, base, base + 2, base + 3))
        }
        face(1f, 0f, 0f, arrayOf(floatArrayOf(.5f, -.5f, -.5f), floatArrayOf(.5f, .5f, -.5f), floatArrayOf(.5f, .5f, .5f), floatArrayOf(.5f, -.5f, .5f)))
        face(-1f, 0f, 0f, arrayOf(floatArrayOf(-.5f, -.5f, .5f), floatArrayOf(-.5f, .5f, .5f), floatArrayOf(-.5f, .5f, -.5f), floatArrayOf(-.5f, -.5f, -.5f)))
        face(0f, 1f, 0f, arrayOf(floatArrayOf(-.5f, .5f, .5f), floatArrayOf(.5f, .5f, .5f), floatArrayOf(.5f, .5f, -.5f), floatArrayOf(-.5f, .5f, -.5f)))
        face(0f, -1f, 0f, arrayOf(floatArrayOf(-.5f, -.5f, -.5f), floatArrayOf(.5f, -.5f, -.5f), floatArrayOf(.5f, -.5f, .5f), floatArrayOf(-.5f, -.5f, .5f)))
        face(0f, 0f, 1f, arrayOf(floatArrayOf(-.5f, -.5f, .5f), floatArrayOf(.5f, -.5f, .5f), floatArrayOf(.5f, .5f, .5f), floatArrayOf(-.5f, .5f, .5f)))
        face(0f, 0f, -1f, arrayOf(floatArrayOf(.5f, -.5f, -.5f), floatArrayOf(-.5f, -.5f, -.5f), floatArrayOf(-.5f, .5f, -.5f), floatArrayOf(.5f, .5f, -.5f)))
        return Geometry(positions.toFloatArray(), normals.toFloatArray(), indices.toIntArray())
    }

    private fun plane(): Geometry = Geometry(
        positions = floatArrayOf(-.5f, 0f, .5f, .5f, 0f, .5f, .5f, 0f, -.5f, -.5f, 0f, -.5f),
        normals = floatArrayOf(0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f, 0f, 1f, 0f),
        indices = intArrayOf(0, 1, 2, 0, 2, 3),
    )

    private fun sphere(): Geometry {
        val latitudeSegments = 10
        val longitudeSegments = 16
        val positions = ArrayList<Float>((latitudeSegments + 1) * (longitudeSegments + 1) * 3)
        val normals = ArrayList<Float>((latitudeSegments + 1) * (longitudeSegments + 1) * 3)
        val indices = ArrayList<Int>(latitudeSegments * longitudeSegments * 6)
        for (latitude in 0..latitudeSegments) {
            val theta = PI.toFloat() * latitude / latitudeSegments
            val ring = sin(theta)
            val y = cos(theta)
            for (longitude in 0..longitudeSegments) {
                val phi = 2f * PI.toFloat() * longitude / longitudeSegments
                val x = ring * cos(phi)
                val z = ring * sin(phi)
                positions.add(x * .5f); positions.add(y * .5f); positions.add(z * .5f)
                normals.add(x); normals.add(y); normals.add(z)
            }
        }
        val row = longitudeSegments + 1
        for (latitude in 0 until latitudeSegments) {
            for (longitude in 0 until longitudeSegments) {
                val a = latitude * row + longitude
                val b = a + row
                val c = b + 1
                val d = a + 1
                // Counter-clockwise winding when viewed from outside the sphere.
                indices.addAll(listOf(a, c, b, a, d, c))
            }
        }
        return Geometry(positions.toFloatArray(), normals.toFloatArray(), indices.toIntArray())
    }
}
