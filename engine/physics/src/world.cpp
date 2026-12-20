#include <kraft/physics/world.h>

#include <algorithm>
#include <cmath>
#include <set>
#include <stdexcept>
#include <utility>

namespace kraft::physics {
namespace {

using scene::BoxCollider;
using scene::SceneObject;
using scene::Vec3;

Vec3 add(const Vec3& a, const Vec3& b) {
    return {a.x + b.x, a.y + b.y, a.z + b.z};
}

Vec3 subtract(const Vec3& a, const Vec3& b) {
    return {a.x - b.x, a.y - b.y, a.z - b.z};
}

Vec3 multiply(const Vec3& value, float scalar) {
    return {value.x * scalar, value.y * scalar, value.z * scalar};
}

float dot(const Vec3& a, const Vec3& b) {
    return a.x * b.x + a.y * b.y + a.z * b.z;
}

struct Aabb {
    Vec3 center;
    Vec3 halfSize;
};

Aabb bounds(const SceneObject& object, const BoxCollider& collider) {
    const auto& scale = object.transform.scale;
    return {
        {
            object.transform.position.x + collider.center.x * scale.x,
            object.transform.position.y + collider.center.y * scale.y,
            object.transform.position.z + collider.center.z * scale.z,
        },
        {
            collider.size.x * std::abs(scale.x) * 0.5f,
            collider.size.y * std::abs(scale.y) * 0.5f,
            collider.size.z * std::abs(scale.z) * 0.5f,
        },
    };
}

float inverseMass(const SceneObject& object) {
    if (!object.rigidBody || object.rigidBody->isKinematic ||
        !std::isfinite(object.rigidBody->mass) || object.rigidBody->mass <= 0.0f) {
        return 0.0f;
    }
    return 1.0f / object.rigidBody->mass;
}

Vec3 velocity(const SceneObject& object) {
    return object.rigidBody ? object.rigidBody->velocity : Vec3{};
}

void setVelocity(SceneObject& object, const Vec3& value) {
    if (object.rigidBody && !object.rigidBody->isKinematic) {
        object.rigidBody->velocity = value;
    }
}

}  // namespace

PhysicsWorld::PhysicsWorld(PhysicsSettings settings) : settings_(settings) {
    if (!std::isfinite(settings_.gravity.x) || !std::isfinite(settings_.gravity.y) ||
        !std::isfinite(settings_.gravity.z) || !std::isfinite(settings_.maxDeltaSeconds) ||
        settings_.maxDeltaSeconds <= 0.0f || settings_.maxDeltaSeconds > 1.0f ||
        !std::isfinite(settings_.positionCorrection) || settings_.positionCorrection < 0.0f ||
        settings_.positionCorrection > 1.0f || !std::isfinite(settings_.penetrationSlop) ||
        settings_.penetrationSlop < 0.0f || !std::isfinite(settings_.restitution) ||
        settings_.restitution < 0.0f || settings_.restitution > 1.0f ||
        settings_.solverIterations == 0 || settings_.solverIterations > 32) {
        throw std::invalid_argument("Invalid PhysicsSettings.");
    }
}

std::vector<CollisionEvent> PhysicsWorld::step(scene::Scene& world, double deltaSeconds) const {
    std::vector<CollisionEvent> events;
    if (!std::isfinite(deltaSeconds) || deltaSeconds <= 0.0) return events;
    const float dt = static_cast<float>(std::min(deltaSeconds, static_cast<double>(settings_.maxDeltaSeconds)));
    auto& objects = world.objects();

    // Semi-implicit Euler integration for dynamic bodies.
    for (auto& object : objects) {
        if (!object.rigidBody || object.rigidBody->isKinematic) continue;
        auto& body = *object.rigidBody;
        if (!std::isfinite(body.mass) || body.mass <= 0.0f ||
            !std::isfinite(body.velocity.x) || !std::isfinite(body.velocity.y) ||
            !std::isfinite(body.velocity.z)) continue;
        if (body.useGravity) {
            body.velocity.x += settings_.gravity.x * dt;
            body.velocity.y += settings_.gravity.y * dt;
            body.velocity.z += settings_.gravity.z * dt;
        }
        object.transform.position.x += body.velocity.x * dt;
        object.transform.position.y += body.velocity.y * dt;
        object.transform.position.z += body.velocity.z * dt;
    }

    std::set<std::pair<std::size_t, std::size_t>> reportedPairs;
    for (std::size_t iteration = 0; iteration < settings_.solverIterations; ++iteration) {
        for (std::size_t aIndex = 0; aIndex < objects.size(); ++aIndex) {
            auto& a = objects[aIndex];
            if (!a.boxCollider) continue;
            for (std::size_t bIndex = aIndex + 1; bIndex < objects.size(); ++bIndex) {
                auto& b = objects[bIndex];
                if (!b.boxCollider) continue;

                const float inverseMassA = inverseMass(a);
                const float inverseMassB = inverseMass(b);
                const float inverseMassSum = inverseMassA + inverseMassB;
                if (inverseMassSum <= 0.0f) continue;  // static-static pairs do not participate

                const Aabb boxA = bounds(a, *a.boxCollider);
                const Aabb boxB = bounds(b, *b.boxCollider);
                const Vec3 difference = subtract(boxB.center, boxA.center);
                const Vec3 overlap{
                    boxA.halfSize.x + boxB.halfSize.x - std::abs(difference.x),
                    boxA.halfSize.y + boxB.halfSize.y - std::abs(difference.y),
                    boxA.halfSize.z + boxB.halfSize.z - std::abs(difference.z),
                };
                if (overlap.x <= 0.0f || overlap.y <= 0.0f || overlap.z <= 0.0f) continue;

                Vec3 normal{};
                float penetration = overlap.x;
                if (overlap.y < penetration) {
                    penetration = overlap.y;
                    normal.y = difference.y >= 0.0f ? 1.0f : -1.0f;
                } else {
                    normal.x = difference.x >= 0.0f ? 1.0f : -1.0f;
                }
                if (overlap.z < penetration) {
                    penetration = overlap.z;
                    normal = {0.0f, 0.0f, difference.z >= 0.0f ? 1.0f : -1.0f};
                }

                const bool trigger = a.boxCollider->isTrigger || b.boxCollider->isTrigger;
                if (reportedPairs.emplace(aIndex, bIndex).second) {
                    events.push_back({a.id, b.id, normal, penetration, trigger});
                }
                if (trigger) continue;

                const float correctionMagnitude =
                    std::max(penetration - settings_.penetrationSlop, 0.0f) *
                    settings_.positionCorrection / inverseMassSum;
                const Vec3 correction = multiply(normal, correctionMagnitude);
                if (inverseMassA > 0.0f) {
                    a.transform.position = subtract(a.transform.position, multiply(correction, inverseMassA));
                }
                if (inverseMassB > 0.0f) {
                    b.transform.position = add(b.transform.position, multiply(correction, inverseMassB));
                }

                const Vec3 velocityA = velocity(a);
                const Vec3 velocityB = velocity(b);
                const Vec3 relativeVelocity = subtract(velocityB, velocityA);
                const float velocityAlongNormal = dot(relativeVelocity, normal);
                if (velocityAlongNormal < 0.0f) {
                    const float impulseMagnitude =
                        -(1.0f + settings_.restitution) * velocityAlongNormal / inverseMassSum;
                    const Vec3 impulse = multiply(normal, impulseMagnitude);
                    if (inverseMassA > 0.0f) {
                        setVelocity(a, subtract(velocityA, multiply(impulse, inverseMassA)));
                    }
                    if (inverseMassB > 0.0f) {
                        setVelocity(b, add(velocityB, multiply(impulse, inverseMassB)));
                    }
                }
            }
        }
    }
    return events;
}

}  // namespace kraft::physics
