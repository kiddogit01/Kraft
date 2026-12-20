#include <kraft/scene/scene.h>

#include <cmath>
#include <filesystem>
#include <fstream>
#include <iostream>
#include <limits>
#include <sstream>
#include <stdexcept>
#include <string>
#include <utility>

namespace {

void check(bool condition, const char* expression, int line) {
    if (!condition) {
        throw std::runtime_error(std::string("line ") + std::to_string(line) + ": " + expression);
    }
}

#define CHECK(expression) check(static_cast<bool>(expression), #expression, __LINE__)

kraft::scene::SceneObject cube(std::string id = "cube-1") {
    kraft::scene::SceneObject object;
    object.id = std::move(id);
    object.name = "Cube joueur";
    object.mesh = {kraft::scene::PrimitiveKind::Cube, 0xFF12ABEFu};
    object.spin = kraft::scene::SpinBehavior{90.0f};
    return object;
}

void testSceneOperations() {
    using namespace kraft::scene;
    Scene scene;
    std::string error;
    CHECK(scene.addObject(cube(), &error));
    CHECK(scene.find("cube-1") != nullptr);
    CHECK(scene.find("missing") == nullptr);

    CHECK(!scene.addObject(cube(), &error));
    CHECK(error.find("identifiant") != std::string::npos);

    const auto duplicate = scene.duplicate("cube-1", &error);
    CHECK(duplicate.has_value());
    CHECK(duplicate->id != "cube-1");
    CHECK(duplicate->name == "Cube joueur copie");
    CHECK(std::abs(duplicate->transform.position.x - 1.1f) < 0.0001f);

    CHECK(scene.addObject(*duplicate, &error));
    CHECK(scene.removeObject("cube-1"));
    CHECK(!scene.removeObject("cube-1"));
}

void testValidation() {
    using namespace kraft::scene;
    Scene scene;
    std::string error;

    auto invalidScale = cube();
    invalidScale.transform.scale.x = 0.0f;
    CHECK(!scene.addObject(std::move(invalidScale), &error));
    CHECK(!error.empty());

    auto infiniteSpin = cube("infinite-spin");
    infiniteSpin.spin = SpinBehavior{std::numeric_limits<float>::infinity()};
    CHECK(!scene.addObject(std::move(infiniteSpin), &error));

    auto invalidUtf8 = cube("bad-name");
    invalidUtf8.name = "bad\xC0\xAF";
    CHECK(!scene.addObject(std::move(invalidUtf8), &error));

    CHECK(!scene.addObject(cube("../escape"), &error));

    auto invalidBody = cube("invalid-body");
    invalidBody.rigidBody = RigidBody{0.0f, true, false, {}};
    CHECK(!scene.addObject(std::move(invalidBody), &error));

    auto invalidCollider = cube("invalid-collider");
    invalidCollider.boxCollider = BoxCollider{{1.0f, -1.0f, 1.0f}, {}, false};
    CHECK(!scene.addObject(std::move(invalidCollider), &error));

    auto invalidScript = cube("oversized-script");
    invalidScript.script = ScriptBehavior{std::string(kMaxScriptSourceBytes + 1, 'a')};
    CHECK(!scene.addObject(std::move(invalidScript), &error));

    auto nulScript = cube("nul-script");
    nulScript.script = ScriptBehavior{std::string("x\0y", 3)};
    CHECK(!scene.addObject(std::move(nulScript), &error));

    auto valid = cube("valid");
    valid.name = "Sphère du joueur";
    CHECK(scene.addObject(std::move(valid), &error));

    auto badMetallic = cube("bad-metallic");
    badMetallic.mesh.metallicFactor = 1.5f;
    CHECK(!scene.addObject(std::move(badMetallic), &error));
    CHECK(error.find("Métallique") != std::string::npos);

    auto badRoughness = cube("bad-roughness");
    badRoughness.mesh.roughnessFactor = std::numeric_limits<float>::quiet_NaN();
    CHECK(!scene.addObject(std::move(badRoughness), &error));

    auto badAsset = cube("bad-asset");
    badAsset.mesh.modelAsset = "../escape.glb";
    CHECK(!scene.addObject(std::move(badAsset), &error));

    auto goodAsset = cube("good-asset");
    goodAsset.mesh.modelAsset = "crate-12.glb";
    CHECK(scene.addObject(std::move(goodAsset), &error));
}

void testAndroidProjectFixture(const std::filesystem::path& directory) {
    using namespace kraft::scene;
    const auto file = directory / "android-fixture.kraft.json";
    std::ofstream output(file);
    output << R"json({
      "format": "kraft-project",
      "version": 1,
      "projectId": "android-project-001",
      "name": "Projet Android",
      "scene": {"objects": [
        {"id": "ground-001", "name": "Sol", "components": [
          {"type": "Transform", "position": [0.0, -0.52, 0.0], "rotationDegrees": [0.0, 0.0, 0.0], "scale": [4.0, 1.0, 4.0]},
          {"type": "MeshRenderer", "primitive": "plane", "colorArgb": "#FF4B5769"}
        ]},
        {"id": "sphere-001", "name": "Sphère joueur", "components": [
          {"type": "Transform", "position": [1.25, 0.5, -2.0], "rotationDegrees": [0.0, 15.0, 0.0], "scale": [0.75, 0.75, 0.75]},
          {"type": "MeshRenderer", "primitive": "sphere", "colorArgb": "#FF4D9EFF"},
          {"type": "Spin", "degreesPerSecond": 42.5},
          {"type": "RigidBody", "mass": 2.5, "useGravity": true, "isKinematic": false, "velocity": [1.0, 0.0, -1.0]},
          {"type": "BoxCollider", "size": [1.0, 1.0, 1.0], "center": [0.0, 0.0, 0.0], "isTrigger": false},
          {"type": "Script", "language": "lua", "source": "function on_update(dt) kraft.translate(dt, 0, 0) end"},
          {"type": "FutureComponent", "enabled": true}
        ]}
      ]}
    })json";
    output.close();

    Project project;
    std::string error;
    CHECK(Project::load(file, project, &error));
    CHECK(project.id == "android-project-001");
    CHECK(project.name == "Projet Android");
    CHECK(project.scene.objects().size() == 2);

    const auto* ground = project.scene.find("ground-001");
    CHECK(ground != nullptr);
    CHECK(ground->mesh.primitive == PrimitiveKind::Plane);
    CHECK(ground->mesh.colorArgb == 0xFF4B5769u);
    CHECK(std::abs(ground->transform.position.y + 0.52f) < 0.0001f);

    const auto* sphere = project.scene.find("sphere-001");
    CHECK(sphere != nullptr);
    CHECK(sphere->mesh.primitive == PrimitiveKind::Sphere);
    CHECK(sphere->mesh.colorArgb == 0xFF4D9EFFu);
    CHECK(sphere->spin.has_value());
    CHECK(std::abs(sphere->spin->degreesPerSecond - 42.5f) < 0.0001f);
    CHECK(sphere->rigidBody.has_value());
    CHECK(std::abs(sphere->rigidBody->mass - 2.5f) < 0.0001f);
    CHECK(sphere->rigidBody->useGravity);
    CHECK(std::abs(sphere->rigidBody->velocity.x - 1.0f) < 0.0001f);
    CHECK(sphere->boxCollider.has_value());
    CHECK(std::abs(sphere->boxCollider->size.x - 1.0f) < 0.0001f);
    CHECK(sphere->script.has_value());
    CHECK(sphere->script->source == "function on_update(dt) kraft.translate(dt, 0, 0) end");
    CHECK(sphere->extraComponents.size() == 1);
    CHECK(sphere->extraComponents[0].find("FutureComponent") != std::string::npos);
    CHECK(std::abs(sphere->mesh.metallicFactor - 0.0f) < 0.0001f);   // v1 default
    CHECK(std::abs(sphere->mesh.roughnessFactor - 0.68f) < 0.0001f); // v1 default
    CHECK(sphere->mesh.modelAsset.empty());

    std::ifstream fixtureInput(file);
    std::ostringstream fixtureJson;
    fixtureJson << fixtureInput.rdbuf();
    Project fromBytes;
    CHECK(Project::fromJson(fixtureJson.str(), fromBytes, &error));
    CHECK(fromBytes.scene.objects().size() == 2);
    CHECK(fromBytes.scene.find("sphere-001")->rigidBody.has_value());
}

