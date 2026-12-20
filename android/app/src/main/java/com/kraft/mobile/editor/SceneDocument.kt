package com.kraft.mobile.editor

import android.content.Context
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

private const val PROJECT_FORMAT = "kraft-project"
// Written version. v1 documents keep loading (migration in memory); saves emit v2.
private const val PROJECT_VERSION = 2
private const val PROJECT_VERSION_MIN = 1
private const val MAX_MODEL_ASSET_BYTES = 128 * 1024 * 1024
private const val MAX_PROJECT_BYTES = 8 * 1024 * 1024
private const val MAX_SCRIPT_SOURCE_BYTES = 64 * 1024
private val SAFE_ID = Regex("[A-Za-z0-9-]{1,64}")
private val SAFE_MODEL_ASSET = Regex("[A-Za-z0-9-]{1,64}\\.glb")

/** Versioned project document with scene components and project-local GLB source assets. */
enum class PrimitiveKind(val wireName: String, val label: String) {
    CUBE("cube", "Cube"),
    PLANE("plane", "Plan"),
    SPHERE("sphere", "Sphère");

    companion object {
        fun fromWireName(name: String): PrimitiveKind =
            entries.firstOrNull { it.wireName == name }
                ?: throw IllegalArgumentException("Primitive non reconnue : $name")
    }
}

data class Vec3(var x: Float = 0f, var y: Float = 0f, var z: Float = 0f)

data class RigidBody(
    var mass: Float = 1f,
    var useGravity: Boolean = true,
    var isKinematic: Boolean = false,
    var velocity: Vec3 = Vec3(),
)

data class BoxCollider(
    var size: Vec3 = Vec3(1f, 1f, 1f),
    var center: Vec3 = Vec3(),
    var isTrigger: Boolean = false,
)

data class SceneObject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Cube",
    var primitive: PrimitiveKind = PrimitiveKind.CUBE,
    var position: Vec3 = Vec3(),
    var rotationDegrees: Vec3 = Vec3(),
    var scale: Vec3 = Vec3(1f, 1f, 1f),
    var color: Int = Color.rgb(232, 112, 48),
    var spinDegreesPerSecond: Float = 0f,
    var rigidBody: RigidBody? = null,
    var boxCollider: BoxCollider? = null,
    var modelAsset: String? = null,
    var metallicFactor: Float = 0f,
    var roughnessFactor: Float = 0.68f,
    var scriptSource: String? = null,
    /** Components from other/newer editors, kept as raw JSON across load/save. */
    val extraComponents: List<String> = emptyList(),
)

