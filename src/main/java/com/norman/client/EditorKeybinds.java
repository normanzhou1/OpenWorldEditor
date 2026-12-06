package com.norman.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.norman.client.history.ClientHistoryManager;
import com.norman.client.ui.mc26.EditorSession;
import com.norman.client.tool.BoxSelectTool;
import com.norman.client.tool.ClientBlockPalette;
import com.norman.client.tool.ClientBlueprintPreview;
import com.norman.client.tool.ClientIrregularSelection;
import com.norman.client.tool.EditorTools;
import com.norman.client.viewport.EditorViewport;
import com.norman.openworldeditor.network.protocol.ClientSelectionState;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/**
 * Physical-key polling for the editor.
 *
 * <p>Right shift opens and closes the editor, like Axiom. It is read from the keyboard rather than
 * through a {@code KeyMapping} on purpose: the editor is itself a screen, and Minecraft stops feeding
 * key presses into key mappings while a screen is open, so the same key could open the editor but
 * never close it again. Physical state is available whether a screen is open or not, and edge
 * detection here gives the same one-shot behaviour a mapping would.
 *
 * <p>P still cycles the viewport frame-fitting mode while the editor is open (a development knob for
 * the presentation recipe, see ADR-0007). Number keys {@code 1}/{@code 2} switch tools when no text
 * field has focus.
 */
public final class EditorKeybinds {

    private static boolean editorKeyWasDown;
    private static boolean frameModeWasDown;
    private static boolean tool1WasDown;
    private static boolean tool2WasDown;
    private static boolean tool3WasDown;
    private static boolean tool4WasDown;
    private static boolean tool5WasDown;
    private static boolean tool6WasDown;
    private static boolean tool7WasDown;
    private static boolean tool8WasDown;
    private static boolean datumUpWasDown;
    private static boolean datumDownWasDown;
    private static boolean airToggleWasDown;
    private static boolean lockSelectionWasDown;
    private static boolean clearSelectionWasDown;
    private static boolean escapeWasDown;
    private static boolean eyedropperWasDown;
    private static boolean fillWasDown;
    private static boolean undoWasDown;
    private static boolean redoWasDown;
    private static boolean copyWasDown;
    private static boolean cutWasDown;
    private static boolean pasteWasDown;
    private static boolean moveWasDown;
    private static boolean rotateWasDown;
    private static boolean pipeSwapFirstWasDown;
    private static boolean pipeSwapSecondWasDown;
    private static boolean mirrorWasDown;
    private static boolean nudgeNegXWasDown;
    private static boolean nudgePosXWasDown;
    private static boolean nudgeNegZWasDown;
    private static boolean nudgePosZWasDown;
    private static boolean nudgeUpWasDown;
    private static boolean nudgeDownWasDown;

    private EditorKeybinds() {
    }

    /** Drains edge-triggered keys; call once per client tick. */
    public static void poll(Minecraft client) {
        pollEditorKey(client);
        pollFrameMode(client);
        pollToolHotkeys(client);
        pollToolActions(client);
        pollSelectionHotkeys(client);
        pollEditAndHistoryHotkeys(client);
    }

