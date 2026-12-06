package com.norman.client.tool;

import net.minecraft.client.Minecraft;

import java.util.Objects;

/**
 * Registry holding the active client {@link EditorTool}.
 */
public final class EditorTools {

    public static final CameraMoveTool CAMERA_MOVE = new CameraMoveTool();
    public static final BoxSelectTool BOX_SELECT = new BoxSelectTool();
    public static final FoundationTool FOUNDATION = new FoundationTool();
    public static final PlacementTool PLACEMENT = new PlacementTool();
    public static final PipeRouteTool PIPE_ROUTE = new PipeRouteTool();
    public static final InspectSelectTool INSPECT_SELECT = new InspectSelectTool();
    public static final FrustumSelectTool FRUSTUM_SELECT = new FrustumSelectTool();
    public static final MagicSelectTool MAGIC_SELECT = new MagicSelectTool();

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
        if (tool == FOUNDATION) {
            FOUNDATION.ensureDatumInitialized(Minecraft.getInstance());
        } else if (tool == PLACEMENT) {
            PLACEMENT.syncPaletteMultiblock(Minecraft.getInstance());
        }
    }

    /** Deactivates the active tool and resets back to {@link #CAMERA_MOVE}. */
    public static void reset() {
        BOX_SELECT.resetSessionState();
        FOUNDATION.resetSessionState();
        PLACEMENT.resetSessionState();
        PIPE_ROUTE.resetSessionState();
        INSPECT_SELECT.onDeactivate();
        FRUSTUM_SELECT.onDeactivate();
        MAGIC_SELECT.onDeactivate();
        ClientIrregularSelection.clear();
        active.onDeactivate();
        active = CAMERA_MOVE;
    }
}
