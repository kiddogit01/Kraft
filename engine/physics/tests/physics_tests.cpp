#include <kraft/physics/world.h>

#include <cmath>
#include <iostream>
#include <limits>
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

kraft::scene::SceneObject makeBox(std::string id, float y) {
    using namespace kraft::scene;
    SceneObject object;
    object.id = std::move(id);
    object.name = "Box";
    object.transform.position.y = y;
    object.boxCollider = BoxCollider{};
    return object;
}

void testGravityAndDeltaClamp() {
    using namespace kraft::physics;
    using namespace kraft::scene;
    Scene scene;
    SceneObject falling = makeBox("falling", 10.0f);
    falling.rigidBody = RigidBody{};
    CHECK(scene.addObject(std::move(falling)));

    PhysicsWorld physics;
    const auto events = physics.step(scene, 0.2);  // clamped to 0.05 seconds
    CHECK(events.empty());
    const auto* result = scene.find("falling");
    CHECK(result != nullptr);
    CHECK(std::abs(result->rigidBody->velocity.y - (-9.81f * 0.05f)) < 0.0001f);
    CHECK(std::abs(result->transform.position.y - (10.0f - 9.81f * 0.05f * 0.05f)) < 0.0001f);

    const float oldY = result->transform.position.y;
    static_cast<void>(physics.step(scene, -1.0));
    static_cast<void>(physics.step(scene, std::numeric_limits<double>::infinity()));
    CHECK(scene.find("falling")->transform.position.y == oldY);
}

void testStaticFloorContact() {
    using namespace kraft::physics;
    using namespace kraft::scene;
    Scene scene;

    SceneObject floor = makeBox("floor", -0.5f);
    floor.name = "Floor";
    floor.boxCollider->size = {10.0f, 1.0f, 10.0f};
    CHECK(scene.addObject(std::move(floor)));

    SceneObject actor = makeBox("actor", 0.4f);
    actor.name = "Actor";
    actor.rigidBody = RigidBody{1.0f, false, false, {0.0f, -1.0f, 0.0f}};
    CHECK(scene.addObject(std::move(actor)));

    PhysicsWorld physics;
    const auto contacts = physics.step(scene, 1.0 / 60.0);
    CHECK(contacts.size() == 1);
    CHECK(contacts[0].firstObjectId == "floor");
    CHECK(contacts[0].secondObjectId == "actor");
    CHECK(contacts[0].normal.y > 0.99f);
    CHECK(!contacts[0].isTrigger);
    const auto* resolved = scene.find("actor");
    CHECK(resolved != nullptr);
    CHECK(resolved->transform.position.y > 0.49f);
    CHECK(std::abs(resolved->rigidBody->velocity.y) < 0.0001f);
}

void testTriggerReportsWithoutResolving() {
    using namespace kraft::physics;
    using namespace kraft::scene;
    Scene scene;

    SceneObject trigger = makeBox("trigger", 0.0f);
    trigger.boxCollider->isTrigger = true;
    CHECK(scene.addObject(std::move(trigger)));

    SceneObject actor = makeBox("actor", 0.0f);
    actor.rigidBody = RigidBody{1.0f, false, false, {}};
    CHECK(scene.addObject(std::move(actor)));

    PhysicsWorld physics;
    const auto contacts = physics.step(scene, 1.0 / 60.0);
    CHECK(contacts.size() == 1);
    CHECK(contacts[0].isTrigger);
    CHECK(std::abs(scene.find("actor")->transform.position.y) < 0.0001f);
}

void testEqualMassBodiesSeparateAndStop() {
    using namespace kraft::physics;
    using namespace kraft::scene;
    Scene scene;

    SceneObject left = makeBox("left", 0.0f);
    left.transform.position.x = -0.4f;
    left.rigidBody = RigidBody{1.0f, false, false, {1.0f, 0.0f, 0.0f}};
    CHECK(scene.addObject(std::move(left)));

    SceneObject right = makeBox("right", 0.0f);
    right.transform.position.x = 0.4f;
    right.rigidBody = RigidBody{1.0f, false, false, {-1.0f, 0.0f, 0.0f}};
    CHECK(scene.addObject(std::move(right)));

    PhysicsWorld physics;
    const auto contacts = physics.step(scene, 1.0 / 60.0);
    CHECK(contacts.size() == 1);
    const auto* resolvedLeft = scene.find("left");
    const auto* resolvedRight = scene.find("right");
    CHECK(resolvedLeft->transform.position.x < resolvedRight->transform.position.x);
    CHECK(std::abs(resolvedLeft->rigidBody->velocity.x) < 0.0001f);
    CHECK(std::abs(resolvedRight->rigidBody->velocity.x) < 0.0001f);
}

void testPhysicsSettingsAreValidated() {
    using namespace kraft::physics;
    PhysicsSettings invalid;
    invalid.solverIterations = 0;
    bool threw = false;
    try {
        PhysicsWorld physics(invalid);
        static_cast<void>(physics);
    } catch (const std::invalid_argument&) {
        threw = true;
    }
    CHECK(threw);
}

}  // namespace

int main() {
    try {
        testGravityAndDeltaClamp();
        testStaticFloorContact();
        testTriggerReportsWithoutResolving();
        testEqualMassBodiesSeparateAndStop();
        testPhysicsSettingsAreValidated();
        std::cout << "All Kraft physics tests passed.\n";
        return 0;
    } catch (const std::exception& error) {
        std::cerr << "Kraft physics test failure: " << error.what() << '\n';
        return 1;
    }
}