void testProjectRoundTripAndAtomicReplacement(const std::filesystem::path& directory) {
    using namespace kraft::scene;
    auto project = Project::empty("Création du joueur");
    auto player = cube();
    player.rigidBody = RigidBody{2.5f, true, false, {0.0f, 1.25f, -0.5f}};
    player.boxCollider = BoxCollider{{0.8f, 1.6f, 0.8f}, {0.0f, 0.1f, 0.0f}, false};
    player.script = ScriptBehavior{"function on_update(dt) kraft.rotate(0, 90 * dt, 0) end"};
    CHECK(project.scene.addObject(std::move(player)));

    const auto file = directory / "roundtrip.kraft.json";
    std::string error;
    CHECK(project.save(file, &error));

    Project loaded;
    CHECK(Project::load(file, loaded, &error));
    CHECK(loaded.id == project.id);
    CHECK(loaded.name == "Création du joueur");
    CHECK(loaded.scene.objects().size() == 1);
    const auto* loadedCube = loaded.scene.find("cube-1");
    CHECK(loadedCube != nullptr);
    CHECK(loadedCube->mesh.primitive == PrimitiveKind::Cube);
    CHECK(loadedCube->mesh.colorArgb == 0xFF12ABEFu);
    CHECK(loadedCube->spin.has_value());
    CHECK(std::abs(loadedCube->spin->degreesPerSecond - 90.0f) < 0.0001f);
    CHECK(loadedCube->rigidBody.has_value());
    CHECK(std::abs(loadedCube->rigidBody->mass - 2.5f) < 0.0001f);
    CHECK(loadedCube->rigidBody->useGravity);
    CHECK(std::abs(loadedCube->rigidBody->velocity.y - 1.25f) < 0.0001f);
    CHECK(loadedCube->boxCollider.has_value());
    CHECK(std::abs(loadedCube->boxCollider->size.y - 1.6f) < 0.0001f);
    CHECK(std::abs(loadedCube->boxCollider->center.y - 0.1f) < 0.0001f);
    CHECK(loadedCube->script.has_value());
    CHECK(loadedCube->script->source == "function on_update(dt) kraft.rotate(0, 90 * dt, 0) end");

    loaded.name = "Version mise à jour";
    CHECK(loaded.save(file, &error));
    Project replaced;
    CHECK(Project::load(file, replaced, &error));
    CHECK(replaced.name == "Version mise à jour");

    replaced.scene.objects().push_back(cube());  // Duplicate ID bypassing addObject is still rejected on save.
    CHECK(!replaced.save(file, &error));
    CHECK(error.find("double") != std::string::npos);
}