data class KraftProject(
    val id: String = UUID.randomUUID().toString(),
    var name: String = "Mon jeu",
    val objects: MutableList<SceneObject> = mutableListOf(),
    /** Embedded GLB bytes, materialized from the project asset directory when loaded. */
    val assets: MutableMap<String, ByteArray> = mutableMapOf(),
) {
    fun toJson(): JSONObject {
        val rows = JSONArray()
        objects.forEach { obj ->
            val components = JSONArray()
            components.put(
                JSONObject()
                    .put("type", "Transform")
                    .put("position", obj.position.toJson())
                    .put("rotationDegrees", obj.rotationDegrees.toJson())
                    .put("scale", obj.scale.toJson()),
            )
            components.put(
                JSONObject()
                    .put("type", "MeshRenderer")
                    .put("primitive", obj.primitive.wireName)
                    .put("colorArgb", String.format("#%08X", obj.color))
                    .put("metallicFactor", obj.metallicFactor.toDouble())
                    .put("roughnessFactor", obj.roughnessFactor.toDouble())
                    .apply { obj.modelAsset?.let { put("modelAsset", it) } },
            )
            if (obj.spinDegreesPerSecond != 0f) {
                components.put(
                    JSONObject()
                        .put("type", "Spin")
                        .put("degreesPerSecond", obj.spinDegreesPerSecond.toDouble()),
                )
            }
            obj.rigidBody?.let { body ->
                components.put(
                    JSONObject()
                        .put("type", "RigidBody")
                        .put("mass", body.mass.toDouble())
                        .put("useGravity", body.useGravity)
                        .put("isKinematic", body.isKinematic)
                        .put("velocity", body.velocity.toJson()),
                )
            }
            obj.boxCollider?.let { collider ->
                components.put(
                    JSONObject()
                        .put("type", "BoxCollider")
                        .put("size", collider.size.toJson())
                        .put("center", collider.center.toJson())
                        .put("isTrigger", collider.isTrigger),
                )
            }
            obj.scriptSource?.let { source ->
                components.put(
                    JSONObject()
                        .put("type", "Script")
                        .put("language", "lua")
                        .put("source", source),
                )
            }
            obj.extraComponents.forEach { raw -> components.put(JSONObject(raw)) }
            rows.put(
                JSONObject()
                    .put("id", obj.id)
                    .put("name", obj.name)
                    .put("components", components),
            )
        }
        return JSONObject()
            .put("format", PROJECT_FORMAT)
            .put("version", PROJECT_VERSION)
            .put("projectId", id)
            .put("name", name)
            .put("scene", JSONObject().put("objects", rows))
    }

    companion object {
        fun empty(name: String): KraftProject = KraftProject(name = name)

        fun starter(name: String): KraftProject {
            val project = KraftProject(name = name)
            project.objects += SceneObject(
                name = "Sol",
                primitive = PrimitiveKind.PLANE,
                position = Vec3(0f, -0.52f, 0f),
                scale = Vec3(4f, 1f, 4f),
                color = Color.rgb(75, 87, 105),
            )
            project.objects += SceneObject(
                name = "Cube animé",
                primitive = PrimitiveKind.CUBE,
                position = Vec3(0f, 0f, 0f),
                color = Color.rgb(232, 112, 48),
                spinDegreesPerSecond = 70f,
            )
            return project
        }

        fun fromJson(root: JSONObject): KraftProject {
            require(root.optString("format") == PROJECT_FORMAT) { "Ce fichier n'est pas un projet Kraft." }
            val version = root.optInt("version", -1)
            require(version in PROJECT_VERSION_MIN..PROJECT_VERSION) {
                "Version de projet non prise en charge : $version"
            }

            val project = KraftProject(
                id = root.optString("projectId").ifBlank { UUID.randomUUID().toString() },
                name = root.optString("name", "Mon jeu").ifBlank { "Mon jeu" },
            )
            require(SAFE_ID.matches(project.id)) { "L'identifiant du projet est invalide." }
            require(project.name.length <= 48) { "Le nom du projet dépasse 48 caractères." }
            val rows = root.optJSONObject("scene")?.optJSONArray("objects") ?: JSONArray()
            require(rows.length() <= 512) { "La scène dépasse la limite de 512 objets." }
            val objectIds = mutableSetOf<String>()
            for (index in 0 until rows.length()) {
                val row = rows.getJSONObject(index)
                var position = Vec3()
                var rotation = Vec3()
                var scale = Vec3(1f, 1f, 1f)
                var primitive = PrimitiveKind.CUBE
                var color = Color.rgb(232, 112, 48)
                var metallic = 0f
                var roughness = 0.68f
                var spin = 0f
                var rigidBody: RigidBody? = null
                var boxCollider: BoxCollider? = null
                var modelAsset: String? = null
                var scriptSource: String? = null
                val extraComponents = mutableListOf<String>()
                val components = row.optJSONArray("components") ?: JSONArray()
                for (componentIndex in 0 until components.length()) {
                    val component = components.getJSONObject(componentIndex)
                    when (component.optString("type")) {
                        "Transform" -> {
                            position = component.optJSONArray("position").toVec3(Vec3())
                            rotation = component.optJSONArray("rotationDegrees").toVec3(Vec3())
                            scale = component.optJSONArray("scale").toVec3(Vec3(1f, 1f, 1f))
                        }
                        "MeshRenderer" -> {
                            primitive = PrimitiveKind.fromWireName(component.optString("primitive", "cube"))
                            color = runCatching {
                                Color.parseColor(component.optString("colorArgb", "#FFE87030"))
                            }.getOrDefault(Color.rgb(232, 112, 48))
                            metallic = component.optDouble("metallicFactor", 0.0).toFloat()
                            roughness = component.optDouble("roughnessFactor", 0.68).toFloat()
                            modelAsset = component.optString("modelAsset").takeIf { it.isNotBlank() }
                            modelAsset?.let { assetName ->
                                require(SAFE_MODEL_ASSET.matches(assetName)) {
                                    "La référence de modèle 3D de ${row.optString("name", index.toString())} est invalide."
                                }
                            }
                        }
                        "Spin" -> spin = component.optDouble("degreesPerSecond", 0.0).toFloat()
                        "RigidBody" -> rigidBody = RigidBody(
                            mass = component.optDouble("mass", 1.0).toFloat(),
                            useGravity = component.optBoolean("useGravity", true),
                            isKinematic = component.optBoolean("isKinematic", false),
                            velocity = component.optJSONArray("velocity").toVec3(Vec3()),
                        )
                        "BoxCollider" -> boxCollider = BoxCollider(
                            size = component.optJSONArray("size").toVec3(Vec3(1f, 1f, 1f)),
                            center = component.optJSONArray("center").toVec3(Vec3()),
                            isTrigger = component.optBoolean("isTrigger", false),
                        )
                        "Script" -> {
                            require(component.optString("language", "lua") == "lua") {
                                "Seuls les scripts Lua sont pris en charge."
                            }
                            val source = component.optString("source", "")
                            require('\u0000' !in source && source.toByteArray(Charsets.UTF_8).size <= MAX_SCRIPT_SOURCE_BYTES) {
                                "Le script Lua dépasse 64 Kio ou contient un caractère nul."
                            }
                            scriptSource = source
                        }
                        else -> extraComponents += component.toString()
                    }
                }
                require(position.isFinite() && rotation.isFinite() && scale.isFinite() && spin.isFinite()) {
                    "L'objet ${row.optString("name", index.toString())} contient une transformation invalide."
                }
                require(metallic.isFinite() && metallic in 0f..1f && roughness.isFinite() && roughness in 0f..1f) {
                    "Le matériau PBR de ${row.optString("name", index.toString())} est invalide."
                }
                require(rigidBody == null || (
                    rigidBody.mass.isFinite() && rigidBody.mass > 0f && rigidBody.mass <= 1_000_000f && rigidBody.velocity.isFinite()
                )) { "Le Rigidbody de l'objet ${row.optString("name", index.toString())} est invalide." }
                require(boxCollider == null || (
                    boxCollider.size.isFinite() && boxCollider.center.isFinite() &&
                        boxCollider.size.x > 0f && boxCollider.size.x <= 100f &&
                        boxCollider.size.y > 0f && boxCollider.size.y <= 100f &&
                        boxCollider.size.z > 0f && boxCollider.size.z <= 100f
                )) { "Le BoxCollider de l'objet ${row.optString("name", index.toString())} est invalide." }
                scale.x = scale.x.coerceIn(0.01f, 100f)
                scale.y = scale.y.coerceIn(0.01f, 100f)
                scale.z = scale.z.coerceIn(0.01f, 100f)
                val objectId = row.optString("id").ifBlank { UUID.randomUUID().toString() }
                val objectName = row.optString("name").ifBlank { "Objet ${index + 1}" }
                require(SAFE_ID.matches(objectId) && objectIds.add(objectId)) { "ID d'objet invalide ou dupliqué : $objectId" }
                require(objectName.length <= 48) { "Le nom de l'objet dépasse 48 caractères." }
                project.objects += SceneObject(
                    id = objectId,
                    name = objectName,
                    primitive = primitive,
                    position = position,
                    rotationDegrees = rotation,
                    scale = scale,
                    color = color,
                    spinDegreesPerSecond = spin.coerceIn(-1440f, 1440f),
                    rigidBody = rigidBody,
                    boxCollider = boxCollider,
                    modelAsset = modelAsset,
                    metallicFactor = metallic,
                    roughnessFactor = roughness,
                    scriptSource = scriptSource,
                    extraComponents = extraComponents.toList(),
                )
            }
            return project
        }
    }
}

