package com.kraft.mobile.editor;

/** Thin JNI bridge to Kraft's native scene/physics runtime. */
public final class NativeSceneRuntime {
    static {
        System.loadLibrary("kraft_runtime");
    }

    private NativeSceneRuntime() {}

    /** Creates an isolated play-session from UTF-8 kraft-project v1 JSON. */
    public static native long create(byte[] projectJsonUtf8);

    /** Advances the play-session and returns xyz world positions in serialized object order. */
    public static native float[] step(long handle, float deltaSeconds);

    /** Releases the native session. Safe to call with a zero handle. */
    public static native void destroy(long handle);
}