void testInvalidFilesLeaveOutputUntouched(const std::filesystem::path& directory) {
    using namespace kraft::scene;
    const auto file = directory / "incompatible.kraft.json";
    {
        std::ofstream incompatible(file, std::ios::trunc);
        incompatible << R"({"format":"kraft-project","version":99,"scene":{"objects":[]}})";
    }

    Project unchanged = Project::empty("Unchanged");
    const auto oldId = unchanged.id;
    std::string error;
    CHECK(!Project::load(file, unchanged, &error));
    CHECK(unchanged.id == oldId);
    CHECK(!error.empty());

    {
        std::ofstream invalid(file, std::ios::trunc);
        invalid << R"({"format":"kraft-project","version":1,"projectId":"x","name":"bad","scene":{"objects":[{"id":"same","name":"A","components":[]},{"id":"same","name":"B","components":[]}]}})";
    }
    CHECK(!Project::load(file, unchanged, &error));
    CHECK(unchanged.id == oldId);
}

void testStarterScene() {
    using namespace kraft::scene;
    const auto project = Project::starter("Jeu de départ");
    CHECK(project.scene.objects().size() == 2);
    CHECK(project.scene.objects()[0].mesh.primitive == PrimitiveKind::Plane);
    CHECK(project.scene.objects()[1].spin.has_value());
}