private fun Vec3.isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

private fun Vec3.toJson(): JSONArray = JSONArray().put(x.toDouble()).put(y.toDouble()).put(z.toDouble())

private fun JSONArray?.toVec3(default: Vec3): Vec3 {
    if (this == null || length() < 3) return default
    return Vec3(getDouble(0).toFloat(), getDouble(1).toFloat(), getDouble(2).toFloat())
}

data class ProjectSummary(val id: String, val name: String, val modifiedAt: Long)

/** Private app storage for named editable projects. Saves are written atomically. */
object ProjectStore {
    private fun directory(context: Context): File = File(context.filesDir, "kraft-projects")
    private fun assetDirectory(context: Context, projectId: String): File {
        require(SAFE_ID.matches(projectId)) { "L'identifiant du projet est invalide." }
        return File(File(context.filesDir, "kraft-project-assets"), projectId)
    }
    private fun assetFile(context: Context, projectId: String, assetName: String): File {
        require(SAFE_MODEL_ASSET.matches(assetName)) { "Le nom de fichier du modèle 3D est invalide." }
        return File(assetDirectory(context, projectId), assetName)
    }
    private fun writeAssetAtomically(destination: File, bytes: ByteArray) {
        val folder = destination.parentFile ?: error("Le dossier du modèle 3D est invalide.")
        check(folder.mkdirs() || folder.isDirectory) { "Impossible de créer le dossier des modèles 3D." }
        val temporary = File(folder, "${destination.name}.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(bytes)
            stream.fd.sync()
        }
        if (!temporary.renameTo(destination)) {
            val backup = File(folder, "${destination.name}.backup")
            if (backup.exists()) backup.delete()
            val hadPrevious = destination.exists()
            if (hadPrevious && !destination.renameTo(backup)) {
                temporary.delete()
                error("Impossible de préserver le modèle 3D existant.")
            }
            if (!temporary.renameTo(destination)) {
                if (hadPrevious) backup.renameTo(destination)
                temporary.delete()
                error("Impossible de finaliser la sauvegarde du modèle 3D.")
            }
            backup.delete()
        }
    }
    private fun file(context: Context, id: String): File {
        require(SAFE_ID.matches(id)) { "L'identifiant du projet est invalide." }
        return File(directory(context), "$id.kraft.json")
    }

