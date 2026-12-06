package com.norman.client.tool;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.viewport.EditorCameraController;
import com.norman.client.viewport.ViewportPicking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import org.lwjgl.glfw.GLFW;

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
        if (client != null && client.getWindow() != null) {
            var window = client.getWindow();
            boolean altDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_ALT)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_ALT);
            if (altDown) {
                BlockPos hit = ViewportPicking.pickBlock(client, mouseX, mouseY, ViewportPicking.REACH_BLOCKS);
                if (hit != null) {
                    ClientTelemetryManager.openOrFocus(client, hit);
                    return true;
                }
            }
        }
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
