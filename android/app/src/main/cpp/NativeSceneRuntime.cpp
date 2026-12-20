#include <jni.h>

#include <kraft/physics/world.h>
#include <kraft/scene/scene.h>

#include <cstdint>
#include <exception>
#include <string>
#include <utility>
#include <vector>

namespace {

struct RuntimeSession {
    kraft::scene::Project project;
    kraft::physics::PhysicsWorld physics;

    explicit RuntimeSession(kraft::scene::Project value) : project(std::move(value)) {}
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
        auto* session = new RuntimeSession(std::move(project));
        return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(session));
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
        static_cast<void>(session->physics.step(session->project.scene, deltaSeconds));
        const auto& objects = session->project.scene.objects();
        std::vector<jfloat> positions;
        positions.reserve(objects.size() * 3);
        for (const auto& object : objects) {
            positions.push_back(object.transform.position.x);
            positions.push_back(object.transform.position.y);
            positions.push_back(object.transform.position.z);
        }
        jfloatArray output = env->NewFloatArray(static_cast<jsize>(positions.size()));
        if (output != nullptr && !positions.empty()) {
            env->SetFloatArrayRegion(output, 0, static_cast<jsize>(positions.size()), positions.data());
        }
        return output;
    } catch (const std::exception& error) {
        throwIllegalArgument(env, error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT void JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_destroy(JNIEnv*, jclass, jlong handle) {
    delete fromHandle(handle);
}