    fun loadMostRecent(context: Context): KraftProject? = list(context).firstOrNull()?.let { load(context, it.id) }

    /**
     * Loads a project, falling back to the last-known-good copies when the main
     * file is missing or unreadable: `<id>.backup` (left by an interrupted
     * atomic replace) then `<id>.tmp` (a completed write whose rename never
     * happened). This is the crash-recovery path: a power loss mid-save must
     * never lose the previous valid state.
     */
    fun load(context: Context, id: String): KraftProject? = runCatching {
        require(SAFE_ID.matches(id)) { "L'identifiant du projet est invalide." }
        val folder = directory(context)
        val candidates = listOf(
            file(context, id),
            File(folder, "$id.backup"),
            File(folder, "$id.tmp"),
        )
        // First candidate that both exists AND parses wins: a corrupt primary
        // (crash mid-write) must fall back to the backup instead of failing.
        val source = candidates.firstOrNull { candidate ->
            candidate.isFile && runCatching {
                KraftProject.fromJson(JSONObject(candidate.readText(Charsets.UTF_8)))
            }.isSuccess
        } ?: return null
        val project = KraftProject.fromJson(JSONObject(source.readText(Charsets.UTF_8)))
        var totalAssetBytes = 0L
        project.objects.mapNotNull { it.modelAsset }.distinct().forEach { assetName ->
            val asset = assetFile(context, project.id, assetName)
            val assetBytes = asset.length()
            require(asset.isFile && assetBytes > 0L && assetBytes <= MAX_MODEL_ASSET_BYTES.toLong()) {
                "Le modèle 3D $assetName du projet est absent ou trop volumineux."
            }
            totalAssetBytes += assetBytes
            require(totalAssetBytes <= 256L * 1024 * 1024) { "Les modèles 3D du projet dépassent 256 Mio au total." }
            project.assets[assetName] = asset.readBytes()
        }
        project
    }.getOrNull()

