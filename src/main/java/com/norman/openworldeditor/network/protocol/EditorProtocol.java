package com.norman.openworldeditor.network.protocol;

import net.minecraft.resources.Identifier;

/**
 * Wire contract shared by both loaders.
 *
 * <p>The protocol version is exchanged in {@link EnterEditorPayload} and checked by the server
 * before a session is opened: a client built against a different contract gets an explicit
 * {@link EditorStatePayload#inactive()} answer instead of a half-working editor.
 *
 * <p>Payload ids never change once released; new behaviour gets a new id or a version bump.
 */
public final class EditorProtocol {

    /** Bumped whenever the payload set or any field layout changes. */
    public static final int VERSION = 4;

    public static final Identifier ENTER_EDITOR =
            Identifier.fromNamespaceAndPath("openworldeditor", "enter_editor");
    public static final Identifier EXIT_EDITOR =
            Identifier.fromNamespaceAndPath("openworldeditor", "exit_editor");
    public static final Identifier EDITOR_STATE =
            Identifier.fromNamespaceAndPath("openworldeditor", "editor_state");

    /** C2S: a crosshair-hit block offered as the next selection corner. */
    public static final Identifier SELECTION_CORNER =
            Identifier.fromNamespaceAndPath("openworldeditor", "selection_corner");
    /** C2S: an explicit resized/moved selection box submitted by corner gizmos. */
    public static final Identifier SELECTION_BOX =
            Identifier.fromNamespaceAndPath("openworldeditor", "selection_box");
    /** C2S: clears the active selection on the server. */
    public static final Identifier CLEAR_SELECTION =
            Identifier.fromNamespaceAndPath("openworldeditor", "clear_selection");
    /** S2C: the authoritative selection box (or a refusal reason). */
    public static final Identifier SELECTION_STATE =
            Identifier.fromNamespaceAndPath("openworldeditor", "selection_state");

    private EditorProtocol() {
    }
}
