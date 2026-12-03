package com.norman.client.tool;

import java.util.Objects;

/**
 * Registry holding the active client {@link EditorTool}.
 */
public final class EditorTools {

    public static final CameraMoveTool CAMERA_MOVE = new CameraMoveTool();
    public static final BoxSelectTool BOX_SELECT = new BoxSelectTool();

    private static EditorTool active = CAMERA_MOVE;

    private EditorTools() {
    }

    /** Currently selected editor tool. */
    public static EditorTool active() {
        return active;
    }

    /** Switches to {@code tool}, deactivating the previous one when changing tools. */
    public static void select(EditorTool tool) {
        Objects.requireNonNull(tool, "tool");
        if (active == tool) {
            return;
        }
        active.onDeactivate();
        active = tool;
    }

    /** Deactivates the active tool and resets back to {@link #CAMERA_MOVE}. */
    public static void reset() {
        BOX_SELECT.resetSessionState();
        active.onDeactivate();
        active = CAMERA_MOVE;
    }
}
