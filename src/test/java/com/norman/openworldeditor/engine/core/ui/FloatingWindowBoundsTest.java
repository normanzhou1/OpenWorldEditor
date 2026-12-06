package com.norman.openworldeditor.engine.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FloatingWindowBoundsTest {

    @Test
    void defaultDockedPosFitsInsideViewportRightAndClampsSmallScreens() {
        int[] docked = FloatingWindowBounds.defaultDockedPos(960, 540, 820, 176, 166);
        assertEquals(820 - 176 - 12, docked[0]);
        assertEquals((540 - 166) / 2, docked[1]);

        int[] tiny = FloatingWindowBounds.defaultDockedPos(220, 220, 220, 176, 166);
        assertTrue(tiny[0] >= FloatingWindowBounds.FRAME_PADDING + 4);
        assertTrue(tiny[1] >= FloatingWindowBounds.TITLE_BAR_HEIGHT + 4);
    }

    @Test
    void hitTestsIdentifyFrameTitleBarCloseAndResetButtons() {
        int left = 500;
        int top = 120;
        int imgW = 176;
        int imgH = 166;

        assertTrue(FloatingWindowBounds.isInFrame(left + 10, top + 10, left, top, imgW, imgH));
        assertTrue(FloatingWindowBounds.isInTitleBar(left + 20, top - 8, left, top, imgW));
        assertFalse(FloatingWindowBounds.isInTitleBar(left + 20, top + 2, left, top, imgW));
        assertFalse(FloatingWindowBounds.isInFrame(left - 20, top + 10, left, top, imgW, imgH));

        int closeX = left + imgW + FloatingWindowBounds.FRAME_PADDING - 6;
        int btnY = top - 8;
        assertTrue(FloatingWindowBounds.isInCloseButton(closeX, btnY, left, top, imgW));
        assertFalse(FloatingWindowBounds.isInResetButton(closeX, btnY, left, top, imgW));

        int resetX = left + imgW + FloatingWindowBounds.FRAME_PADDING - 2 - FloatingWindowBounds.CLOSE_BTN_WIDTH - 10;
        assertTrue(FloatingWindowBounds.isInResetButton(resetX, btnY, left, top, imgW));
        assertFalse(FloatingWindowBounds.isInCloseButton(resetX, btnY, left, top, imgW));
    }
}
