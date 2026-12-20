#include <jni.h>

#include <kraft/physics/world.h>
#include <kraft/scene/scene.h>
#include <kraft/scripting/runtime.h>

#include <algorithm>
#include <cstdint>
#include <exception>
#include <memory>
#include <string>
#include <utility>
#include <vector>

namespace {

inline constexpr std::size_t kMaxDiagnosticBytes = 8u * 1024u;
inline constexpr std::size_t kTransformFloatsPerObject = 9;

struct RuntimeSession {
    kraft::scene::Project project;
    kraft::physics::PhysicsWorld physics;
    kraft::scripting::ScriptRuntime scripts;
    std::string scriptDiagnostics;

    explicit RuntimeSession(kraft::scene::Project value)
        : project(std::move(value)), scripts(project.scene) {}

    void appendScriptErrors(const std::vector<kraft::scripting::ScriptError>& errors) {
        for (const auto& error : errors) {
            if (scriptDiagnostics.size() >= kMaxDiagnosticBytes) return;
            std::string message = error.objectId.empty() ? "Lua" : error.objectId;
            message += ": ";
            message += error.message;
            message.push_back('\n');
            const auto remaining = kMaxDiagnosticBytes - scriptDiagnostics.size();
            scriptDiagnostics.append(message.data(), std::min(message.size(), remaining));
        }
    }
};

RuntimeSession* fromHandle(jlong handle) {
    return reinterpret_cast<RuntimeSession*>(static_cast<std::uintptr_t>(handle));
}

void throwIllegalArgument(JNIEnv* env, const std::string& message) {
    jclass exceptionClass = env->FindClass("java/lang/IllegalArgumentException");
    if (exceptionClass != nullptr) env->ThrowNew(exceptionClass, message.c_str());
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_create(JNIEnv* env, jclass, jbyteArray projectJsonUtf8) {
    if (projectJsonUtf8 == nullptr) {
        throwIllegalArgument(env, "Le document projet est absent.");
        return 0;
    }
    const jsize length = env->GetArrayLength(projectJsonUtf8);
    if (length < 0 || length > 8 * 1024 * 1024) {
        throwIllegalArgument(env, "Le document projet dépasse la limite de 8 Mio.");
        return 0;
    }

    try {
        std::string document(static_cast<std::size_t>(length), '\0');
        if (length > 0) {
            env->GetByteArrayRegion(projectJsonUtf8, 0, length,
                                    reinterpret_cast<jbyte*>(document.data()));
            if (env->ExceptionCheck()) return 0;
        }
        kraft::scene::Project project;
        std::string error;
        if (!kraft::scene::Project::fromJson(document, project, &error)) {
            throwIllegalArgument(env, error.empty() ? "Le document projet est invalide." : error);
            return 0;
        }

        auto session = std::make_unique<RuntimeSession>(std::move(project));
        std::vector<kraft::scripting::ScriptError> scriptErrors;
        static_cast<void>(session->scripts.start(&scriptErrors));
        session->appendScriptErrors(scriptErrors);
        auto* handle = session.release();
        return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(handle));
    } catch (const std::exception& error) {
        throwIllegalArgument(env, error.what());
        return 0;
    }
}

extern "C" JNIEXPORT jfloatArray JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_step(JNIEnv* env, jclass, jlong handle,
                                                       jfloat deltaSeconds) {
    RuntimeSession* session = fromHandle(handle);
    if (session == nullptr) return env->NewFloatArray(0);

    try {
        std::vector<kraft::scripting::ScriptError> scriptErrors;
        static_cast<void>(session->scripts.update(static_cast<double>(deltaSeconds), &scriptErrors));
        session->appendScriptErrors(scriptErrors);
        static_cast<void>(session->physics.step(session->project.scene, deltaSeconds));

        const auto& objects = session->project.scene.objects();
        std::vector<jfloat> transforms;
        transforms.reserve(objects.size() * kTransformFloatsPerObject);
        for (const auto& object : objects) {
            transforms.push_back(object.transform.position.x);
            transforms.push_back(object.transform.position.y);
            transforms.push_back(object.transform.position.z);
            transforms.push_back(object.transform.rotationDegrees.x);
            transforms.push_back(object.transform.rotationDegrees.y);
            transforms.push_back(object.transform.rotationDegrees.z);
            transforms.push_back(object.transform.scale.x);
            transforms.push_back(object.transform.scale.y);
            transforms.push_back(object.transform.scale.z);
        }
        jfloatArray output = env->NewFloatArray(static_cast<jsize>(transforms.size()));
        if (output != nullptr && !transforms.empty()) {
            env->SetFloatArrayRegion(output, 0, static_cast<jsize>(transforms.size()), transforms.data());
        }
        return output;
    } catch (const std::exception& error) {
        throwIllegalArgument(env, error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_consumeScriptErrors(JNIEnv* env, jclass, jlong handle) {
    RuntimeSession* session = fromHandle(handle);
    if (session == nullptr) return env->NewByteArray(0);

    const std::string diagnostics = std::exchange(session->scriptDiagnostics, std::string{});
    jbyteArray output = env->NewByteArray(static_cast<jsize>(diagnostics.size()));
    if (output != nullptr && !diagnostics.empty()) {
        env->SetByteArrayRegion(output, 0, static_cast<jsize>(diagnostics.size()),
                                reinterpret_cast<const jbyte*>(diagnostics.data()));
    }
    return output;
}

extern "C" JNIEXPORT void JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_destroy(JNIEnv*, jclass, jlong handle) {
    delete fromHandle(handle);
}
