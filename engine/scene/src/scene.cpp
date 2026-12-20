#include <kraft/scene/scene.h>

#include <nlohmann/json.hpp>

#include <algorithm>
#include <array>
#include <charconv>
#include <cmath>
#include <fstream>
#include <iomanip>
#include <limits>
#include <mutex>
#include <random>
#include <sstream>
#include <system_error>
#include <unordered_set>
#include <utility>

namespace kraft::scene {
namespace {

using Json = nlohmann::json;
inline constexpr std::uintmax_t kMaxProjectBytes = 8u * 1024u * 1024u;

void setError(std::string* output, std::string message) {
    if (output != nullptr) *output = std::move(message);
}

std::optional<std::size_t> utf8Length(std::string_view text) {
    std::size_t count = 0;
    for (std::size_t i = 0; i < text.size();) {
        const auto first = static_cast<unsigned char>(text[i]);
        if (first < 0x20u) return std::nullopt;  // control characters are not valid IDs or names

        std::size_t width = 0;
        if (first < 0x80u) width = 1;
        else if ((first & 0xE0u) == 0xC0u) width = 2;
        else if ((first & 0xF0u) == 0xE0u) width = 3;
        else if ((first & 0xF8u) == 0xF0u) width = 4;
        else return std::nullopt;
        if (i + width > text.size()) return std::nullopt;

        for (std::size_t j = 1; j < width; ++j) {
            const auto next = static_cast<unsigned char>(text[i + j]);
            if ((next & 0xC0u) != 0x80u) return std::nullopt;
        }
        if (width == 2 && first < 0xC2u) return std::nullopt;  // overlong sequence
        if (width == 3) {
            const auto second = static_cast<unsigned char>(text[i + 1]);
            if ((first == 0xE0u && second < 0xA0u) ||
                (first == 0xEDu && second >= 0xA0u)) return std::nullopt;  // overlong / surrogate
        }
        if (width == 4) {
            const auto second = static_cast<unsigned char>(text[i + 1]);
            if ((first == 0xF0u && second < 0x90u) ||
                (first > 0xF4u) || (first == 0xF4u && second > 0x8Fu)) return std::nullopt;
        }
        i += width;
        ++count;
    }
    return count;
}

bool validText(std::string_view text, std::size_t maxCharacters) {
    const auto length = utf8Length(text);
    return length.has_value() && *length > 0 && *length <= maxCharacters;
}

bool validId(std::string_view id) {
    if (id.empty() || id.size() > 64) return false;
    return std::all_of(id.begin(), id.end(), [](unsigned char character) {
        return (character >= 'a' && character <= 'z') ||
               (character >= 'A' && character <= 'Z') ||
               (character >= '0' && character <= '9') || character == '-';
    });
}

// Mirrors the Kotlin editor rule: [A-Za-z0-9-]{1,64}.glb
bool validModelAsset(std::string_view name) {
    constexpr std::string_view suffix = ".glb";
    if (name.size() <= suffix.size() || name.size() > suffix.size() + 64) return false;
    if (name.substr(name.size() - suffix.size()) != suffix) return false;
    const auto stem = name.substr(0, name.size() - suffix.size());
    return std::all_of(stem.begin(), stem.end(), [](unsigned char character) {
        return (character >= 'a' && character <= 'z') ||
               (character >= 'A' && character <= 'Z') ||
               (character >= '0' && character <= '9') || character == '-';
    });
}

std::string takeUtf8Characters(std::string_view text, std::size_t maxCharacters) {
    std::size_t index = 0;
    std::size_t count = 0;
    while (index < text.size() && count < maxCharacters) {
        const auto first = static_cast<unsigned char>(text[index]);
        const std::size_t width = first < 0x80u ? 1u :
                (first & 0xE0u) == 0xC0u ? 2u :
                (first & 0xF0u) == 0xE0u ? 3u : 4u;
        index += width;
        ++count;
    }
    return std::string(text.substr(0, index));
}

bool finite(const Vec3& value) {
    return std::isfinite(value.x) && std::isfinite(value.y) && std::isfinite(value.z);
}

std::string makeId() {
    static std::mutex mutex;
    static std::random_device source;
    static std::mt19937 generator(source());
    static std::uniform_int_distribution<unsigned int> byte(0, 255);

    std::array<unsigned int, 16> bytes{};
    {
        const std::lock_guard<std::mutex> lock(mutex);
        for (auto& value : bytes) value = byte(generator);
    }
    bytes[6] = (bytes[6] & 0x0Fu) | 0x40u;
    bytes[8] = (bytes[8] & 0x3Fu) | 0x80u;

    std::ostringstream result;
    result << std::hex << std::setfill('0');
    for (std::size_t i = 0; i < bytes.size(); ++i) {
        if (i == 4 || i == 6 || i == 8 || i == 10) result << '-';
        result << std::setw(2) << bytes[i];
    }
    return result.str();
}

bool validateObject(const SceneObject& object, std::string* error) {
    if (!validId(object.id)) {
        setError(error, "Un objet doit avoir un identifiant alphanumérique ASCII (tirets acceptés) de 64 caractères maximum.");
        return false;
    }
    if (!validText(object.name, 48)) {
        setError(error, "Le nom d'un objet doit contenir entre 1 et 48 caractères UTF-8 sans contrôle.");
        return false;
    }
    if (!finite(object.transform.position) || !finite(object.transform.rotationDegrees) ||
        !finite(object.transform.scale)) {
        setError(error, "La transformation contient une valeur non finie.");
        return false;
    }
    const auto& scale = object.transform.scale;
    if (scale.x < 0.01f || scale.y < 0.01f || scale.z < 0.01f ||
        scale.x > 100.0f || scale.y > 100.0f || scale.z > 100.0f) {
        setError(error, "Chaque axe d'échelle doit être compris entre 0.01 et 100.");
        return false;
    }
    switch (object.mesh.primitive) {
        case PrimitiveKind::Cube:
        case PrimitiveKind::Plane:
        case PrimitiveKind::Sphere:
            break;
        default:
            setError(error, "Type de primitive invalide.");
            return false;
    }
    if (!std::isfinite(object.mesh.metallicFactor) || object.mesh.metallicFactor < 0.0f ||
        object.mesh.metallicFactor > 1.0f ||
        !std::isfinite(object.mesh.roughnessFactor) || object.mesh.roughnessFactor < 0.0f ||
        object.mesh.roughnessFactor > 1.0f) {
        setError(error, "Métallique et rugosité doivent être finis et compris entre 0 et 1.");
        return false;
    }
    if (!object.mesh.modelAsset.empty() && !validModelAsset(object.mesh.modelAsset)) {
        setError(error, "La référence de modèle 3D doit être un nom de fichier GLB sûr (1 à 64 caractères [A-Za-z0-9-]).");
        return false;
    }
    if (object.spin && (!std::isfinite(object.spin->degreesPerSecond) ||
                        std::abs(object.spin->degreesPerSecond) > 1440.0f)) {
        setError(error, "La vitesse Spin doit être finie et comprise entre -1440 et 1440 degrés/s.");
        return false;
    }
    if (object.rigidBody &&
        (!std::isfinite(object.rigidBody->mass) || object.rigidBody->mass <= 0.0f ||
         object.rigidBody->mass > 1000000.0f || !finite(object.rigidBody->velocity))) {
        setError(error, "Le Rigidbody doit avoir une masse finie positive (max. 1 000 000) et une vitesse finie.");
        return false;
    }
    if (object.boxCollider) {
        const auto& size = object.boxCollider->size;
        if (!finite(size) || !finite(object.boxCollider->center) ||
            size.x <= 0.0f || size.y <= 0.0f || size.z <= 0.0f ||
            size.x > 100.0f || size.y > 100.0f || size.z > 100.0f) {
            setError(error, "La taille du BoxCollider doit être finie et comprise entre 0 et 100 sur chaque axe.");
            return false;
        }
    }
    if (object.script &&
        (object.script->source.size() > kMaxScriptSourceBytes ||
         object.script->source.find('\0') != std::string::npos)) {
        setError(error, "Le script Lua dépasse 64 Kio ou contient un caractère nul.");
        return false;
    }
    return true;
}

Json vectorToJson(const Vec3& value) {
    return Json::array({value.x, value.y, value.z});
}

Vec3 vectorFromJson(const Json& value, std::string_view field) {
    if (!value.is_array() || value.size() != 3) {
        throw std::runtime_error(std::string(field) + " doit contenir trois nombres.");
    }
    Vec3 result{
        value.at(0).get<float>(),
        value.at(1).get<float>(),
        value.at(2).get<float>(),
    };
    if (!finite(result)) throw std::runtime_error(std::string(field) + " contient une valeur non finie.");
    return result;
}

std::string colorToString(std::uint32_t color) {
    std::ostringstream stream;
    stream << '#' << std::uppercase << std::hex << std::setfill('0') << std::setw(8) << color;
    return stream.str();
}

std::uint32_t colorFromJson(const Json& value, std::uint32_t fallback) {
    if (!value.is_string()) return fallback;
    const std::string text = value.get<std::string>();
    if (text.size() != 9 || text.front() != '#') return fallback;
    std::uint32_t parsed = 0;
    const char* begin = text.data() + 1;
    const char* end = text.data() + text.size();
    const auto [next, error] = std::from_chars(begin, end, parsed, 16);
    if (error != std::errc{} || next != end) return fallback;
    return parsed;
}

Json projectToJson(const Project& project) {
    Json objects = Json::array();
    for (const auto& object : project.scene.objects()) {
        Json transform = {
            {"type", "Transform"},
            {"position", vectorToJson(object.transform.position)},
            {"rotationDegrees", vectorToJson(object.transform.rotationDegrees)},
            {"scale", vectorToJson(object.transform.scale)},
        };
        Json mesh = {
            {"type", "MeshRenderer"},
            {"primitive", toString(object.mesh.primitive)},
            {"colorArgb", colorToString(object.mesh.colorArgb)},
            {"metallicFactor", object.mesh.metallicFactor},
            {"roughnessFactor", object.mesh.roughnessFactor},
        };
        if (!object.mesh.modelAsset.empty()) mesh["modelAsset"] = object.mesh.modelAsset;
        Json components = Json::array({std::move(transform), std::move(mesh)});
        if (object.spin) {
            components.push_back({
                {"type", "Spin"},
                {"degreesPerSecond", object.spin->degreesPerSecond},
            });
        }
        if (object.rigidBody) {
            components.push_back({
                {"type", "RigidBody"},
                {"mass", object.rigidBody->mass},
                {"useGravity", object.rigidBody->useGravity},
                {"isKinematic", object.rigidBody->isKinematic},
                {"velocity", vectorToJson(object.rigidBody->velocity)},
            });
        }
        if (object.boxCollider) {
            components.push_back({
                {"type", "BoxCollider"},
                {"size", vectorToJson(object.boxCollider->size)},
                {"center", vectorToJson(object.boxCollider->center)},
                {"isTrigger", object.boxCollider->isTrigger},
            });
        }
        if (object.script) {
            components.push_back({
                {"type", "Script"},
                {"language", "lua"},
                {"source", object.script->source},
            });
        }
        for (const auto& extra : object.extraComponents) {
            try {
                components.push_back(Json::parse(extra.begin(), extra.end()));
            } catch (const std::exception&) {
                // Unparsable leftovers are dropped rather than corrupting the document.
            }
        }
        objects.push_back({
            {"id", object.id},
            {"name", object.name},
            {"components", std::move(components)},
        });
    }

    return {
        {"format", "kraft-project"},
        {"version", kProjectFormatVersion},
        {"projectId", project.id},
        {"name", project.name},
        {"scene", {{"objects", std::move(objects)}}},
    };
}

Project projectFromJson(const Json& root) {
    if (!root.is_object() || root.value("format", std::string{}) != "kraft-project") {
        throw std::runtime_error("Le fichier n'est pas au format kraft-project.");
    }
    const auto version = root.at("version").get<std::uint32_t>();
    if (version < kProjectFormatVersionMin || version > kProjectFormatVersion) {
        throw std::runtime_error("Cette version de format de projet n'est pas prise en charge : " +
                                 std::to_string(version));
    }

    Project project;
    project.id = root.contains("projectId") ? root.at("projectId").get<std::string>() : makeId();
    project.name = root.value("name", std::string{"Mon jeu"});
    if (!validId(project.id) || !validText(project.name, 48)) {
        throw std::runtime_error("L'identifiant ou le nom du projet est invalide.");
    }
    const auto& rows = root.at("scene").at("objects");
    if (!rows.is_array() || rows.size() > kMaxSceneObjects) {
        throw std::runtime_error("La scène est invalide ou dépasse la limite de 512 objets.");
    }

    for (const auto& row : rows) {
        SceneObject object;
        object.id = row.contains("id") ? row.at("id").get<std::string>() : makeId();
        object.name = row.value("name", std::string{"Objet"});
        const auto& components = row.at("components");
        if (!components.is_array()) throw std::runtime_error("La liste de composants doit être un tableau.");

        for (const auto& component : components) {
            const auto type = component.value("type", std::string{});
            if (type == "Transform") {
                object.transform.position = vectorFromJson(component.at("position"), "position");
                object.transform.rotationDegrees = vectorFromJson(component.at("rotationDegrees"), "rotationDegrees");
                object.transform.scale = vectorFromJson(component.at("scale"), "scale");
            } else if (type == "MeshRenderer") {
                const auto primitive = component.value("primitive", std::string{"cube"});
                if (!primitiveFromString(primitive, object.mesh.primitive)) {
                    throw std::runtime_error("Primitive inconnue : " + primitive);
                }
                object.mesh.colorArgb = colorFromJson(component.value("colorArgb", Json{}), object.mesh.colorArgb);
                object.mesh.metallicFactor = component.value("metallicFactor", object.mesh.metallicFactor);
                object.mesh.roughnessFactor = component.value("roughnessFactor", object.mesh.roughnessFactor);
                object.mesh.modelAsset = component.value("modelAsset", std::string{});
                if (!std::isfinite(object.mesh.metallicFactor) || object.mesh.metallicFactor < 0.0f ||
                    object.mesh.metallicFactor > 1.0f ||
                    !std::isfinite(object.mesh.roughnessFactor) || object.mesh.roughnessFactor < 0.0f ||
                    object.mesh.roughnessFactor > 1.0f) {
                    throw std::runtime_error("Le matériau PBR doit rester entre 0 et 1.");
                }
                if (!object.mesh.modelAsset.empty() && !validModelAsset(object.mesh.modelAsset)) {
                    throw std::runtime_error("La référence de modèle 3D est invalide.");
                }
            } else if (type == "Spin") {
                object.spin = SpinBehavior{component.at("degreesPerSecond").get<float>()};
            } else if (type == "RigidBody") {
                RigidBody body;
                body.mass = component.value("mass", 1.0f);
                body.useGravity = component.value("useGravity", true);
                body.isKinematic = component.value("isKinematic", false);
                if (component.contains("velocity")) {
                    body.velocity = vectorFromJson(component.at("velocity"), "velocity");
                }
                object.rigidBody = body;
            } else if (type == "BoxCollider") {
                BoxCollider collider;
                if (component.contains("size")) {
                    collider.size = vectorFromJson(component.at("size"), "size");
                }
                if (component.contains("center")) {
                    collider.center = vectorFromJson(component.at("center"), "center");
                }
                collider.isTrigger = component.value("isTrigger", false);
                object.boxCollider = collider;
            } else if (type == "Script") {
                const auto language = component.value("language", std::string{"lua"});
                if (language != "lua") throw std::runtime_error("Seuls les scripts Lua sont pris en charge.");
                ScriptBehavior script;
                script.source = component.value("source", std::string{});
                if (script.source.size() > kMaxScriptSourceBytes || script.source.find('\0') != std::string::npos) {
                    throw std::runtime_error("Le script Lua dépasse 64 Kio ou contient un caractère nul.");
                }
                object.script = std::move(script);
            }
            // Unknown component types are kept verbatim so a load/save cycle never
            // drops data written by a newer editor (kraft-project v2).
            else {
                object.extraComponents.push_back(component.dump());
            }
        }

        std::string error;
        if (!project.scene.addObject(std::move(object), &error)) {
            throw std::runtime_error(error);
        }
    }
    return project;
}

}  // namespace

const char* toString(PrimitiveKind kind) noexcept {
    switch (kind) {
        case PrimitiveKind::Cube: return "cube";
        case PrimitiveKind::Plane: return "plane";
        case PrimitiveKind::Sphere: return "sphere";
    }
    return "cube";
}

bool primitiveFromString(std::string_view value, PrimitiveKind& output) noexcept {
    if (value == "cube") output = PrimitiveKind::Cube;
    else if (value == "plane") output = PrimitiveKind::Plane;
    else if (value == "sphere") output = PrimitiveKind::Sphere;
    else return false;
    return true;
}

const SceneObject* Scene::find(std::string_view id) const noexcept {
    for (const auto& object : objects_) {
        if (object.id == id) return &object;
    }
    return nullptr;
}

SceneObject* Scene::find(std::string_view id) noexcept {
    for (auto& object : objects_) {
        if (object.id == id) return &object;
    }
    return nullptr;
}

bool Scene::addObject(SceneObject object, std::string* error) {
    if (objects_.size() >= kMaxSceneObjects) {
        setError(error, "La scène a atteint la limite de 512 objets.");
        return false;
    }
    if (!validateObject(object, error)) return false;
    if (find(object.id) != nullptr) {
        setError(error, "Un objet avec cet identifiant existe déjà.");
        return false;
    }
    objects_.push_back(std::move(object));
    return true;
}

bool Scene::removeObject(std::string_view id) {
    const auto found = std::find_if(objects_.begin(), objects_.end(), [id](const SceneObject& object) {
        return object.id == id;
    });
    if (found == objects_.end()) return false;
    objects_.erase(found);
    return true;
}

std::optional<SceneObject> Scene::duplicate(std::string_view id, std::string* error) const {
    const SceneObject* source = find(id);
    if (source == nullptr) {
        setError(error, "L'objet à dupliquer n'existe pas.");
        return std::nullopt;
    }
    if (!validateObject(*source, error)) return std::nullopt;
    if (objects_.size() >= kMaxSceneObjects) {
        setError(error, "La scène a atteint la limite de 512 objets.");
        return std::nullopt;
    }
    SceneObject copy = *source;
    do {
        copy.id = makeId();
    } while (find(copy.id) != nullptr);
    constexpr std::string_view suffix = " copie";
    copy.name = takeUtf8Characters(source->name, 48 - suffix.size()) + std::string(suffix);
    copy.transform.position.x += 1.1f;
    if (!validateObject(copy, error)) return std::nullopt;
    return copy;
}

Project Project::empty(std::string projectName) {
    Project project;
    project.id = makeId();
    project.name = std::move(projectName);
    return project;
}

Project Project::starter(std::string projectName) {
    Project project = empty(std::move(projectName));
    SceneObject ground;
    ground.id = makeId();
    ground.name = "Sol";
    ground.mesh = {PrimitiveKind::Plane, 0xFF4B5769u};
    ground.transform.position = {0.0f, -0.52f, 0.0f};
    ground.transform.scale = {4.0f, 1.0f, 4.0f};
    project.scene.addObject(std::move(ground));

    SceneObject cube;
    cube.id = makeId();
    cube.name = "Cube animé";
    cube.mesh = {PrimitiveKind::Cube, 0xFFE87030u};
    cube.spin = SpinBehavior{70.0f};
    project.scene.addObject(std::move(cube));
    return project;
}

bool Project::save(const std::filesystem::path& path, std::string* error) const {
    if (!validId(id) || !validText(name, 48)) {
        setError(error, "L'identifiant ou le nom du projet est invalide.");
        return false;
    }
    if (scene.objects().size() > kMaxSceneObjects) {
        setError(error, "La scène dépasse la limite de 512 objets.");
        return false;
    }
    std::unordered_set<std::string> ids;
    for (const auto& object : scene.objects()) {
        if (!validateObject(object, error)) return false;
        if (!ids.insert(object.id).second) {
            setError(error, "La scène contient un identifiant d'objet en double.");
            return false;
        }
    }

    std::error_code filesystemError;
    if (!path.parent_path().empty()) {
        std::filesystem::create_directories(path.parent_path(), filesystemError);
        if (filesystemError) {
            setError(error, "Impossible de créer le dossier du projet : " + filesystemError.message());
            return false;
        }
    }
    const auto temporary = std::filesystem::path(path.string() + ".tmp");
    const auto backup = std::filesystem::path(path.string() + ".backup");
    const auto removeTemporary = [&temporary] {
        std::error_code ignored;
        std::filesystem::remove(temporary, ignored);
    };

    try {
        std::ofstream output(temporary, std::ios::binary | std::ios::trunc);
        if (!output) {
            setError(error, "Impossible d'ouvrir le fichier temporaire du projet.");
            return false;
        }
        output << projectToJson(*this).dump(2) << '\n';
        output.flush();
        if (!output) {
            output.close();
            removeTemporary();
            setError(error, "Échec d'écriture du projet.");
            return false;
        }
        output.close();
        if (!output) {
            removeTemporary();
            setError(error, "Échec de fermeture du fichier projet.");
            return false;
        }

        std::filesystem::rename(temporary, path, filesystemError);
        if (!filesystemError) return true;

        // Some filesystems do not replace an existing file with rename; keep a recoverable copy.
        std::error_code backupError;
        const bool hadPrevious = std::filesystem::exists(path, backupError);
        if (backupError) {
            removeTemporary();
            setError(error, "Impossible de vérifier le fichier projet : " + backupError.message());
            return false;
        }
        const bool hasRecoverableBackup = std::filesystem::exists(backup, backupError);
        if (backupError) {
            removeTemporary();
            setError(error, "Impossible de vérifier le fichier de secours : " + backupError.message());
            return false;
        }
        if (!hadPrevious && hasRecoverableBackup) {
            // A prior interrupted fallback left the destination missing. Restore the old file first.
            std::filesystem::rename(backup, path, backupError);
            removeTemporary();
            if (backupError) {
                setError(error, "Le projet précédent reste dans " + backup.string() + " : " + backupError.message());
            } else {
                setError(error, "L'ancien projet a été restauré; la nouvelle sauvegarde n'a pas été appliquée.");
            }
            return false;
        }
        if (hadPrevious) {
            if (hasRecoverableBackup) {
                std::filesystem::remove(backup, backupError);
                if (backupError) {
                    removeTemporary();
                    setError(error, "Impossible de retirer l'ancienne sauvegarde : " + backupError.message());
                    return false;
                }
            }
            backupError.clear();
            std::filesystem::rename(path, backup, backupError);
            if (backupError) {
                removeTemporary();
                setError(error, "Impossible de préserver l'ancien projet : " + backupError.message());
                return false;
            }
        }

        filesystemError.clear();
        std::filesystem::rename(temporary, path, filesystemError);
        if (filesystemError) {
            std::string message = "Impossible de finaliser la sauvegarde : " + filesystemError.message();
            if (hadPrevious) {
                std::error_code restoreError;
                std::filesystem::rename(backup, path, restoreError);
                if (restoreError) message += " L'ancien fichier reste dans " + backup.string() + ".";
            }
            removeTemporary();
            setError(error, std::move(message));
            return false;
        }
        std::filesystem::remove(backup, backupError);
        return true;
    } catch (const std::exception& exception) {
        removeTemporary();
        setError(error, exception.what());
        return false;
    }
}

bool Project::fromJson(std::string_view json, Project& output, std::string* error) {
    if (json.size() > kMaxProjectBytes) {
        setError(error, "Le document projet dépasse la limite de 8 Mio.");
        return false;
    }
    try {
        Json root = Json::parse(json.begin(), json.end());
        Project loaded = projectFromJson(root);
        output = std::move(loaded);
        return true;
    } catch (const std::exception& exception) {
        setError(error, exception.what());
        return false;
    }
}

bool Project::load(const std::filesystem::path& path, Project& output, std::string* error) {
    try {
        std::error_code filesystemError;
        const auto fileSize = std::filesystem::file_size(path, filesystemError);
        if (filesystemError) {
            setError(error, "Impossible d'ouvrir le fichier projet : " + filesystemError.message());
            return false;
        }
        if (fileSize > kMaxProjectBytes) {
            setError(error, "Le fichier projet dépasse la limite de 8 Mio.");
            return false;
        }
        std::ifstream input(path, std::ios::binary);
        if (!input) {
            setError(error, "Impossible d'ouvrir le fichier projet.");
            return false;
        }
        Json root;
        input >> root;
        if (input.bad()) {
            setError(error, "Échec de lecture du fichier projet.");
            return false;
        }
        Project loaded = projectFromJson(root);
        output = std::move(loaded);
        return true;
    } catch (const std::exception& exception) {
        setError(error, exception.what());
        return false;
    }
}

}  // namespace kraft::scene
