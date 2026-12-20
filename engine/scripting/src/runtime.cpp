#include <kraft/scripting/runtime.h>

extern "C" {
#include <lauxlib.h>
#include <lua.h>
#include <lualib.h>
}

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <limits>
#include <memory>
#include <new>
#include <string_view>
#include <utility>

namespace kraft::scripting {
namespace {

inline constexpr std::size_t kMaxScriptErrorBytes = 2048;
inline constexpr int kInstructionHookQuantum = 1000;
inline constexpr double kMaxDeltaSeconds = 0.25;

struct MemoryBudget {
    std::size_t used = 0;
};

void* limitedAllocator(void* userData, void* pointer, std::size_t oldSize, std::size_t newSize) {
    auto& budget = *static_cast<MemoryBudget*>(userData);
    if (pointer == nullptr) oldSize = 0;

    if (newSize == 0) {
        std::free(pointer);
        budget.used -= std::min(budget.used, oldSize);
        return nullptr;
    }

    if (newSize > oldSize && newSize - oldSize > kMaxScriptMemoryBytes - std::min(budget.used, kMaxScriptMemoryBytes)) {
        return nullptr;
    }

    void* replacement = std::realloc(pointer, newSize);
    if (replacement == nullptr) return nullptr;

    if (newSize >= oldSize) budget.used += newSize - oldSize;
    else budget.used -= std::min(budget.used, oldSize - newSize);
    return replacement;
}

struct ScriptInstance {
    scene::Scene* scene = nullptr;
    std::string objectId;
    MemoryBudget memory;
    lua_State* state = nullptr;
    int instructionsRemaining = 0;
    bool active = true;

    ScriptInstance(scene::Scene& owner, std::string id) : scene(&owner), objectId(std::move(id)) {}
    ~ScriptInstance() {
        if (state != nullptr) lua_close(state);
    }