    fun list(context: Context): List<ProjectSummary> {
        val folder = directory(context)
        return folder.listFiles { f -> f.isFile && f.name.endsWith(".kraft.json") }
            .orEmpty()
            .mapNotNull { source ->
                runCatching {
                    val project = KraftProject.fromJson(JSONObject(source.readText(Charsets.UTF_8)))
                    ProjectSummary(project.id, project.name, source.lastModified())
                }.getOrNull()
            }
            .sortedByDescending { it.modifiedAt }
    }

    /**
     * Validation + serialization snapshot, executed on the CALLER thread (the
     * UI thread for autosave). The result is immutable enough to hand to a
     * background writer: JSON text plus references to the asset byte arrays.
     */
    fun snapshot(project: KraftProject): ProjectSnapshot {
        require(SAFE_ID.matches(project.id)) { "L'identifiant du projet est invalide." }
        require(project.name.isNotBlank() && project.name.length <= 48) { "Le nom du projet doit contenir de 1 à 48 caractères." }
        require(project.objects.size <= 512) { "La scène dépasse la limite de 512 objets." }
        require(project.objects.count { !it.scriptSource.isNullOrEmpty() } <= 64) {
            "La scène dépasse la limite de 64 scripts Lua non vides."
        }
        val objectIds = mutableSetOf<String>()
        project.objects.forEach { obj ->
            require(SAFE_ID.matches(obj.id) && objectIds.add(obj.id)) { "ID d'objet invalide ou dupliqué : ${obj.id}" }
            require(obj.name.isNotBlank() && obj.name.length <= 48) { "Un objet doit avoir un nom de 1 à 48 caractères." }
            require(obj.position.isFinite() && obj.rotationDegrees.isFinite() && obj.scale.isFinite()) { "Une transformation contient une valeur invalide." }
            require(obj.scale.x in 0.01f..100f && obj.scale.y in 0.01f..100f && obj.scale.z in 0.01f..100f) { "L'échelle doit rester entre 0,01 et 100." }
            require(obj.spinDegreesPerSecond.isFinite() && obj.spinDegreesPerSecond in -1440f..1440f) { "La vitesse Spin doit rester entre -1440 et 1440 degrés/s." }
            require(obj.metallicFactor.isFinite() && obj.metallicFactor in 0f..1f && obj.roughnessFactor.isFinite() && obj.roughnessFactor in 0f..1f) {
                "Métallique et rugosité doivent rester entre 0 et 1."
            }
            obj.modelAsset?.let { assetName ->
                require(SAFE_MODEL_ASSET.matches(assetName)) { "La référence du modèle 3D de ${obj.name} est invalide." }
            }
            obj.rigidBody?.let { body ->
                require(body.mass.isFinite() && body.mass > 0f && body.mass <= 1_000_000f && body.velocity.isFinite()) { "Le Rigidbody de ${obj.name} est invalide." }
            }
            obj.boxCollider?.let { collider ->
                require(collider.size.isFinite() && collider.center.isFinite()) { "Le BoxCollider de ${obj.name} contient une valeur non finie." }
                require(collider.size.x > 0f && collider.size.x <= 100f && collider.size.y > 0f && collider.size.y <= 100f && collider.size.z > 0f && collider.size.z <= 100f) { "La taille du BoxCollider doit rester entre 0 et 100." }
            }
            obj.scriptSource?.let { source ->
                require('\u0000' !in source && source.toByteArray(Charsets.UTF_8).size <= MAX_SCRIPT_SOURCE_BYTES) {
                    "Le script Lua de ${obj.name} dépasse 64 Kio ou contient un caractère nul."
                }
            }
        }
        val projectJsonBytes = project.toJson().toString(2).toByteArray(Charsets.UTF_8)
        require(projectJsonBytes.size <= MAX_PROJECT_BYTES) { "Le document projet dépasse la limite de 8 Mio." }
        val referencedAssets = project.objects.mapNotNull { it.modelAsset }.distinct()
        var totalAssetBytes = 0L
        referencedAssets.forEach { assetName ->
            val bytes = project.assets[assetName]
            if (bytes != null) {
                require(bytes.isNotEmpty() && bytes.size <= MAX_MODEL_ASSET_BYTES) {
                    "Le modèle 3D $assetName est vide ou dépasse 128 Mio."
                }
                totalAssetBytes += bytes.size
            }
        }
        require(totalAssetBytes <= 256L * 1024 * 1024) { "Les modèles 3D du projet dépassent 256 Mio au total." }
        return ProjectSnapshot(
            id = project.id,
            json = String(projectJsonBytes, Charsets.UTF_8),
            assets = referencedAssets.mapNotNull { name -> project.assets[name]?.let { name to it } }.toMap(),
            referencedAssets = referencedAssets,
        )
    }