    private static void pollEditorKey(Minecraft client) {
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_RIGHT_SHIFT);
        boolean pressed = down && !editorKeyWasDown;
        editorKeyWasDown = down;
        if (pressed) {
            EditorSession.toggle(client);
        }
    }

    private static void pollFrameMode(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || !EmbeddedMachineGuiHost.allowsEditorHotkeys(client)) {
            frameModeWasDown = false;
            return;
        }
        boolean down = InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_P);
        if (down && !frameModeWasDown) {
            EditorViewport.cycleFrameMode();
        }
        frameModeWasDown = down;
    }

    private static void pollToolHotkeys(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || EditorSession.isModalDialogOpen()
                || !EmbeddedMachineGuiHost.allowsEditorHotkeys(client)) {
            tool1WasDown = false;
            tool2WasDown = false;
            tool3WasDown = false;
            tool4WasDown = false;
            tool5WasDown = false;
            tool6WasDown = false;
            tool7WasDown = false;
            tool8WasDown = false;
            return;
        }
        var window = client.getWindow();
        boolean down1 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_1);
        if (down1 && !tool1WasDown) {
            EditorTools.select(EditorTools.CAMERA_MOVE);
        }
        tool1WasDown = down1;

        boolean down2 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_2);
        if (down2 && !tool2WasDown) {
            EditorTools.select(EditorTools.BOX_SELECT);
        }
        tool2WasDown = down2;

        boolean down3 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_3);
        if (down3 && !tool3WasDown) {
            EditorTools.select(EditorTools.FOUNDATION);
        }
        tool3WasDown = down3;

        boolean down4 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_4);
        if (down4 && !tool4WasDown) {
            EditorTools.select(EditorTools.PLACEMENT);
        }
        tool4WasDown = down4;

        boolean down5 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_5);
        if (down5 && !tool5WasDown) {
            EditorTools.select(EditorTools.PIPE_ROUTE);
        }
        tool5WasDown = down5;

        boolean down6 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_6);
        if (down6 && !tool6WasDown) {
            EditorTools.select(EditorTools.INSPECT_SELECT);
        }
        tool6WasDown = down6;

        boolean down7 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_7);
        if (down7 && !tool7WasDown) {
            EditorTools.select(EditorTools.FRUSTUM_SELECT);
        }
        tool7WasDown = down7;

        boolean down8 = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_8);
        if (down8 && !tool8WasDown) {
            EditorTools.select(EditorTools.MAGIC_SELECT);
        }
        tool8WasDown = down8;
    }

    private static void pollToolActions(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || EditorSession.isModalDialogOpen()
                || !EmbeddedMachineGuiHost.allowsEditorHotkeys(client)) {
            airToggleWasDown = false;
            datumUpWasDown = false;
            datumDownWasDown = false;
            return;
        }
        var window = client.getWindow();
        if (ClientBlueprintPreview.isCoarseStage()) {
            boolean downX = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_X);
            if (downX && !airToggleWasDown) {
                ClientBlueprintPreview.toggleCoarseAirMode();
            }
            airToggleWasDown = downX;
        } else if (EditorTools.active() == EditorTools.PLACEMENT) {
            boolean downX = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_X);
            if (downX && !airToggleWasDown) {
                EditorTools.PLACEMENT.toggleAirTargetMode();
            }
            airToggleWasDown = downX;
        } else if (EditorTools.active() == EditorTools.PIPE_ROUTE) {
            boolean downX = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_X);
            if (downX && !airToggleWasDown) {
                EditorTools.PIPE_ROUTE.toggleAirTargetMode();
            }
            airToggleWasDown = downX;
        } else if (EditorTools.active() == EditorTools.BOX_SELECT
                && !EditorTools.BOX_SELECT.hasCompletedSelection()) {
            boolean downX = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_X);
            if (downX && !airToggleWasDown) {
                EditorTools.BOX_SELECT.toggleAirTargetMode();
            }
            airToggleWasDown = downX;
        } else {
            airToggleWasDown = false;
        }

        if (EditorTools.active() == EditorTools.FOUNDATION) {
            boolean downUp = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_PAGE_UP)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_BRACKET);
            if (downUp && !datumUpWasDown) {
                EditorTools.FOUNDATION.nudgeDatumY(client, 1);
            }
            datumUpWasDown = downUp;

            boolean downDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_PAGE_DOWN)
                    || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_BRACKET);
            if (downDown && !datumDownWasDown) {
                EditorTools.FOUNDATION.nudgeDatumY(client, -1);
            }
            datumDownWasDown = downDown;
        } else {
            datumUpWasDown = false;
            datumDownWasDown = false;
        }
    }

    private static void pollSelectionHotkeys(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || EditorSession.isModalDialogOpen()
                || !EmbeddedMachineGuiHost.allowsEditorHotkeys(client)) {
            lockSelectionWasDown = false;
            clearSelectionWasDown = false;
            escapeWasDown = false;
            return;
        }
        var window = client.getWindow();
        if (EmbeddedMachineGuiHost.isHostingActive()) {
            escapeWasDown = false;
        } else {
            boolean downEsc = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_ESCAPE);
            if (downEsc && !escapeWasDown) {
                if (ClientBlockPalette.isEyedropperArmed()) {
                    ClientBlockPalette.disarmEyedropper();
                } else if (EditorTools.active() == EditorTools.FOUNDATION
                        && EditorTools.FOUNDATION.isPickingDatumY()) {
                    EditorTools.FOUNDATION.togglePickingDatumY();
                } else if (ClientBlueprintPreview.isPreviewActive()) {
                    ClientBlueprintPreview.cancel();
                } else if (EditorTools.active() == EditorTools.PLACEMENT
                        && (EditorTools.PLACEMENT.isStroking() || EditorTools.PLACEMENT.isEraseStroking())) {
                    EditorTools.PLACEMENT.cancelStroke();
                } else if (EditorTools.active() == EditorTools.PIPE_ROUTE && EditorTools.PIPE_ROUTE.hasActiveChain()) {
                    EditorTools.PIPE_ROUTE.endChain();
                } else if (EditorTools.active() == EditorTools.FRUSTUM_SELECT
                        && EditorTools.FRUSTUM_SELECT.isDraggingBox()) {
                    EditorTools.FRUSTUM_SELECT.cancelDrag();
                } else if (ClientIrregularSelection.isPresent()) {
                    ClientIrregularSelection.clear();
                } else {
                    boolean hasAnySelection = EditorTools.BOX_SELECT.liveDisplayBox() != null
                            || EditorTools.BOX_SELECT.isAwaitingSecondCorner()
                            || ClientSelectionState.current().present()
                            || !ClientSelectionState.current().note().isEmpty();
                    if (hasAnySelection) {
                        EditorTools.BOX_SELECT.clearSelection();
                    }
                }
            }
            escapeWasDown = downEsc;
        }

        boolean downEnter = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_ENTER)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_KP_ENTER);
        if (downEnter && !lockSelectionWasDown) {
            if (ClientBlueprintPreview.isPreviewActive()) {
                ClientBlueprintPreview.confirm(client, false, false);
            } else {
                EditorTools.BOX_SELECT.toggleSelectionLock();
            }
        }
        lockSelectionWasDown = downEnter;

        boolean downClear = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_DELETE);
        if (downClear && !clearSelectionWasDown) {
            if (ClientBlueprintPreview.isPreviewActive()) {
                ClientBlueprintPreview.cancel();
            } else {
                ClientBlockPalette.requestClearSelection(client);
            }
        }
        clearSelectionWasDown = downClear;
    }

    private static void pollEditAndHistoryHotkeys(Minecraft client) {
        if (!EditorViewport.isActive()
                || EditorSession.isTextInputFocused()
                || EditorSession.isModalDialogOpen()
                || !EmbeddedMachineGuiHost.allowsEditorHotkeys(client)) {
            eyedropperWasDown = false;
            fillWasDown = false;
            undoWasDown = false;
            redoWasDown = false;
            copyWasDown = false;
            cutWasDown = false;
            pasteWasDown = false;
            moveWasDown = false;
            resetPreviewTransformKeyState();
            return;
        }
        var window = client.getWindow();
        boolean ctrlDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_CONTROL)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_CONTROL);
        boolean shiftDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT_SHIFT);

        boolean downQ = !ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_Q);
        if (downQ && !eyedropperWasDown) {
            double mx = client.mouseHandler.getScaledXPos(window);
            double my = client.mouseHandler.getScaledYPos(window);
            ClientBlockPalette.pickFromWorld(client, mx, my);
        }
        eyedropperWasDown = downQ;

        boolean downFill = ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_F);
        if (downFill && !fillWasDown) {
            ClientBlockPalette.requestFillSelection(client);
        }
        fillWasDown = downFill;

        boolean downUndo = ctrlDown && !shiftDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_Z);
        if (downUndo && !undoWasDown) {
            ClientHistoryManager.undo(client);
        }
        undoWasDown = downUndo;

        boolean downRedo = ctrlDown && (InputConstants.isKeyDown(window, GLFW.GLFW_KEY_Y)
                || (shiftDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_Z)));
        if (downRedo && !redoWasDown) {
            ClientHistoryManager.redo(client);
        }
        redoWasDown = downRedo;

        boolean downCopy = ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_C);
        if (downCopy && !copyWasDown) {
            ClientBlueprintPreview.requestCopy(client);
        }
        copyWasDown = downCopy;

        boolean downCut = ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_X);
        if (downCut && !cutWasDown) {
            ClientBlueprintPreview.requestCut(client);
        }
        cutWasDown = downCut;

        boolean downMove = ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_M);
        if (downMove && !moveWasDown) {
            ClientBlueprintPreview.requestMove(client);
        }
        moveWasDown = downMove;

        boolean downPaste = ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_V);
        if (downPaste && !pasteWasDown) {
            ClientBlueprintPreview.enterPastePreview(client);
        }
        pasteWasDown = downPaste;

        boolean previewActive = ClientBlueprintPreview.isPreviewActive();
        boolean fineTuneActive = ClientBlueprintPreview.isFineTuneStage();
        boolean placementToolActive = !previewActive && EditorTools.active() == EditorTools.PLACEMENT;
        boolean pipeToolActive = !previewActive && EditorTools.active() == EditorTools.PIPE_ROUTE;
        boolean selectionCenterActive = !previewActive
                && EditorTools.active() == EditorTools.BOX_SELECT
                && EditorTools.BOX_SELECT.activeHandle() == BoxSelectTool.ActiveHandle.CENTER
                && EditorTools.BOX_SELECT.hasCompletedSelection()
                && !EditorTools.BOX_SELECT.isSelectionLocked();

        if (!previewActive && !selectionCenterActive && !placementToolActive && !pipeToolActive) {
            resetPreviewTransformKeyState();
            return;
        }

        boolean downR = !ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_R);
        if (downR && !rotateWasDown) {
            if (previewActive) {
                if (shiftDown) {
                    ClientBlueprintPreview.rotateCcw90();
                } else {
                    ClientBlueprintPreview.rotateCw90();
                }
            } else if (placementToolActive) {
                if (shiftDown) {
                    EditorTools.PLACEMENT.rotateCcw90();
                } else {
                    EditorTools.PLACEMENT.rotateCw90();
                }
            } else if (pipeToolActive) {
                EditorTools.PIPE_ROUTE.cycleBendOrder();
            } else {
                EditorTools.BOX_SELECT.rotateSelectionBox90(client);
            }
        }
        rotateWasDown = downR;

        boolean downF = !ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_F);
        if (downF && !mirrorWasDown) {
            if (previewActive) {
                if (shiftDown) {
                    ClientBlueprintPreview.mirrorZ();
                } else {
                    ClientBlueprintPreview.mirrorX();
                }
            } else if (placementToolActive) {
                if (shiftDown) {
                    EditorTools.PLACEMENT.mirrorZ();
                } else {
                    EditorTools.PLACEMENT.mirrorX();
                }
            } else if (selectionCenterActive) {
                ClientBlueprintPreview.requestMoveWithTransform(
                        client,
                        shiftDown
                                ? ClientBlueprintPreview.PostCaptureAction.MIRROR_Z
                                : ClientBlueprintPreview.PostCaptureAction.MIRROR_X);
            }
        }
        mirrorWasDown = downF;

        boolean downSwapFirst = pipeToolActive && !ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_G);
        if (downSwapFirst && !pipeSwapFirstWasDown) {
            EditorTools.PIPE_ROUTE.swapFirstPriority();
        }
        pipeSwapFirstWasDown = downSwapFirst;

        boolean downSwapSecond = pipeToolActive && ctrlDown && InputConstants.isKeyDown(window, GLFW.GLFW_KEY_G);
        if (downSwapSecond && !pipeSwapSecondWasDown) {
            EditorTools.PIPE_ROUTE.swapSecondPriority();
        }
        pipeSwapSecondWasDown = downSwapSecond;

        if (!fineTuneActive) {
            nudgeNegXWasDown = false;
            nudgePosXWasDown = false;
            nudgeNegZWasDown = false;
            nudgePosZWasDown = false;
            nudgeUpWasDown = false;
            nudgeDownWasDown = false;
            return;
        }

        int step = shiftDown ? 4 : 1;
        boolean dLeft = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_LEFT);
        if (dLeft && !nudgeNegXWasDown) ClientBlueprintPreview.nudge(-step, 0, 0);
        nudgeNegXWasDown = dLeft;

        boolean dRight = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_RIGHT);
        if (dRight && !nudgePosXWasDown) ClientBlueprintPreview.nudge(step, 0, 0);
        nudgePosXWasDown = dRight;

        boolean dUp = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_UP);
        if (dUp && !nudgeNegZWasDown) ClientBlueprintPreview.nudge(0, 0, -step);
        nudgeNegZWasDown = dUp;

        boolean dDown = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_DOWN);
        if (dDown && !nudgePosZWasDown) ClientBlueprintPreview.nudge(0, 0, step);
        nudgePosZWasDown = dDown;

        boolean dPgUp = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_PAGE_UP);
        if (dPgUp && !nudgeUpWasDown) ClientBlueprintPreview.nudge(0, step, 0);
        nudgeUpWasDown = dPgUp;

        boolean dPgDn = InputConstants.isKeyDown(window, GLFW.GLFW_KEY_PAGE_DOWN);
        if (dPgDn && !nudgeDownWasDown) ClientBlueprintPreview.nudge(0, -step, 0);
        nudgeDownWasDown = dPgDn;
    }

    private static void resetPreviewTransformKeyState() {
        rotateWasDown = false;
        pipeSwapFirstWasDown = false;
        pipeSwapSecondWasDown = false;
        mirrorWasDown = false;
        nudgeNegXWasDown = false;
        nudgePosXWasDown = false;
        nudgeNegZWasDown = false;
        nudgePosZWasDown = false;
        nudgeUpWasDown = false;
        nudgeDownWasDown = false;
    }
}