    bool initialize(std::string_view source, std::string& error);
    bool invoke(const char* callback, bool passDelta, double deltaSeconds, std::string& error);
    void beginInstructionBudget() noexcept { instructionsRemaining = kMaxScriptInstructionsPerCall; }
};

ScriptInstance* instanceFromClosure(lua_State* state) {
    return static_cast<ScriptInstance*>(lua_touserdata(state, lua_upvalueindex(1)));
}

scene::SceneObject* currentObject(lua_State* state, ScriptInstance* instance) {
    if (instance == nullptr || instance->scene == nullptr) {
        luaL_error(state, "Le contexte du script Kraft est indisponible.");
        return nullptr;
    }
    auto* object = instance->scene->find(instance->objectId);
    if (object == nullptr) luaL_error(state, "L'objet du script n'existe plus dans la scène.");
    return object;
}

bool readVector(lua_State* state, int firstIndex, scene::Vec3& output) {
    const lua_Number x = luaL_checknumber(state, firstIndex);
    const lua_Number y = luaL_checknumber(state, firstIndex + 1);
    const lua_Number z = luaL_checknumber(state, firstIndex + 2);
    constexpr lua_Number limit = static_cast<lua_Number>(std::numeric_limits<float>::max());
    if (!std::isfinite(x) || !std::isfinite(y) || !std::isfinite(z) ||
        std::abs(x) > limit || std::abs(y) > limit || std::abs(z) > limit) {
        luaL_error(state, "Les coordonnées doivent être des nombres finis compris dans la plage float.");
        return false;
    }
    output = {static_cast<float>(x), static_cast<float>(y), static_cast<float>(z)};
    return true;
}

bool finiteVector(const scene::Vec3& value) {
    return std::isfinite(value.x) && std::isfinite(value.y) && std::isfinite(value.z);
}

int translate(lua_State* state) {
    auto* instance = instanceFromClosure(state);
    scene::Vec3 delta;
    if (!readVector(state, 1, delta)) return 0;
    auto* object = currentObject(state, instance);
    const scene::Vec3 next{
        object->transform.position.x + delta.x,
        object->transform.position.y + delta.y,
        object->transform.position.z + delta.z,
    };
    if (!finiteVector(next)) return luaL_error(state, "kraft.translate produirait une position non finie.");
    object->transform.position = next;
    return 0;
}

int setPosition(lua_State* state) {
    auto* instance = instanceFromClosure(state);
    scene::Vec3 value;
    if (!readVector(state, 1, value)) return 0;
    currentObject(state, instance)->transform.position = value;
    return 0;
}

int getPosition(lua_State* state) {
    const auto* object = currentObject(state, instanceFromClosure(state));
    lua_pushnumber(state, object->transform.position.x);
    lua_pushnumber(state, object->transform.position.y);
    lua_pushnumber(state, object->transform.position.z);
    return 3;
}

int rotate(lua_State* state) {
    auto* instance = instanceFromClosure(state);
    scene::Vec3 delta;
    if (!readVector(state, 1, delta)) return 0;
    auto* object = currentObject(state, instance);
    const scene::Vec3 next{
        object->transform.rotationDegrees.x + delta.x,
        object->transform.rotationDegrees.y + delta.y,
        object->transform.rotationDegrees.z + delta.z,
    };
    if (!finiteVector(next)) return luaL_error(state, "kraft.rotate produirait une rotation non finie.");
    object->transform.rotationDegrees = next;
    return 0;
}

int setRotation(lua_State* state) {
    auto* instance = instanceFromClosure(state);
    scene::Vec3 value;
    if (!readVector(state, 1, value)) return 0;
    currentObject(state, instance)->transform.rotationDegrees = value;
    return 0;
}

int getRotation(lua_State* state) {
    const auto* object = currentObject(state, instanceFromClosure(state));
    lua_pushnumber(state, object->transform.rotationDegrees.x);
    lua_pushnumber(state, object->transform.rotationDegrees.y);
    lua_pushnumber(state, object->transform.rotationDegrees.z);
    return 3;
}

int setScale(lua_State* state) {
    auto* instance = instanceFromClosure(state);
    scene::Vec3 value;
    if (!readVector(state, 1, value)) return 0;
    if (value.x < 0.01f || value.y < 0.01f || value.z < 0.01f ||
        value.x > 100.0f || value.y > 100.0f || value.z > 100.0f) {
        return luaL_error(state, "Chaque axe d'échelle doit rester entre 0.01 et 100.");
    }
    currentObject(state, instance)->transform.scale = value;
    return 0;
}

int getScale(lua_State* state) {
    const auto* object = currentObject(state, instanceFromClosure(state));
    lua_pushnumber(state, object->transform.scale.x);
    lua_pushnumber(state, object->transform.scale.y);
    lua_pushnumber(state, object->transform.scale.z);
    return 3;
}

void setApiFunction(lua_State* state, ScriptInstance* instance, const char* name, lua_CFunction function) {
    lua_pushlightuserdata(state, instance);
    lua_pushcclosure(state, function, 1);
    lua_setfield(state, -2, name);
}

void removeGlobal(lua_State* state, const char* name) {
    lua_pushnil(state);
    lua_setglobal(state, name);
}

void installSandbox(lua_State* state, ScriptInstance* instance) {
    luaL_requiref(state, "_G", luaopen_base, 1);
    lua_pop(state, 1);
    luaL_requiref(state, LUA_MATHLIBNAME, luaopen_math, 1);
    lua_pop(state, 1);
    luaL_requiref(state, LUA_STRLIBNAME, luaopen_string, 1);
    lua_pop(state, 1);
    luaL_requiref(state, LUA_TABLIBNAME, luaopen_table, 1);
    lua_pop(state, 1);
    luaL_requiref(state, LUA_UTF8LIBNAME, luaopen_utf8, 1);
    lua_pop(state, 1);

    removeGlobal(state, "dofile");
    removeGlobal(state, "loadfile");
    removeGlobal(state, "load");
    removeGlobal(state, "collectgarbage");
    removeGlobal(state, "print");
    removeGlobal(state, "pcall");
    removeGlobal(state, "xpcall");

    lua_newtable(state);
    setApiFunction(state, instance, "translate", translate);
    setApiFunction(state, instance, "set_position", setPosition);
    setApiFunction(state, instance, "get_position", getPosition);
    setApiFunction(state, instance, "rotate", rotate);
    setApiFunction(state, instance, "set_rotation", setRotation);
    setApiFunction(state, instance, "get_rotation", getRotation);
    setApiFunction(state, instance, "set_scale", setScale);
    setApiFunction(state, instance, "get_scale", getScale);
    lua_setglobal(state, "kraft");
}

void instructionLimitHook(lua_State* state, lua_Debug*) {
    auto** slot = static_cast<ScriptInstance**>(lua_getextraspace(state));
    auto* instance = slot == nullptr ? nullptr : *slot;
    if (instance == nullptr) {
        luaL_error(state, "Le contexte du script Kraft est indisponible.");
        return;
    }
    instance->instructionsRemaining -= kInstructionHookQuantum;
    if (instance->instructionsRemaining <= 0) {
        luaL_error(state, "Budget d'instructions Lua dépassé pour cet appel.");
    }
}

std::string luaErrorMessage(lua_State* state) {
    std::size_t length = 0;
    const char* message = lua_tolstring(state, -1, &length);
    if (message == nullptr) return "Erreur Lua (le message n'est pas une chaîne).";
    length = std::min(length, kMaxScriptErrorBytes);
    return std::string(message, length);
}

}  // namespace

bool ScriptInstance::initialize(std::string_view source, std::string& error) {
    state = lua_newstate(limitedAllocator, &memory);
    if (state == nullptr) {
        error = "Mémoire insuffisante pour créer la machine virtuelle Lua.";
        return false;
    }
    *static_cast<ScriptInstance**>(lua_getextraspace(state)) = this;
    installSandbox(state, this);
    lua_settop(state, 0);

    const int loadStatus = luaL_loadbufferx(state, source.data(), source.size(), objectId.c_str(), "t");
    if (loadStatus != LUA_OK) {
        error = luaErrorMessage(state);
        lua_settop(state, 0);
        return false;
    }
    beginInstructionBudget();
    lua_sethook(state, instructionLimitHook, LUA_MASKCOUNT, kInstructionHookQuantum);
    const int runStatus = lua_pcall(state, 0, 0, 0);
    lua_sethook(state, nullptr, 0, 0);
    if (runStatus != LUA_OK) {
        error = luaErrorMessage(state);
        lua_settop(state, 0);
        return false;
    }
    lua_settop(state, 0);
    return invoke("on_start", false, 0.0, error);
}

bool ScriptInstance::invoke(const char* callback, bool passDelta, double deltaSeconds, std::string& error) {
    lua_settop(state, 0);
    lua_getglobal(state, callback);
    if (lua_isnil(state, -1)) {
        lua_settop(state, 0);
        return true;
    }
    if (!lua_isfunction(state, -1)) {
        error = std::string(callback) + " doit être une fonction Lua.";
        lua_settop(state, 0);
        return false;
    }
    int argumentCount = 0;
    if (passDelta) {
        lua_pushnumber(state, static_cast<lua_Number>(deltaSeconds));
        argumentCount = 1;
    }
    beginInstructionBudget();
    lua_sethook(state, instructionLimitHook, LUA_MASKCOUNT, kInstructionHookQuantum);
    const int status = lua_pcall(state, argumentCount, 0, 0);
    lua_sethook(state, nullptr, 0, 0);
    if (status != LUA_OK) {
        error = luaErrorMessage(state);
        lua_settop(state, 0);
        return false;
    }
    lua_settop(state, 0);
    return true;
}

struct ScriptRuntime::Impl {
    scene::Scene& scene;
    std::vector<std::unique_ptr<ScriptInstance>> instances;
    bool started = false;

