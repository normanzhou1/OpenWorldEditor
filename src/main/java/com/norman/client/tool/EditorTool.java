package com.norman.client.tool;

import net.minecraft.client.Minecraft;

/**
 * Routes left-button viewport interactions (and optional hover updates) according to the active tool.
 *
 * <p>Middle-drag look, right-drag trackball orbit, wheel dolly and WASD movement remain universal so
 * camera navigation works seamlessly under any tool.
 */
public interface EditorTool {

    /** Stable identifier for this tool. */
    String id();

    /** Translation key for the tool's short display name. */
    String titleKey();

    /** Translation key for the bottom status bar hint while this tool is active. */
    String statusHintKey();

    /** Handles left mouse press inside the viewport. Return {@code true} if consumed. */
    default boolean onLeftDown(Minecraft client, double mouseX, double mouseY) {
        return false;
    }

    /** Handles right mouse press inside the viewport. Return {@code true} if consumed. */
    default boolean onRightDown(Minecraft client, double mouseX, double mouseY) {
        return false;
    }

    /** Handles pointer motion inside the viewport. Return {@code true} to consume propagation. */
    default boolean onMouseMove(Minecraft client, double mouseX, double mouseY) {
        return false;
    }

    /** Handles pointer release inside the viewport. Return {@code true} if consumed. */
    default boolean onLeftUp(Minecraft client, double mouseX, double mouseY) {
        return false;
    }

    /** Handles right mouse release inside the viewport. Return {@code true} if consumed. */
    default boolean onRightUp(Minecraft client, double mouseX, double mouseY) {
        return false;
    }

    /** Handles wheel scrolling inside the viewport. Return {@code true} to consume default dolly. */
    default boolean onMouseWheel(Minecraft client, double mouseX, double mouseY, double deltaY) {
        return false;
    }

    /**
     * Per-render-frame pointer update so ongoing tool drags (such as corner gizmos) and floating
     * block targeting stay synchronized across panel boundaries and physical button releases.
     */
    default void onFrameUpdate(Minecraft client, double mouseX, double mouseY, boolean leftButtonDown) {
    }

    /** Resets transient tool state when switching tools or closing the editor. */
    default void onDeactivate() {
    }
}
