package com.norman.openworldeditor.engine.world;

/**
 * Thread-local transaction state active only while the editor executes a 2PC silent write or
 * Phase-B topology awakening on the current thread.
 *
 * <p>Isolating via {@link ThreadLocal} guarantees background world-generation threads never get
 * accidentally suppressed, keeping zero save/runtime side effects outside the active edit.
 */
public final class EditorTransactionContext {

    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);

    private EditorTransactionContext() {
    }

    private static final class State {
        int physicsDepth;
        int dropDepth;
    }

    /** True while destructive physics updates (falling blocks, liquid spreading) are suppressed. */
    public static boolean isSuppressingPhysics() {
        return STATE.get().physicsDepth > 0;
    }

    /** True while item drops from overwritten containers/blocks must be suppressed. */
    public static boolean isSuppressingDrops() {
        return STATE.get().dropDepth > 0;
    }

    /** Executes Phase A silent placement/teardown with both physics ticks and item drops suppressed. */
    public static void runSilent(Runnable action) {
        runWithSuppression(action);
    }

    /**
     * Executes Phase B topology awakening (capability invalidation, connecting shapes, tech neighbor
     * updates) while still keeping falling-block/liquid ticks and stray item drops suppressed.
     */
    public static void runPhaseB(Runnable action) {
        runWithSuppression(action);
    }

    private static void runWithSuppression(Runnable action) {
        State state = STATE.get();
        state.physicsDepth++;
        state.dropDepth++;
        try {
            action.run();
        } finally {
            state.physicsDepth--;
            state.dropDepth--;
            if (state.physicsDepth == 0 && state.dropDepth == 0) {
                STATE.remove();
            }
        }
    }
}
