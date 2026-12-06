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
    public static final int VERSION = 13;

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
    /** C2S: place an oriented multi-state route (e.g. conveyors with per-cell facing/bend) in one 2PC transaction. */
    public static final Identifier PLACE_ROUTE =
            Identifier.fromNamespaceAndPath("openworldeditor", "place_route");
    /** C2S: place one or more tiled blueprint stamps in a single atomic 2PC transaction. */
    public static final Identifier PLACE_BLUEPRINT_STROKE =
            Identifier.fromNamespaceAndPath("openworldeditor", "place_blueprint_stroke");
    /** S2C: the authoritative selection box (or a refusal reason). */
    public static final Identifier SELECTION_STATE =
            Identifier.fromNamespaceAndPath("openworldeditor", "selection_state");
    /** S2C: server completion/refusal notification for a 2PC fill or replay batch. */
    public static final Identifier BLOCK_EDIT_RESULT =
            Identifier.fromNamespaceAndPath("openworldeditor", "block_edit_result");
    /** S2C: authoritative save-global datum plane height and visibility. */
    public static final Identifier DATUM_STATE =
            Identifier.fromNamespaceAndPath("openworldeditor", "datum_state");
    /** C2S: updates and persists the save-global datum plane height and visibility. */
    public static final Identifier UPDATE_DATUM =
            Identifier.fromNamespaceAndPath("openworldeditor", "update_datum");
    /** C2S: subscribes/unsubscribes a machine position for viewport telemetry. */
    public static final Identifier SUBSCRIBE_TELEMETRY =
            Identifier.fromNamespaceAndPath("openworldeditor", "subscribe_telemetry");
    /** S2C: pushes read-only machine telemetry snapshot to the client viewport window. */
    public static final Identifier MACHINE_TELEMETRY =
            Identifier.fromNamespaceAndPath("openworldeditor", "machine_telemetry");
    /** C2S: temporarily anchors the player near a remote machine and opens its native GUI. */
    public static final Identifier OPEN_MACHINE_GUI =
            Identifier.fromNamespaceAndPath("openworldeditor", "open_machine_gui");
    /** C2S: restores the player's anchored position after closing the native machine GUI. */
    public static final Identifier RESUME_EDITOR_AFTER_GUI =
            Identifier.fromNamespaceAndPath("openworldeditor", "resume_editor_after_gui");
    /** C2S: creative big-backpack / inventory manipulation inside the editor. */
    public static final Identifier EDITOR_INVENTORY_ACTION =
            Identifier.fromNamespaceAndPath("openworldeditor", "editor_inventory_action");

    private EditorProtocol() {
    }
}
