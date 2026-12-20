#include <kraft/play/session.h>

#include <cmath>
#include <iostream>
#include <stdexcept>
#include <string>

namespace {

void check(bool condition, const char* expression, int line) {
    if (!condition) {
        throw std::runtime_error(std::string("line ") + std::to_string(line) + ": " + expression);
    }
}
#define CHECK(condition) check(static_cast<bool>(condition), #condition, __LINE__)

constexpr const char* kMoverObject = R"obj({"id":"mover-01","name":"Mover","components":[
  {"type":"Transform","position":[0.0,1.0,0.0],"rotationDegrees":[0.0,0.0,0.0],"scale":[1.0,1.0,1.0]},
  {"type":"Script","language":"lua","source":"function on_update(dt) kraft.translate(dt, 0, 0) end"}
]})obj";

constexpr const char* kFallerObject = R"obj({"id":"faller-01","name":"Faller","components":[
  {"type":"Transform","position":[0.0,5.0,0.0],"rotationDegrees":[0.0,0.0,0.0],"scale":[1.0,1.0,1.0]},
  {"type":"RigidBody","mass":1.0,"useGravity":true,"isKinematic":false,"velocity":[0.0,0.0,0.0]},
  {"type":"BoxCollider","size":[1.0,1.0,1.0],"center":[0.0,0.0,0.0],"isTrigger":false}
]})obj";

constexpr const char* kStaticObject = R"obj({"id":"static-01","name":"Static","components":[
  {"type":"Transform","position":[3.0,0.0,0.0],"rotationDegrees":[0.0,15.0,0.0],"scale":[2.0,2.0,2.0]},
  {"type":"MeshRenderer","primitive":"cube","colorArgb":"#FFFFFFFF",
   "metallicFactor":0.5,"roughnessFactor":0.4,"modelAsset":"crate-9.glb"}
]})obj";

constexpr const char* kBadScriptObject = R"obj({"id":"bad-01","name":"Bad","components":[
  {"type":"Transform","position":[0.0,0.0,7.0],"rotationDegrees":[0.0,0.0,0.0],"scale":[1.0,1.0,1.0]},
  {"type":"Script","language":"lua","source":"function on_update(dt) error(\"boom\") end"}
]})obj";

std::string projectDocument(const std::string& objectsJson, int version = 2) {
    return std::string(R"({"format":"kraft-project","version":)") + std::to_string(version) +
           R"(,"projectId":"play-001","name":"Session de test","scene":{"objects":[)" +
           objectsJson + "]" + "}" + "}";
}

const kraft::play::TransformUpdate* findUpdate(const std::vector<kraft::play::TransformUpdate>& updates,
                                               const std::string& id) {
    for (const auto& update : updates) {
        if (update.id == id) return &update;
    }
    return nullptr;
}

void testCreateValidation() {
    using kraft::play::PlaySession;
    std::string error;

    CHECK(PlaySession::create("not json at all", &error) == nullptr);
    CHECK(!error.empty());

    error.clear();
    CHECK(PlaySession::create(
              R"({"format":"other","version":2,"scene":{"objects":[]}})", &error) == nullptr);
    CHECK(!error.empty());

    error.clear();
    CHECK(PlaySession::create(
              R"({"format":"kraft-project","version":99,"scene":{"objects":[]}})", &error) == nullptr);
    CHECK(!error.empty());

    // A v1 document (previous format version) still starts a session.
    error.clear();
    const auto v1 = projectDocument(std::string(kStaticObject), 1);
    auto session = PlaySession::create(v1, &error);
    CHECK(session != nullptr);
    CHECK(session->project().scene.objects().size() == 1);
    CHECK(session->project().scene.find("static-01") != nullptr);
}

void testTransformUpdatesAreIdAddressed() {
    using kraft::play::PlaySession;
    const auto document = projectDocument(
        std::string(kStaticObject) + "," + kMoverObject + "," + kFallerObject);
    auto session = PlaySession::create(document);
    CHECK(session != nullptr);

    const auto updates = session->step(0.016);
    CHECK(updates.size() == 3);

    // Every scene object is reported exactly once, addressed by its ID.
    const auto& objects = session->project().scene.objects();
    for (const auto& object : objects) {
        const auto* update = findUpdate(updates, object.id);
        CHECK(update != nullptr);
        CHECK(update->id == object.id);
    }

    // A document whose objects are reordered must still map transforms by ID.
    const auto reordered = projectDocument(
        std::string(kFallerObject) + "," + kStaticObject + "," + kMoverObject);
    auto other = PlaySession::create(reordered);
    CHECK(other != nullptr);
    const auto otherUpdates = other->step(0.016);
    CHECK(otherUpdates.size() == 3);
    const auto* staticUpdate = findUpdate(otherUpdates, "static-01");
    CHECK(staticUpdate != nullptr);
    CHECK(std::abs(staticUpdate->position.x - 3.0f) < 0.0001f);
    CHECK(std::abs(staticUpdate->rotationDegrees.y - 15.0f) < 0.0001f);
    CHECK(std::abs(staticUpdate->scale.x - 2.0f) < 0.0001f);
    CHECK(std::abs(staticUpdate->scale.y - 2.0f) < 0.0001f);
    CHECK(std::abs(staticUpdate->scale.z - 2.0f) < 0.0001f);
}

