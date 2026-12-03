package com.norman.client.tool;

import com.norman.client.viewport.EditorCameraController;
import net.minecraft.client.Minecraft;

/**
 * Default camera navigation tool: left-drag pans the viewport like a canvas.
 */
public final class CameraMoveTool implements EditorTool {

    @Override
    public String id() {
        return "camera_move";
    }

    @Override
    public String titleKey() {
        return "tool.openworldeditor.camera_move.name";
    }

    @Override
    public String statusHintKey() {
        return "status.openworldeditor.tool.camera_move";
    }

    @Override
    public boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        EditorCameraController.beginPan(client, mouseX, mouseY);
        return true;
    }

    @Override
    public boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        if (EditorCameraController.isPanning()) {
            EditorCameraController.pan(client, mouseX, mouseY);
            return true;
        }
        return false;
    }

    @Override
    public boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        EditorCameraController.endPan();
        return true;
    }

    @Override
    public void onDeactivate() {
        EditorCameraController.endPan();
    }
}
