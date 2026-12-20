#include <kraft/scripting/runtime.h>

#include <chrono>
#include <cmath>
#include <iostream>
#include <limits>
#include <stdexcept>
#include <string>
#include <utility>
#include <vector>

namespace {

void check(bool condition, const char* expression, int line) {
    if (!condition) {
        throw std::runtime_error(std::string("line ") + std::to_string(line) + ": " + expression);
    }
}

#define CHECK(expression) check(static_cast<bool>(expression), #expression, __LINE__)

kraft::scene::SceneObject makeObject(std::string id, std::string source) {
    kraft::scene::SceneObject object;
    object.id = std::move(id);
    object.name = "Lua actor";
    object.script = kraft::scene::ScriptBehavior{std::move(source)};
    return object;
}

void testScriptLifecycleAndTransformApi() {
    using namespace kraft::scene;
    using namespace kraft::scripting;

    Scene scene;
    CHECK(scene.addObject(makeObject("lua-actor", R"lua(
        local ticks = 0
        function on_start()
            assert(io == nil and os == nil and package == nil and debug == nil)
            assert(pcall == nil and xpcall == nil and load == nil and dofile == nil)
            kraft.translate(0, 1, 0)
        end
        function on_update(dt)
            ticks = ticks + 1
            kraft.translate(2 * dt, 0, 0)
            kraft.rotate(0, 90 * dt, 0)
            local x, y, z = kraft.get_position()
            if ticks == 2 then kraft.set_position(x, y, z + 1) end
            kraft.set_scale(1 + ticks * 0.1, 1, 1)
        end
    )lua")));

    ScriptRuntime runtime(scene);
    std::vector<ScriptError> errors;
    CHECK(runtime.start(&errors));
    CHECK(errors.empty());
    CHECK(runtime.running());
    CHECK(runtime.update(0.5, &errors));  // Lua delta is capped at 0.25 s.
    CHECK(runtime.update(0.1, &errors));
    CHECK(errors.empty());

    const auto* object = scene.find("lua-actor");
    CHECK(object != nullptr);
    CHECK(std::abs(object->transform.position.x - 0.7f) < 0.0001f);
    CHECK(std::abs(object->transform.position.y - 1.0f) < 0.0001f);
    CHECK(std::abs(object->transform.position.z - 1.0f) < 0.0001f);
    CHECK(std::abs(object->transform.rotationDegrees.y - 31.5f) < 0.0001f);
    CHECK(std::abs(object->transform.scale.x - 1.2f) < 0.0001f);

    runtime.stop();
    CHECK(!runtime.running());
}

void testErrorsAreIsolatedAndLoopsAreBounded() {
    using namespace kraft::scene;
    using namespace kraft::scripting;

    Scene scene;
    CHECK(scene.addObject(makeObject("valid", "function on_update(dt) kraft.translate(dt, 0, 0) end")));
    CHECK(scene.addObject(makeObject("bad", "function on_update(dt) while true do end end")));
    ScriptRuntime runtime(scene);
    std::vector<ScriptError> errors;
    CHECK(runtime.start(&errors));
    CHECK(errors.empty());

    const auto begin = std::chrono::steady_clock::now();
    CHECK(!runtime.update(1.0 / 60.0, &errors));
    const auto elapsed = std::chrono::steady_clock::now() - begin;
    CHECK(elapsed < std::chrono::seconds(2));
    CHECK(errors.size() == 1);
    CHECK(errors[0].objectId == "bad");
    CHECK(errors[0].message.find("Budget d'instructions") != std::string::npos);
    CHECK(std::abs(scene.find("valid")->transform.position.x - 1.0f / 60.0f) < 0.0001f);

    errors.clear();
    CHECK(runtime.update(1.0 / 60.0, &errors));  // Failed scripts are disabled, not retried every frame.
    CHECK(errors.empty());
    CHECK(std::abs(scene.find("valid")->transform.position.x - 2.0f / 60.0f) < 0.0001f);
}

void testInvalidScriptsAndMemoryLimitsAreReported() {
    using namespace kraft::scene;
    using namespace kraft::scripting;

    Scene scene;
    CHECK(scene.addObject(makeObject("syntax", "function on_start(")));
    CHECK(scene.addObject(makeObject("memory", R"lua(
        function on_start()
            local large = string.rep("x", 600000)
            assert(#large == 600000)
        end
    )lua")));
    CHECK(scene.addObject(makeObject("good", "function on_start() kraft.set_position(3, 4, 5) end")));

    ScriptRuntime runtime(scene);
    std::vector<ScriptError> errors;
    CHECK(!runtime.start(&errors));
    CHECK(runtime.running());
    CHECK(errors.size() == 2);
    CHECK(errors[0].objectId == "syntax");
    CHECK(errors[1].objectId == "memory");
    CHECK(scene.find("good") != nullptr);
    CHECK(std::abs(scene.find("good")->transform.position.x - 3.0f) < 0.0001f);
    CHECK(std::abs(scene.find("good")->transform.position.y - 4.0f) < 0.0001f);
    CHECK(std::abs(scene.find("good")->transform.position.z - 5.0f) < 0.0001f);
}

void testInvalidDeltaIsRejected() {
    using namespace kraft::scene;
    using namespace kraft::scripting;
    Scene scene;
    CHECK(scene.addObject(makeObject("actor", "function on_update(dt) end")));
    ScriptRuntime runtime(scene);
    std::vector<ScriptError> errors;
    CHECK(runtime.start(&errors));
    CHECK(!runtime.update(std::numeric_limits<double>::quiet_NaN(), &errors));
    CHECK(errors.size() == 1);
}

void testActiveScriptCountLimit() {
    using namespace kraft::scene;
    using namespace kraft::scripting;
    Scene scene;
    for (std::size_t index = 0; index <= kMaxScriptInstances; ++index) {
        const std::string id = "script-" + std::to_string(index);
        CHECK(scene.addObject(makeObject(id, "function on_start() end")));
    }

    ScriptRuntime runtime(scene);
    std::vector<ScriptError> errors;
    CHECK(!runtime.start(&errors));
    CHECK(errors.size() == 1);
    CHECK(errors.front().objectId == "script-" + std::to_string(kMaxScriptInstances));
}

}  // namespace

int main() {
    try {
        testScriptLifecycleAndTransformApi();
        testErrorsAreIsolatedAndLoopsAreBounded();
        testInvalidScriptsAndMemoryLimitsAreReported();
        testInvalidDeltaIsRejected();
        testActiveScriptCountLimit();
        std::cout << "All Kraft scripting tests passed.\n";
        return 0;
    } catch (const std::exception& error) {
        std::cerr << "Kraft scripting test failure: " << error.what() << '\n';
        return 1;
    }
}
