package com.norman.client.ui.widget;

import com.norman.client.ui.core.UiCanvas;
import com.norman.client.ui.core.UiCharEvent;
import com.norman.client.ui.core.UiKeyCodes;
import com.norman.client.ui.core.UiKeyEvent;
import com.norman.client.ui.core.UiMouseEvent;
import com.norman.client.ui.core.UiNode;
import com.norman.client.ui.core.UiPlatform;
import com.norman.client.ui.core.UiRect;
import com.norman.client.ui.core.UiRoot;

import java.util.function.Consumer;

/**
 * Pure Java single-line text input with selection, clipboard (Ctrl+A/C/V/X), horizontal scroll,
 * placeholder hint, and IME cursor metrics.
 */
public class UiTextInput extends UiNode {

    private String value = "";
    private String placeholder = "";
    private int maxLength = 256;
    private float textScale = AxiomPalette.SCALE_BODY;

    private int cursorPos = 0;
    private int selectionAnchor = 0;
    private float scrollX = 0.0f;
    private boolean draggingSelection = false;
    private float lastMeasuredCursorX = 0.0f;
    private UiCanvas lastCanvas;

    private Consumer<String> onChanged;
    private Consumer<String> onSubmit;
    private Runnable onFocusLostCallback;

    public UiTextInput() {
        setFocusable(true);
        setHeight(16);
        setBackgroundColor(AxiomPalette.PANEL_DARK);
        setBorderColor(AxiomPalette.BORDER);
    }

    public String text() {
        return value;
    }

    public UiTextInput setText(String text) {
        String next = text == null ? "" : text;
        if (next.length() > maxLength) {
            next = next.substring(0, maxLength);
        }
        if (!this.value.equals(next)) {
            this.value = next;
            this.cursorPos = next.length();
            this.selectionAnchor = this.cursorPos;
            this.scrollX = 0.0f;
        }
        return this;
    }

    public UiTextInput setTextAndNotify(String text) {
        String prev = this.value;
        setText(text);
        if (!prev.equals(this.value) && onChanged != null) {
            onChanged.accept(this.value);
        }
        return this;
    }

    public UiTextInput setPlaceholder(String placeholder) {
        this.placeholder = placeholder == null ? "" : placeholder;
        return this;
    }

    public UiTextInput setMaxLength(int maxLength) {
        this.maxLength = Math.max(1, maxLength);
        if (value.length() > this.maxLength) {
            setText(value.substring(0, this.maxLength));
        }
        return this;
    }

    public UiTextInput setOnChanged(Consumer<String> onChanged) {
        this.onChanged = onChanged;
        return this;
    }

    public UiTextInput setOnSubmit(Consumer<String> onSubmit) {
        this.onSubmit = onSubmit;
        return this;
    }

    public UiTextInput setOnFocusLost(Runnable onFocusLostCallback) {
        this.onFocusLostCallback = onFocusLostCallback;
        return this;
    }

    @Override
    public void onFocusLost() {
        if (onFocusLostCallback != null) {
            onFocusLostCallback.run();
        }
    }

    public int cursorPos() {
        return cursorPos;
    }

    public int selectionStart() {
        return Math.min(cursorPos, selectionAnchor);
    }

    public int selectionEnd() {
        return Math.max(cursorPos, selectionAnchor);
    }

    public boolean hasSelection() {
        return cursorPos != selectionAnchor;
    }

    public String selectedText() {
        return hasSelection() ? value.substring(selectionStart(), selectionEnd()) : "";
    }

    public float cursorScreenX() {
        return lastMeasuredCursorX;
    }

    @Override
    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        this.lastCanvas = canvas;
        UiRect b = bounds();
        boolean focused = isFocused();
        int border = focused ? AxiomPalette.ACCENT : AxiomPalette.BORDER;
        canvas.fillRect(b.x(), b.y(), b.right(), b.bottom(), AxiomPalette.PANEL_DARK);
        canvas.drawOutline(b.x(), b.y(), b.width(), b.height(), border);

