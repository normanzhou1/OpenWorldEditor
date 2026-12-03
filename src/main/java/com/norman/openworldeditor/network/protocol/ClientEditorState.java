package com.norman.openworldeditor.network.protocol;

/**
 * Client-side mirror of the server's editor state.
 *
 * <p>Plain static state on purpose: it holds no Minecraft types, so the same class is safe to touch
 * from common code on both physical sides, and the UI (stage 1.8) can read it without knowing which
 * loader delivered the message.
 *
 * <p>Fields are {@code volatile} because a payload handler may run on the network thread; readers
 * on the render thread must see the latest value without synchronising.
 */
public final class ClientEditorState {

    private static volatile boolean active;
    private static volatile String dimension = "";

    private ClientEditorState() {
    }

    /** Applies an authoritative state message from the server. */
    public static void apply(EditorStatePayload payload) {
        active = payload.active();
        dimension = payload.dimension();
        updatedAt = System.nanoTime();
    }

    public static boolean isActive() {
        return active;
    }

    public static String dimension() {
        return dimension;
    }

    /** Forgets the state, e.g. on disconnect. */
    public static void reset() {
        apply(EditorStatePayload.INACTIVE);
    }

    private static volatile long updatedAt;

    /** Monotonic timestamp of the last applied message, for debugging. */
    public static long updatedAt() {
        return updatedAt;
    }
}
