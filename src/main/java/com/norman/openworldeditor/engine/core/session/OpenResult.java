package com.norman.openworldeditor.engine.core.session;

/** Outcome of {@link EditorSessionRegistry#open}. */
public enum OpenResult {

    /** A new session was created. */
    OPENED,

    /** The player already had a session; nothing changed. */
    ALREADY_OPEN,

    /** The registry is at capacity and refused the new session. */
    FULL
}
