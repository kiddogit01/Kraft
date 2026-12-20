package com.kraft.mobile.editor;

/**
 * Thin JNI bridge to Kraft's native play session (scene + physics + Lua).
 *
 * <p>Transforms are addressed by scene object ID: {@link #step} returns
 * {@code Object[]{ String[] ids, float[] packed }} where {@code packed} holds
 * nine floats (position xyz, rotationDegrees xyz, scale xyz) per id at the same
 * index. Callers must map by id, never by document array position.</p>
 */
public final class NativeSceneRuntime {
    static {
        System.loadLibrary("kraft_runtime");
    }

    private NativeSceneRuntime() {}

    /** Creates an isolated play session from UTF-8 kraft-project (v1 or v2) JSON. */
    public static native long create(byte[] projectJsonUtf8);

    /**
     * Advances the play session and returns {@code Object[]{ String[] ids, float[] packed }}.
     * Each id pairs with 9 floats (position, rotation in degrees, scale).
     */
    public static native Object[] step(long handle, float deltaSeconds);

    /** Returns and clears UTF-8 Lua diagnostics accumulated since the previous call. */
    public static native byte[] consumeScriptErrors(long handle);

    /** Releases the native session. Safe to call with a zero handle. */
    public static native void destroy(long handle);
}