        float padX = 4.0f;
        float innerX = b.x() + padX;
        float innerW = Math.max(4.0f, b.width() - padX * 2.0f);
        float textH = canvas.lineHeight() * textScale;
        float textY = b.y() + (b.height() - textH) * 0.5f;

        float cursorOffset = canvas.measureTextWidthScaled(value.substring(0, cursorPos), textScale);
        if (cursorOffset - scrollX > innerW - 2.0f) {
            scrollX = cursorOffset - (innerW - 2.0f);
        } else if (cursorOffset - scrollX < 0.0f) {
            scrollX = cursorOffset;
        }
        scrollX = Math.max(0.0f, scrollX);
        lastMeasuredCursorX = innerX + cursorOffset - scrollX;

        canvas.pushScissor(b.x() + 1.0f, b.y() + 1.0f, Math.max(0.0f, b.width() - 2.0f), Math.max(0.0f, b.height() - 2.0f));
        if (value.isEmpty() && !focused && !placeholder.isEmpty()) {
            canvas.drawTextScaled(placeholder, innerX, textY, textScale, AxiomPalette.TEXT_MUTED, false);
        } else {
            if (focused && hasSelection()) {
                float sx0 = innerX + canvas.measureTextWidthScaled(value.substring(0, selectionStart()), textScale) - scrollX;
                float sx1 = innerX + canvas.measureTextWidthScaled(value.substring(0, selectionEnd()), textScale) - scrollX;
                canvas.fillRect(sx0, textY - 1.0f, sx1, textY + textH + 1.0f, 0xFF2B579A);
            }
            canvas.drawTextScaled(value, innerX - scrollX, textY, textScale, AxiomPalette.TEXT, false);
            if (focused) {
                UiRoot root = findRoot();
                long now = root != null && root.platform() != null ? root.platform().currentTimeMillis() : System.currentTimeMillis();
                if ((now / 500L) % 2L == 0L) {
                    float cx = innerX + cursorOffset - scrollX;
                    canvas.fillRect(cx, textY - 1.0f, cx + 1.0f, textY + textH + 1.0f, 0xFFFFFFFF);
                }
            }
        }
        canvas.popScissor();
    }

    @Override
    public boolean onMouseDown(UiMouseEvent event) {
        if (!isEnabled() || event.button() != UiKeyCodes.MOUSE_LEFT) {
            return false;
        }
        if (event.doubleClick()) {
            selectionAnchor = 0;
            cursorPos = value.length();
            return true;
        }
        int idx = indexAt(event.x());
        cursorPos = idx;
        if (!UiKeyCodes.hasShift(event.modifiers())) {
            selectionAnchor = idx;
        }
        draggingSelection = true;
        return true;
    }

    @Override
    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        if (!draggingSelection) {
            return false;
        }
        cursorPos = indexAt(event.x());
        return true;
    }

    @Override
    public boolean onMouseUp(UiMouseEvent event) {
        if (draggingSelection) {
            draggingSelection = false;
            return true;
        }
        return false;
    }

    @Override
    public boolean onKeyPressed(UiKeyEvent event) {
        if (!isEnabled() || !isFocused()) {
            return false;
        }
        int key = event.keyCode();
        int mods = event.modifiers();
        boolean ctrl = UiKeyCodes.hasControl(mods);
        boolean shift = UiKeyCodes.hasShift(mods);

        if (key == UiKeyCodes.KEY_ESCAPE) {
            UiRoot root = findRoot();
            if (root != null) {
                root.setFocusedNode(null);
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_ENTER || key == UiKeyCodes.KEY_KP_ENTER) {
            if (onSubmit != null) {
                onSubmit.accept(value);
            }
            return true;
        }
        if (ctrl && key == UiKeyCodes.KEY_A) {
            selectionAnchor = 0;
            cursorPos = value.length();
            return true;
        }
        if (ctrl && key == UiKeyCodes.KEY_C) {
            if (hasSelection()) {
                UiPlatform p = platform();
                if (p != null) {
                    p.setClipboard(selectedText());
                }
            }
            return true;
        }
        if (ctrl && key == UiKeyCodes.KEY_X) {
            if (hasSelection()) {
                UiPlatform p = platform();
                if (p != null) {
                    p.setClipboard(selectedText());
                }
                replaceSelection("");
            }
            return true;
        }
        if (ctrl && key == UiKeyCodes.KEY_V) {
            UiPlatform p = platform();
            if (p != null) {
                String clip = sanitize(p.getClipboard());
                if (!clip.isEmpty()) {
                    replaceSelection(clip);
                }
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_BACKSPACE) {
            if (hasSelection()) {
                replaceSelection("");
            } else if (cursorPos > 0) {
                int delStart = Character.isLowSurrogate(value.charAt(cursorPos - 1)) && cursorPos >= 2
                        ? cursorPos - 2 : cursorPos - 1;
                String next = value.substring(0, delStart) + value.substring(cursorPos);
                cursorPos = delStart;
                selectionAnchor = delStart;
                commitValue(next);
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_DELETE) {
            if (hasSelection()) {
                replaceSelection("");
            } else if (cursorPos < value.length()) {
                int delEnd = Character.isHighSurrogate(value.charAt(cursorPos)) && cursorPos + 1 < value.length()
                        ? cursorPos + 2 : cursorPos + 1;
                String next = value.substring(0, cursorPos) + value.substring(delEnd);
                selectionAnchor = cursorPos;
                commitValue(next);
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_LEFT) {
            if (cursorPos > 0) {
                cursorPos--;
            }
            if (!shift) {
                selectionAnchor = cursorPos;
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_RIGHT) {
            if (cursorPos < value.length()) {
                cursorPos++;
            }
            if (!shift) {
                selectionAnchor = cursorPos;
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_HOME) {
            cursorPos = 0;
            if (!shift) {
                selectionAnchor = 0;
            }
            return true;
        }
        if (key == UiKeyCodes.KEY_END) {
            cursorPos = value.length();
            if (!shift) {
                selectionAnchor = cursorPos;
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean onCharTyped(UiCharEvent event) {
        if (!isEnabled() || !isFocused() || !event.isAllowedTextChar()) {
            return false;
        }
        replaceSelection(event.asString());
        return true;
    }

    private void replaceSelection(String insert) {
        int start = selectionStart();
        int end = selectionEnd();
        String head = value.substring(0, start);
        String tail = value.substring(end);
        int room = Math.max(0, maxLength - (head.length() + tail.length()));
        String clipped = insert.length() > room ? insert.substring(0, room) : insert;
        String next = head + clipped + tail;
        cursorPos = start + clipped.length();
        selectionAnchor = cursorPos;
        commitValue(next);
    }

    private void commitValue(String next) {
        if (!this.value.equals(next)) {
            this.value = next;
            if (onChanged != null) {
                onChanged.accept(this.value);
            }
        }
    }

    private int indexAt(float mouseX) {
        float relX = (mouseX - (bounds().x() + 4.0f)) + scrollX;
        if (relX <= 0.0f || value.isEmpty()) {
            return 0;
        }
        if (lastCanvas == null) {
            float approxCharW = 5.4f * textScale;
            return Math.max(0, Math.min(value.length(), Math.round(relX / approxCharW)));
        }
        int bestIdx = 0;
        float bestDist = relX;
        for (int i = 1; i <= value.length(); i++) {
            float w = lastCanvas.measureTextWidthScaled(value.substring(0, i), textScale);
            float dist = Math.abs(w - relX);
            if (dist <= bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        return bestIdx;
    }

    private UiPlatform platform() {
        UiRoot root = findRoot();
        return root == null ? null : root.platform();
    }

    private static String sanitize(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(raw.length());
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c >= 32 && c != 127) {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
