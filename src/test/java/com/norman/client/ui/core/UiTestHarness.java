package com.norman.client.ui.core;

import java.util.ArrayList;
import java.util.List;

/**
 * Pure Java test doubles for {@link UiCanvas} and {@link UiPlatform}.
 */
public final class UiTestHarness {

    private UiTestHarness() {
    }

    public static final class StubPlatform implements UiPlatform {
        public String clipboard = "";
        public boolean leftMouseDown = false;
        public long timeMillis = 0L;

        @Override
        public String getClipboard() {
            return clipboard;
        }

        @Override
        public void setClipboard(String text) {
            clipboard = text == null ? "" : text;
        }

        @Override
        public boolean isLeftMouseDown() {
            return leftMouseDown;
        }

        @Override
        public String translate(String key) {
            return key;
        }

        @Override
        public long currentTimeMillis() {
            return timeMillis;
        }
    }

    public static final class StubCanvas implements UiCanvas {
        public final List<String> lastTooltip = new ArrayList<>();

        @Override
        public void fillRect(float x0, float y0, float x1, float y1, int argb) {
        }

        @Override
        public void drawOutline(float x, float y, float w, float h, int argb) {
        }

        @Override
        public void fillQuad(float x0, float y0, float x1, float y1, float x2, float y2, float x3, float y3, int argb) {
        }

        @Override
        public void drawText(String text, float x, float y, int argb, boolean shadow) {
        }

        @Override
        public void drawTextScaled(String text, float x, float y, float scale, int argb, boolean shadow) {
        }

        @Override
        public void drawTextRotated(String text, float cx, float cy, float radians, int argb, boolean shadow) {
        }

        @Override
        public float measureTextWidth(String text) {
            return text == null ? 0.0f : text.length() * 6.0f;
        }

        @Override
        public float lineHeight() {
            return 9.0f;
        }

        @Override
        public List<String> wrapText(String text, float maxWidth) {
            if (text == null || text.isEmpty()) {
                return List.of();
            }
            int charsPerLine = Math.max(1, (int) (maxWidth / 6.0f));
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < text.length(); i += charsPerLine) {
                lines.add(text.substring(i, Math.min(text.length(), i + charsPerLine)));
            }
            return lines;
        }

        @Override
        public void pushScissor(float x, float y, float w, float h) {
        }

        @Override
        public void popScissor() {
        }

        @Override
        public void drawItemIcon(Object itemPayload, float x, float y, float size) {
        }

        @Override
        public void setTooltip(List<String> lines, float mouseX, float mouseY) {
            lastTooltip.clear();
            if (lines != null) {
                lastTooltip.addAll(lines);
            }
        }

        @Override
        public void drawViewport(float x, float y, float w, float h) {
        }
    }
}
