#pragma once

#include <kraft/physics/world.h>
#include <kraft/scene/scene.h>
#include <kraft/scripting/runtime.h>

#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace kraft::play {

// One runtime transform, addressed by scene object ID — never by array index.
struct TransformUpdate {
    std::string id;
    scene::Vec3 position{};
    scene::Vec3 rotationDegrees{};
    scene::Vec3 scale{1.0f, 1.0f, 1.0f};
};

// A running play session: parsed project + Lua scripts + physics stepping.
// This is the engine-side core behind the Android JNI bridge; keeping it here
// lets the exact production code be exercised by native tests.
class PlaySession {
public:
    // Parses a kraft-project document (v1 or v2) and starts every script.
    // Returns nullptr and fills *error for invalid documents or sessions.
    [[nodiscard]] static std::unique_ptr<PlaySession> create(std::string_view projectJson,
                                                             std::string* error = nullptr);

    // Non-copyable and non-movable on purpose: ScriptRuntime holds a reference
    // to this object's scene, which would dangle after a move.
    PlaySession(const PlaySession&) = delete;
    PlaySession& operator=(const PlaySession&) = delete;
    PlaySession(PlaySession&&) = delete;
    PlaySession& operator=(PlaySession&&) = delete;

    // Runs one frame: Lua on_update(deltaSeconds) then the physics step.
    // Returns the transform of every object, keyed by ID (order = scene order).
    [[nodiscard]] std::vector<TransformUpdate> step(double deltaSeconds);

    // Returns and clears script diagnostics accumulated since the last call.
    [[nodiscard]] std::vector<scripting::ScriptError> takeScriptErrors();

    [[nodiscard]] const scene::Project& project() const noexcept { return project_; }

private:
    explicit PlaySession(scene::Project project);

    scene::Project project_;
    physics::PhysicsWorld physics_;
    scripting::ScriptRuntime scripts_;
    std::vector<scripting::ScriptError> pendingScriptErrors_;
};

}  // namespace kraft::play