    explicit Impl(scene::Scene& value) : scene(value) {}
};

ScriptRuntime::ScriptRuntime(scene::Scene& scene) : impl_(std::make_unique<Impl>(scene)) {}
ScriptRuntime::~ScriptRuntime() = default;
ScriptRuntime::ScriptRuntime(ScriptRuntime&&) noexcept = default;
ScriptRuntime& ScriptRuntime::operator=(ScriptRuntime&&) noexcept = default;

bool ScriptRuntime::start(std::vector<ScriptError>* errors) {
    if (errors != nullptr) errors->clear();
    if (!impl_) return false;

    impl_->instances.clear();
    impl_->started = true;
    bool success = true;
    std::size_t scriptCount = 0;
    for (const auto& object : impl_->scene.objects()) {
        if (!object.script || object.script->source.empty()) continue;

        if (scriptCount >= kMaxScriptInstances) {
            success = false;
            if (errors != nullptr) errors->push_back({object.id, "La scène dépasse la limite de 64 scripts actifs."});
            continue;
        }
        ++scriptCount;
        if (object.script->source.size() > scene::kMaxScriptSourceBytes ||
            object.script->source.find('\0') != std::string::npos) {
            success = false;
            if (errors != nullptr) errors->push_back({object.id, "Le script dépasse 64 Kio ou contient un caractère nul."});
            continue;
        }

        auto instance = std::make_unique<ScriptInstance>(impl_->scene, object.id);
        std::string error;
        if (!instance->initialize(object.script->source, error)) {
            success = false;
            if (errors != nullptr) errors->push_back({object.id, std::move(error)});
            continue;
        }
        impl_->instances.push_back(std::move(instance));
    }
    return success;
}

bool ScriptRuntime::update(double deltaSeconds, std::vector<ScriptError>* errors) {
    if (errors != nullptr) errors->clear();
    if (!impl_ || !impl_->started) {
        if (errors != nullptr) errors->push_back({{}, "Le runtime Lua n'a pas été démarré."});
        return false;
    }
    if (!std::isfinite(deltaSeconds) || deltaSeconds < 0.0) {
        if (errors != nullptr) errors->push_back({{}, "Le delta de mise à jour Lua doit être fini et positif."});
        return false;
    }
    if (deltaSeconds == 0.0) return true;

    const double safeDelta = std::min(deltaSeconds, kMaxDeltaSeconds);
    bool success = true;
    for (auto& instance : impl_->instances) {
        if (!instance->active) continue;
        std::string error;
        if (!instance->invoke("on_update", true, safeDelta, error)) {
            instance->active = false;
            success = false;
            if (errors != nullptr) errors->push_back({instance->objectId, std::move(error)});
        }
    }
    return success;
}

void ScriptRuntime::stop() noexcept {
    if (!impl_) return;
    impl_->instances.clear();
    impl_->started = false;
}

bool ScriptRuntime::running() const noexcept {
    return impl_ != nullptr && impl_->started;
}

}  // namespace kraft::scripting