void testPhysicsMovesRigidBodiesById() {
    using kraft::play::PlaySession;
    const auto document = projectDocument(
        std::string(kStaticObject) + "," + kMoverObject + "," + kFallerObject);
    auto session = PlaySession::create(document);
    CHECK(session != nullptr);

    for (int frame = 0; frame < 10; ++frame) {
        const auto updates = session->step(0.016);
        CHECK(updates.size() == 3);

        const auto* faller = findUpdate(updates, "faller-01");
        CHECK(faller != nullptr);
        CHECK(faller->position.y < 5.0f);  // gravity pulled it down

        const auto* staticObject = findUpdate(updates, "static-01");
        CHECK(staticObject != nullptr);
        CHECK(std::abs(staticObject->position.x - 3.0f) < 0.0001f);

        const auto* mover = findUpdate(updates, "mover-01");
        CHECK(mover != nullptr);
        CHECK(std::abs(mover->position.y - 1.0f) < 0.0001f);  // no Rigidbody: static
    }

    // Overlong deltas are clamped by the physics settings (no tunneling jump).
    auto clamped = PlaySession::create(document);
    CHECK(clamped != nullptr);
    const auto before = clamped->step(0.016);
    const auto* beforeFaller = findUpdate(before, "faller-01");
    CHECK(beforeFaller != nullptr);
    const float yBefore = beforeFaller->position.y;
    const auto after = clamped->step(10.0);
    const auto* afterFaller = findUpdate(after, "faller-01");
    CHECK(afterFaller != nullptr);
    CHECK(afterFaller->position.y < yBefore);
    CHECK(afterFaller->position.y > 4.9f);  // clamped to 50 ms, not 10 s of free fall
}

void testScriptMovesItsOwnObjectById() {
    using kraft::play::PlaySession;
    const auto document = projectDocument(
        std::string(kStaticObject) + "," + kMoverObject + "," + kFallerObject);
    auto session = PlaySession::create(document);
    CHECK(session != nullptr);

    constexpr double dt = 0.02;
    const auto updates = session->step(dt);
    const auto* mover = findUpdate(updates, "mover-01");
    CHECK(mover != nullptr);
    CHECK(std::abs(mover->position.x - dt) < 0.0001f);   // kraft.translate(dt, 0, 0)
    CHECK(std::abs(mover->position.y - 1.0f) < 0.0001f);

    const auto second = session->step(dt);
    const auto* moverAgain = findUpdate(second, "mover-01");
    CHECK(moverAgain != nullptr);
    CHECK(std::abs(moverAgain->position.x - 2.0 * dt) < 0.0001f);

    // The other objects were not touched by the script.
    const auto* faller = findUpdate(second, "faller-01");
    CHECK(faller != nullptr);
    CHECK(std::abs(faller->position.x) < 0.0001f);
}

void testScriptErrorsAreReportedWithoutStoppingOthers() {
    using kraft::play::PlaySession;
    const auto document = projectDocument(
        std::string(kMoverObject) + "," + kBadScriptObject);
    auto session = PlaySession::create(document);
    CHECK(session != nullptr);

    constexpr double dt = 0.02;
    const auto updates = session->step(dt);
    CHECK(updates.size() == 2);

    const auto errors = session->takeScriptErrors();
    CHECK(!errors.empty());
    bool mentionedBadObject = false;
    for (const auto& error : errors) {
        if (error.objectId == "bad-01") mentionedBadObject = true;
    }
    CHECK(mentionedBadObject);

    // Diagnostics are drained once.
    CHECK(session->takeScriptErrors().empty());

    // The healthy script keeps running even after the faulty one failed.
    const auto second = session->step(dt);
    const auto* mover = findUpdate(second, "mover-01");
    CHECK(mover != nullptr);
    CHECK(std::abs(mover->position.x - 2.0 * dt) < 0.0001f);
}

void testMaterialFidelityRoundTrip() {
    using kraft::play::PlaySession;
    const auto document = projectDocument(std::string(kStaticObject));
    auto session = PlaySession::create(document);
    CHECK(session != nullptr);
    const auto* object = session->project().scene.find("static-01");
    CHECK(object != nullptr);
    CHECK(std::abs(object->mesh.metallicFactor - 0.5f) < 0.0001f);
    CHECK(std::abs(object->mesh.roughnessFactor - 0.4f) < 0.0001f);
    CHECK(object->mesh.modelAsset == "crate-9.glb");
}

}  // namespace

int main() {
    try {
        testCreateValidation();
        testTransformUpdatesAreIdAddressed();
        testPhysicsMovesRigidBodiesById();
        testScriptMovesItsOwnObjectById();
        testScriptErrorsAreReportedWithoutStoppingOthers();
        testMaterialFidelityRoundTrip();
        std::cout << "All Kraft play session tests passed.\n";
        return 0;
    } catch (const std::exception& error) {
        std::cerr << "Kraft play test failure: " << error.what() << '\n';
        return 1;
    }
}
