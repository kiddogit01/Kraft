#pragma once

#include <cstddef>
#include <cstdint>
#include <filesystem>
#include <optional>
#include <string>
#include <string_view>
#include <vector>

namespace kraft::scene {

// Written format version. Readers accept every version in
// [kProjectFormatVersionMin, kProjectFormatVersion] and migrate in memory
// (v1 documents keep loading; saving always emits the current version).
inline constexpr std::uint32_t kProjectFormatVersion = 2;
inline constexpr std::uint32_t kProjectFormatVersionMin = 1;
inline constexpr std::size_t kMaxSceneObjects = 512;
inline constexpr std::size_t kMaxScriptSourceBytes = 64 * 1024;

struct Vec3 {
    float x = 0.0f;
    float y = 0.0f;
    float z = 0.0f;
};

struct Transform {
    Vec3 position{};
    Vec3 rotationDegrees{};
    Vec3 scale{1.0f, 1.0f, 1.0f};
};

enum class PrimitiveKind {
    Cube,
    Plane,
    Sphere,
};

struct MeshRenderer {
    PrimitiveKind primitive = PrimitiveKind::Cube;
    std::uint32_t colorArgb = 0xFFE87030u;
    // Metallic-roughness factors shared with the Kotlin editor (kraft-project v2).
    float metallicFactor = 0.0f;
    float roughnessFactor = 0.68f;
    // Project-local GLB asset name ("<id>.glb"); empty for procedural primitives.
    std::string modelAsset;
};

struct SpinBehavior {
    float degreesPerSecond = 0.0f;
};

struct RigidBody {
    float mass = 1.0f;
    bool useGravity = true;
    bool isKinematic = false;
    Vec3 velocity{};
};

struct BoxCollider {
    Vec3 size{1.0f, 1.0f, 1.0f};
    Vec3 center{};
    bool isTrigger = false;
};

struct ScriptBehavior {
    std::string source;
};

struct SceneObject {
    std::string id;
    std::string name;
    Transform transform{};
    MeshRenderer mesh{};
    std::optional<SpinBehavior> spin;
    std::optional<RigidBody> rigidBody;
    std::optional<BoxCollider> boxCollider;
    std::optional<ScriptBehavior> script;
    // Components written by newer editors that this runtime does not understand,
    // kept as raw JSON so a load/save cycle never drops them.
    std::vector<std::string> extraComponents;
};

class Scene {
public:
    [[nodiscard]] const std::vector<SceneObject>& objects() const noexcept { return objects_; }
    [[nodiscard]] std::vector<SceneObject>& objects() noexcept { return objects_; }
    [[nodiscard]] const SceneObject* find(std::string_view id) const noexcept;
    [[nodiscard]] SceneObject* find(std::string_view id) noexcept;

    // Rejects invalid transforms, duplicate IDs, empty names, and scenes over the limit.
    bool addObject(SceneObject object, std::string* error = nullptr);
    bool removeObject(std::string_view id);
    [[nodiscard]] std::optional<SceneObject> duplicate(std::string_view id,
                                                        std::string* error = nullptr) const;

private:
    std::vector<SceneObject> objects_;
};

struct Project {
    std::string id;
    std::string name = "Mon jeu";
    Scene scene;

    [[nodiscard]] static Project empty(std::string name = "Mon jeu");
    [[nodiscard]] static Project starter(std::string name = "Mon jeu");

    // Reads/writes the same kraft-project v1 JSON component schema used by Kraft Studio Android.
    bool save(const std::filesystem::path& path, std::string* error = nullptr) const;
    [[nodiscard]] static bool fromJson(std::string_view json, Project& output,
                                       std::string* error = nullptr);
    [[nodiscard]] static bool load(const std::filesystem::path& path, Project& output,
                                   std::string* error = nullptr);
};

[[nodiscard]] const char* toString(PrimitiveKind kind) noexcept;
[[nodiscard]] bool primitiveFromString(std::string_view value, PrimitiveKind& output) noexcept;

}  // namespace kraft::scene
