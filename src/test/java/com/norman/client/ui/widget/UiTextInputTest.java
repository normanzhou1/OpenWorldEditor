package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCharEvent;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiKeyEvent;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiRoot;
import com.norman.client.ui.core.UiTestHarness;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UiTextInputTest {

    @Test
    void supportsTypingClipboardSelectionAndBackspace() {
        var platform = new UiTestHarness.StubPlatform();
        var canvas = new UiTestHarness.StubCanvas();
        UiRoot root = new UiRoot(platform);
        UiTextInput input = new UiTextInput();
        input.setWidth(200.0f);
        root.setWorkspaceRoot(input);
        root.resize(200.0f, 40.0f);
        root.ensureLayout(canvas);

        // Click to focus
        assertTrue(root.dispatchMouseDown(new UiMouseEvent(10.0f, 8.0f, UiKeyCodes.MOUSE_LEFT, 0, false)));
        assertTrue(root.isTextInputFocused());

        // Type "压缩机"
        for (int cp : "压缩机".codePoints().toArray()) {
            assertTrue(root.dispatchCharTyped(new UiCharEvent(cp)));
        }
        assertEquals("压缩机", input.text());

        // Ctrl+A then Ctrl+C
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_A, 0, UiKeyCodes.MOD_CONTROL)));
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_C, 0, UiKeyCodes.MOD_CONTROL)));
        assertEquals("压缩机", platform.clipboard);

        // Backspace clears selected text
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_BACKSPACE, 0, 0)));
        assertEquals("", input.text());

        // Ctrl+V pastes it back
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_V, 0, UiKeyCodes.MOD_CONTROL)));
        assertEquals("压缩机", input.text());

        // Esc unfocuses
        assertTrue(root.dispatchKeyPressed(new UiKeyEvent(UiKeyCodes.KEY_ESCAPE, 0, 0)));
        assertFalse(root.isTextInputFocused());
    }
}
