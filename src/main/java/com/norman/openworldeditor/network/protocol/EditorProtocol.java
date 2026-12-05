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
    public static final int VERSION = 10;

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
    /** C2S: fill the active selection with the chosen block state. */
    public static final Identifier FILL_SELECTION =
            Identifier.fromNamespaceAndPath("openworldeditor", "fill_selection");
    /** C2S: planarize terrain inside a region to a datum elevation with foundation infill. */
    public static final Identifier PLANARIZE =
            Identifier.fromNamespaceAndPath("openworldeditor", "planarize");
    /** C2S: replay one or more block transactions in undo or redo direction. */
    public static final Identifier HISTORY_REPLAY =
            Identifier.fromNamespaceAndPath("openworldeditor", "history_replay");
    /** C2S: capture active selection into the server clipboard (copy / cut / move). */
    public static final Identifier CLIPBOARD_CAPTURE =
            Identifier.fromNamespaceAndPath("openworldeditor", "clipboard_capture");
    /** S2C: chunked serialized {@code .indbp} clipboard sync back to the client preview. */
    public static final Identifier CLIPBOARD_SYNC =
            Identifier.fromNamespaceAndPath("openworldeditor", "clipboard_sync");
    /** C2S: commit a transformed paste or atomic move from the active server clipboard. */
    public static final Identifier PASTE_CLIPBOARD =
            Identifier.fromNamespaceAndPath("openworldeditor", "paste_clipboard");
    /** C2S: upload chunked serialized {@code .indbp} blueprint bytes to become active clipboard. */
    public static final Identifier UPLOAD_BLUEPRINT =
            Identifier.fromNamespaceAndPath("openworldeditor", "upload_blueprint");
    /** C2S: place a sparse list of blocks (placement brush or pipe route segment) as one 2PC transaction. */
    public static final Identifier PLACE_BLOCKS =
            Identifier.fromNamespaceAndPath("openworldeditor", "place_blocks");
    /** C2S: place one or more tiled blueprint stamps in a single atomic 2PC transaction. */
    public static final Identifier PLACE_BLUEPRINT_STROKE =
            Identifier.fromNamespaceAndPath("openworldeditor", "place_blueprint_stroke");
    /** S2C: the authoritative selection box (or a refusal reason). */
    public static final Identifier SELECTION_STATE =
            Identifier.fromNamespaceAndPath("openworldeditor", "selection_state");
    /** S2C: server completion/refusal notification for a 2PC fill or replay batch. */
    public static final Identifier BLOCK_EDIT_RESULT =
            Identifier.fromNamespaceAndPath("openworldeditor", "block_edit_result");

    private EditorProtocol() {
    }
}