    /** Serialized write of a snapshot: assets first, then the document (atomic). Any thread. */
    fun write(context: Context, snapshot: ProjectSnapshot) {
        val folder = directory(context)
        var totalAssetBytes = 0L
        snapshot.referencedAssets.forEach { assetName ->
            val bytes = snapshot.assets[assetName]
                ?: assetFile(context, snapshot.id, assetName).takeIf { it.isFile }?.readBytes()
                ?: error("Le fichier du modèle 3D $assetName est manquant.")
            require(bytes.isNotEmpty() && bytes.size <= MAX_MODEL_ASSET_BYTES) {
                "Le modèle 3D $assetName est vide ou dépasse 128 Mio."
            }
            totalAssetBytes += bytes.size
            require(totalAssetBytes <= 256L * 1024 * 1024) { "Les modèles 3D du projet dépassent 256 Mio au total." }
            writeAssetAtomically(assetFile(context, snapshot.id, assetName), bytes)
        }
        check(folder.mkdirs() || folder.isDirectory) { "Impossible de créer le dossier des projets." }
        val projectJsonBytes = snapshot.json.toByteArray(Charsets.UTF_8)
        val destination = file(context, snapshot.id)
        val temporary = File(folder, "${snapshot.id}.tmp")
        FileOutputStream(temporary).use { stream ->
            stream.write(projectJsonBytes)
            stream.fd.sync()
        }
        if (!temporary.renameTo(destination)) {
            val backup = File(folder, "${snapshot.id}.backup")
            if (backup.exists()) backup.delete()
            val hadPrevious = destination.exists()
            if (hadPrevious && !destination.renameTo(backup)) {
                temporary.delete()
                error("Impossible de préserver le projet existant avant sauvegarde.")
            }
            if (!temporary.renameTo(destination)) {
                if (hadPrevious) backup.renameTo(destination)
                temporary.delete()
                error("Impossible de finaliser la sauvegarde du projet.")
            }
            backup.delete()
        }
    }

    /** Convenience: snapshot on the caller thread, then write synchronously. */
    fun save(context: Context, project: KraftProject) {
        write(context, snapshot(project))
    }
}

/** Immutable result of [ProjectStore.snapshot], safe to write from a background thread. */
data class ProjectSnapshot internal constructor(
    internal val id: String,
    internal val json: String,
    internal val assets: Map<String, ByteArray>,
    internal val referencedAssets: List<String>,
)
