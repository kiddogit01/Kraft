#pragma once

#include <kraft/scene/scene.h>

#include <cstddef>
#include <memory>
#include <string>
#include <vector>

namespace kraft::scripting {

inline constexpr std::size_t kMaxScriptInstances = 64;
inline constexpr std::size_t kMaxScriptMemoryBytes = 512u * 1024u;
inline constexpr int kMaxScriptInstructionsPerCall = 50'000;

struct ScriptError {
    std::string objectId;
    std::string message;
};

// Runs one isolated, memory/instruction-limited Lua VM per scripted scene object.
// Lua scripts may define on_start() and on_update(deltaSeconds). The `kraft` table
// exposes transform getters/setters; file, OS, package, debug and coroutine APIs
// are intentionally not loaded.
class ScriptRuntime {
public:
    explicit ScriptRuntime(scene::Scene& scene);
    ~ScriptRuntime();

    ScriptRuntime(const ScriptRuntime&) = delete;
    ScriptRuntime& operator=(const ScriptRuntime&) = delete;
    ScriptRuntime(ScriptRuntime&&) noexcept;
    ScriptRuntime& operator=(ScriptRuntime&&) noexcept;

    // Starts every non-empty script. Invalid scripts are reported individually;
    // valid scripts still start. Returns false if at least one script failed.
    bool start(std::vector<ScriptError>* errors = nullptr);

    // Executes each active on_update callback. Each callback has a fresh
    // instruction budget; a script that errors is disabled for the session.
    bool update(double deltaSeconds, std::vector<ScriptError>* errors = nullptr);

    void stop() noexcept;
    [[nodiscard]] bool running() const noexcept;

private:
    struct Impl;
    std::unique_ptr<Impl> impl_;
};

}  // namespace kraft::scripting