// kraft-project v1 stays readable; saving always emits v2 with full material
// fidelity and without dropping components written by unknown editors.
void testVersionTwoMigration(const std::filesystem::path& directory) {
    using namespace kraft::scene;
    const std::string v1 = R"json({
      "format": "kraft-project",
      "version": 1,
      "projectId": "migration-001",
      "name": "Migration",
      "scene": {"objects": [
        {"id": "crate-001", "name": "Caisse", "components": [
          {"type": "Transform", "position": [1.0, 2.0, 3.0], "rotationDegrees": [0.0, 45.0, 0.0], "scale": [1.0, 1.0, 1.0]},
          {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFF0000",
           "metallicFactor": 0.4, "roughnessFactor": 0.25, "modelAsset": "crate-9.glb"},
          {"type": "FutureComponent", "enabled": true, "level": 3}
        ]}
      ]}
    })json";

    Project project;
    std::string error;
    CHECK(Project::fromJson(v1, project, &error));
    const auto* crate = project.scene.find("crate-001");
    CHECK(crate != nullptr);
    CHECK(std::abs(crate->mesh.metallicFactor - 0.4f) < 0.0001f);
    CHECK(std::abs(crate->mesh.roughnessFactor - 0.25f) < 0.0001f);
    CHECK(crate->mesh.modelAsset == "crate-9.glb");
    CHECK(crate->extraComponents.size() == 1);
    CHECK(crate->extraComponents[0].find("FutureComponent") != std::string::npos);

    const auto file = directory / "migration.kraft.json";
    CHECK(project.save(file, &error));

    std::ifstream firstInput(file);
    std::ostringstream firstDump;
    firstDump << firstInput.rdbuf();
    firstInput.close();
    CHECK(firstDump.str().find("\"version\": 2") != std::string::npos);
    CHECK(firstDump.str().find("\"metallicFactor\": 0.4") != std::string::npos);
    CHECK(firstDump.str().find("\"modelAsset\": \"crate-9.glb\"") != std::string::npos);
    CHECK(firstDump.str().find("FutureComponent") != std::string::npos);

    Project reloaded;
    CHECK(Project::load(file, reloaded, &error));
    const auto* again = reloaded.scene.find("crate-001");
    CHECK(again != nullptr);
    CHECK(std::abs(again->mesh.metallicFactor - 0.4f) < 0.0001f);
    CHECK(std::abs(again->mesh.roughnessFactor - 0.25f) < 0.0001f);
    CHECK(again->mesh.modelAsset == "crate-9.glb");
    CHECK(again->extraComponents.size() == 1);

    // A second load/save cycle is byte-stable (no drift, no data loss).
    CHECK(reloaded.save(file, &error));
    std::ifstream secondInput(file);
    std::ostringstream secondDump;
    secondDump << secondInput.rdbuf();
    CHECK(firstDump.str() == secondDump.str());

    // Out-of-range PBR factors and unsafe asset names are rejected on read.
    const std::string badMaterial = R"json({
      "format": "kraft-project", "version": 1, "projectId": "bad-mat", "name": "Bad",
      "scene": {"objects": [{"id": "b1", "name": "B", "components": [
        {"type": "Transform", "position": [0,0,0], "rotationDegrees": [0,0,0], "scale": [1,1,1]},
        {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFFFFFF", "metallicFactor": 1.5}
      ]}]}
    })json";
    Project rejected;
    CHECK(!Project::fromJson(badMaterial, rejected, &error));
    CHECK(!error.empty());

    const std::string badAsset = R"json({
      "format": "kraft-project", "version": 1, "projectId": "bad-asset", "name": "Bad",
      "scene": {"objects": [{"id": "b2", "name": "B", "components": [
        {"type": "Transform", "position": [0,0,0], "rotationDegrees": [0,0,0], "scale": [1,1,1]},
        {"type": "MeshRenderer", "primitive": "cube", "colorArgb": "#FFFFFFFF", "modelAsset": "../evil.glb"}
      ]}]}
    })json";
    CHECK(!Project::fromJson(badAsset, rejected, &error));

    const std::string unsupported = R"json({"format":"kraft-project","version":3,"scene":{"objects":[]}})json";
    CHECK(!Project::fromJson(unsupported, rejected, &error));
}

void testEmptyScriptComponentPersists(const std::filesystem::path& directory) {
    using namespace kraft::scene;
    Project project = Project::empty("Script vierge");
    auto object = cube("empty-script");
    object.script = ScriptBehavior{};
    CHECK(project.scene.addObject(std::move(object)));

    const auto file = directory / "empty-script.kraft.json";
    std::string error;
    CHECK(project.save(file, &error));
    Project loaded;
    CHECK(Project::load(file, loaded, &error));
    const auto* result = loaded.scene.find("empty-script");
    CHECK(result != nullptr);
    CHECK(result->script.has_value());
    CHECK(result->script->source.empty());
}

}  // namespace

int main() {
    try {
        const auto directory = std::filesystem::temp_directory_path() / "kraft-scene-tests";
        std::error_code error;
        std::filesystem::remove_all(directory, error);
        std::filesystem::create_directories(directory);

        testSceneOperations();
        testValidation();
        testAndroidProjectFixture(directory);
        testProjectRoundTripAndAtomicReplacement(directory);
        testInvalidFilesLeaveOutputUntouched(directory);
        testStarterScene();
        testVersionTwoMigration(directory);
        testEmptyScriptComponentPersists(directory);

        std::filesystem::remove_all(directory, error);
        std::cout << "All Kraft scene tests passed.\n";
        return 0;
    } catch (const std::exception& error) {
        std::cerr << "Kraft scene test failure: " << error.what() << '\n';
        return 1;
    }
}
