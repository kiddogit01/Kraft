#pragma once

#include <kraft/scene/scene.h>

#include <cstddef>
#include <string>
#include <vector>

namespace kraft::physics {

struct PhysicsSettings {
    scene::Vec3 gravity{0.0f, -9.81f, 0.0f};
    float maxDeltaSeconds = 0.05f;
    float positionCorrection = 0.8f;
    float penetrationSlop = 0.001f;
    float restitution = 0.0f;
    std::size_t solverIterations = 4;
};

// Contact normal points from firstObjectId toward secondObjectId.
struct CollisionEvent {
    std::string firstObjectId;
    std::string secondObjectId;
    scene::Vec3 normal{};
    float penetration = 0.0f;
    bool isTrigger = false;
};

// Deterministic, fixed-feature AABB physics for the current prototype runtime.
// Rotated collider bounds, joints, continuous collision detection and sleeping are not included.
class PhysicsWorld {
public:
    explicit PhysicsWorld(PhysicsSettings settings = {});

    [[nodiscard]] const PhysicsSettings& settings() const noexcept { return settings_; }

    // Integrates dynamic RigidBodies and resolves BoxCollider contacts. A missing Rigidbody is static.
    // The input delta is clamped to maxDeltaSeconds; invalid/non-positive deltas do nothing.
    [[nodiscard]] std::vector<CollisionEvent> step(scene::Scene& world, double deltaSeconds) const;

private:
    PhysicsSettings settings_;
};

}  // namespace kraft::physics
