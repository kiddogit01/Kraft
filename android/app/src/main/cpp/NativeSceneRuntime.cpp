#include <jni.h>

#include <kraft/play/session.h>

#include <cstdint>
#include <memory>
#include <string>
#include <vector>

namespace {

inline constexpr std::size_t kTransformFloatsPerObject = 9;

// PlaySession is intentionally non-movable (it owns a ScriptRuntime bound to
// its scene), so the session stays behind a unique_ptr for its whole lifetime.
struct RuntimeSession {
    std::unique_ptr<kraft::play::PlaySession> session;
};

RuntimeSession* fromHandle(jlong handle) {
    return reinterpret_cast<RuntimeSession*>(static_cast<std::uintptr_t>(handle));
}

void throwIllegalArgument(JNIEnv* env, const std::string& message) {
    jclass exceptionClass = env->FindClass("java/lang/IllegalArgumentException");
    if (exceptionClass != nullptr) env->ThrowNew(exceptionClass, message.c_str());
}

// Builds Object[] { String[] ids, float[] packed } where packed holds 9 floats
// (position, rotationDegrees, scale) per id, at the same index. Transforms are
// addressed by scene object ID — never by document array position.
jobjectArray buildTransformResult(JNIEnv* env,
                                  const std::vector<kraft::play::TransformUpdate>& updates) {
    jclass objectClass = env->FindClass("java/lang/Object");
    if (objectClass == nullptr) return nullptr;
    jobjectArray result = env->NewObjectArray(2, objectClass, nullptr);
    if (result == nullptr) return nullptr;

    jclass stringClass = env->FindClass("java/lang/String");
    if (stringClass == nullptr) return nullptr;
    jobjectArray ids = env->NewObjectArray(static_cast<jsize>(updates.size()), stringClass, nullptr);
    if (ids == nullptr) return nullptr;

    std::vector<jfloat> packed;
    packed.reserve(updates.size() * kTransformFloatsPerObject);
    for (jsize index = 0; index < static_cast<jsize>(updates.size()); ++index) {
        const auto& update = updates[static_cast<std::size_t>(index)];
        jstring id = env->NewStringUTF(update.id.c_str());
        if (id == nullptr) return nullptr;
        env->SetObjectArrayElement(ids, index, id);
        env->DeleteLocalRef(id);
        packed.push_back(update.position.x);
        packed.push_back(update.position.y);
        packed.push_back(update.position.z);
        packed.push_back(update.rotationDegrees.x);
        packed.push_back(update.rotationDegrees.y);
        packed.push_back(update.rotationDegrees.z);
        packed.push_back(update.scale.x);
        packed.push_back(update.scale.y);
        packed.push_back(update.scale.z);
    }

    jfloatArray values = env->NewFloatArray(static_cast<jsize>(packed.size()));
    if (values == nullptr) return nullptr;
    if (!packed.empty()) {
        env->SetFloatArrayRegion(values, 0, static_cast<jsize>(packed.size()), packed.data());
    }

    env->SetObjectArrayElement(result, 0, ids);
    env->SetObjectArrayElement(result, 1, values);
    env->DeleteLocalRef(ids);
    env->DeleteLocalRef(values);
    return result;
}

// Flattens script diagnostics to the UTF-8 payload consumed by Kotlin.
jbyteArray diagnosticsToBytes(JNIEnv* env, const std::vector<kraft::scripting::ScriptError>& errors) {
    std::string payload;
    for (const auto& error : errors) {
        std::string line = error.objectId.empty() ? "Lua" : error.objectId;
        line += ": ";
        line += error.message;
        line.push_back('\n');
        payload += line;
    }
    jbyteArray output = env->NewByteArray(static_cast<jsize>(payload.size()));
    if (output != nullptr && !payload.empty()) {
        env->SetByteArrayRegion(output, 0, static_cast<jsize>(payload.size()),
                                reinterpret_cast<const jbyte*>(payload.data()));
    }
    return output;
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
        std::string error;
        auto playSession = kraft::play::PlaySession::create(document, &error);
        if (playSession == nullptr) {
            throwIllegalArgument(env, error.empty() ? "Le document projet est invalide." : error);
            return 0;
        }
        auto session = std::make_unique<RuntimeSession>();
        session->session = std::move(playSession);
        auto* handle = session.release();
        return static_cast<jlong>(reinterpret_cast<std::uintptr_t>(handle));
    } catch (const std::exception& error) {
        throwIllegalArgument(env, error.what());
        return 0;
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_step(JNIEnv* env, jclass, jlong handle,
                                                      jfloat deltaSeconds) {
    RuntimeSession* session = fromHandle(handle);
    if (session == nullptr) return env->NewObjectArray(0, env->FindClass("java/lang/Object"), nullptr);

    try {
        const auto updates = session->session->step(static_cast<double>(deltaSeconds));
        jobjectArray result = buildTransformResult(env, updates);
        if (result == nullptr && !env->ExceptionCheck()) {
            throwIllegalArgument(env, "Mémoire insuffisante pour les transformations.");
        }
        return result;
    } catch (const std::exception& error) {
        throwIllegalArgument(env, error.what());
        return nullptr;
    }
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_consumeScriptErrors(JNIEnv* env, jclass, jlong handle) {
    RuntimeSession* session = fromHandle(handle);
    if (session == nullptr) return env->NewByteArray(0);
    return diagnosticsToBytes(env, session->session->takeScriptErrors());
}

extern "C" JNIEXPORT void JNICALL
Java_com_kraft_mobile_editor_NativeSceneRuntime_destroy(JNIEnv*, jclass, jlong handle) {
    delete fromHandle(handle);
}
