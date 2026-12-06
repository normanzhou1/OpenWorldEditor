package com.norman.client.ui.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

/**
 * Base UI tree node with 2-pass flexbox-like layout, rendering, and event hooks.
 * Strictly pure Java — zero Minecraft/NeoForge/LDLib2 imports.
 */
public class UiNode {

    private UiNode parent;
    private final List<UiNode> children = new ArrayList<>();

    private boolean visible = true;
    private boolean enabled = true;
    private boolean focusable = false;
    private boolean hitTestable = true;
    private int zIndex = 0;

    private UiSize width = UiSize.auto();
    private UiSize height = UiSize.auto();
    private float minWidth = 0.0f;
    private float minHeight = 0.0f;
    private float maxWidth = Float.MAX_VALUE;
    private float maxHeight = Float.MAX_VALUE;

    private UiDirection direction = UiDirection.COLUMN;
    private UiAlign crossAlign = UiAlign.STRETCH;
    private UiAlign mainAlign = UiAlign.START;
    private UiInsets padding = UiInsets.ZERO;
    private float gap = 0.0f;

    private boolean absolute = false;
    private float absX = 0.0f;
    private float absY = 0.0f;

    private int backgroundColor = 0;
    private int borderColor = 0;
    private Supplier<List<String>> tooltipSupplier;

    private float measuredWidth = 0.0f;
    private float measuredHeight = 0.0f;
    private UiRect bounds = UiRect.EMPTY;

    public UiNode parent() {
        return parent;
    }

    public List<UiNode> children() {
        return Collections.unmodifiableList(children);
    }

    public void add(UiNode child) {
        if (child == null || child == this) {
            return;
        }
        if (child.parent != null) {
            child.parent.remove(child);
        }
        child.parent = this;
        children.add(child);
    }

    public void addAll(UiNode... nodes) {
        if (nodes == null) {
            return;
        }
        for (UiNode n : nodes) {
            add(n);
        }
    }

    public void remove(UiNode child) {
        if (child != null && children.remove(child)) {
            child.parent = null;
        }
    }

    public void clearChildren() {
        for (UiNode child : children) {
            child.parent = null;
        }
        children.clear();
    }

    public UiRoot findRoot() {
        UiNode cur = this;
        while (cur.parent != null) {
            cur = cur.parent;
        }
        return cur instanceof UiRoot r ? r : null;
    }

    public boolean isVisible() {
        return visible;
    }

    public UiNode setVisible(boolean visible) {
        this.visible = visible;
        return this;
    }

    public boolean isVisibleInHierarchy() {
        UiNode cur = this;
        while (cur != null) {
            if (!cur.visible) {
                return false;
            }
            cur = cur.parent;
        }
        return true;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public UiNode setEnabled(boolean enabled) {
        this.enabled = enabled;
        return this;
    }

    public boolean isFocusable() {
        return focusable;
    }

    public UiNode setFocusable(boolean focusable) {
        this.focusable = focusable;
        return this;
    }

    public boolean isHitTestable() {
        return hitTestable;
    }

    public UiNode setHitTestable(boolean hitTestable) {
        this.hitTestable = hitTestable;
        return this;
    }

    public int zIndex() {
        return zIndex;
    }

    public UiNode setZIndex(int zIndex) {
        this.zIndex = zIndex;
        return this;
    }

    public UiSize widthSpec() {
        return width;
    }

    public UiNode setWidth(UiSize width) {
        this.width = width == null ? UiSize.auto() : width;
        return this;
    }

    public UiNode setWidth(float px) {
        return setWidth(UiSize.fixed(px));
    }

    public UiNode setWidthPercent(float percent) {
        return setWidth(UiSize.percent(percent));
    }

    public UiNode setWidthFlex(float weight) {
        return setWidth(UiSize.flex(weight));
    }

    public UiSize heightSpec() {
        return height;
    }

    public UiNode setHeight(UiSize height) {
        this.height = height == null ? UiSize.auto() : height;
        return this;
    }

    public UiNode setHeight(float px) {
        return setHeight(UiSize.fixed(px));
    }

    public UiNode setHeightPercent(float percent) {
        return setHeight(UiSize.percent(percent));
    }

    public UiNode setHeightFlex(float weight) {
        return setHeight(UiSize.flex(weight));
    }

    public UiNode setMinWidth(float minWidth) {
        this.minWidth = Math.max(0.0f, minWidth);
        return this;
    }

    public UiNode setMinHeight(float minHeight) {
        this.minHeight = Math.max(0.0f, minHeight);
        return this;
    }

    public UiNode setMaxWidth(float maxWidth) {
        this.maxWidth = maxWidth;
        return this;
    }

    public UiNode setMaxHeight(float maxHeight) {
        this.maxHeight = maxHeight;
        return this;
    }

    public UiDirection direction() {
        return direction;
    }

    public UiNode setDirection(UiDirection direction) {
        this.direction = direction == null ? UiDirection.COLUMN : direction;
        return this;
    }

    public UiAlign crossAlign() {
        return crossAlign;
    }

    public UiNode setCrossAlign(UiAlign crossAlign) {
        this.crossAlign = crossAlign == null ? UiAlign.STRETCH : crossAlign;
        return this;
    }

    public UiAlign mainAlign() {
        return mainAlign;
    }

    public UiNode setMainAlign(UiAlign mainAlign) {
        this.mainAlign = mainAlign == null ? UiAlign.START : mainAlign;
        return this;
    }

    public UiInsets padding() {
        return padding;
    }

    public UiNode setPadding(UiInsets padding) {
        this.padding = padding == null ? UiInsets.ZERO : padding;
        return this;
    }

    public UiNode setPadding(float all) {
        return setPadding(UiInsets.all(all));
    }

    public float gap() {
        return gap;
    }

    public UiNode setGap(float gap) {
        this.gap = Math.max(0.0f, gap);
        return this;
    }

    public boolean isAbsolute() {
        return absolute;
    }

    public UiNode setAbsolute(boolean absolute) {
        this.absolute = absolute;
        return this;
    }

    public float absX() {
        return absX;
    }

    public float absY() {
        return absY;
    }

    public UiNode setAbsolutePos(float x, float y) {
        this.absolute = true;
        this.absX = x;
        this.absY = y;
        return this;
    }

    public int backgroundColor() {
        return backgroundColor;
    }

    public UiNode setBackgroundColor(int argb) {
        this.backgroundColor = argb;
        return this;
    }

    public int borderColor() {
        return borderColor;
    }

    public UiNode setBorderColor(int argb) {
        this.borderColor = argb;
        return this;
    }

    public UiNode setTooltip(String text) {
        if (text == null || text.isEmpty()) {
            this.tooltipSupplier = null;
        } else {
            this.tooltipSupplier = () -> List.of(text);
        }
        return this;
    }

    public UiNode setTooltipSupplier(Supplier<List<String>> tooltipSupplier) {
        this.tooltipSupplier = tooltipSupplier;
        return this;
    }

    public List<String> resolveTooltip() {
        return tooltipSupplier == null ? List.of() : tooltipSupplier.get();
    }

    public float measuredWidth() {
        return measuredWidth;
    }

    public float measuredHeight() {
        return measuredHeight;
    }

    public UiRect bounds() {
        return bounds;
    }

    protected void setMeasuredSize(float w, float h) {
        this.measuredWidth = clampW(w);
        this.measuredHeight = clampH(h);
    }

    protected float clampW(float w) {
        return Math.max(minWidth, Math.min(maxWidth, Math.max(0.0f, w)));
    }

    protected float clampH(float h) {
        return Math.max(minHeight, Math.min(maxHeight, Math.max(0.0f, h)));
    }

    protected float resolveAxisSize(UiSize spec, float avail, float fallbackAuto) {
        return switch (spec.mode()) {
            case FIXED -> spec.value();
            case PERCENT -> avail * (spec.value() / 100.0f);
            case FLEX, AUTO -> fallbackAuto;
        };
    }

    /**
     * Pass 1: measure desired dimensions given available parent content box.
     */
    public void measure(UiCanvas canvas, float availW, float availH) {
        if (!visible) {
            measuredWidth = 0.0f;
            measuredHeight = 0.0f;
            return;
        }
        float ownW = width.isFixed() ? width.value()
                : (width.isPercent() ? availW * (width.value() / 100.0f) : availW);
        float ownH = height.isFixed() ? height.value()
                : (height.isPercent() ? availH * (height.value() / 100.0f) : availH);
        float innerAvailW = Math.max(0.0f, ownW - padding.horizontal());
        float innerAvailH = Math.max(0.0f, ownH - padding.vertical());

        float flowMain = 0.0f;
        float flowCross = 0.0f;
        int flowCount = 0;

        for (UiNode child : children) {
            if (!child.visible) {
                continue;
            }
            if (child.absolute) {
                child.measure(canvas, innerAvailW, innerAvailH);
                continue;
            }
            child.measure(canvas, innerAvailW, innerAvailH);
            flowCount++;
            float cw = child.measuredWidth();
            float ch = child.measuredHeight();
            if (direction == UiDirection.ROW) {
                flowMain += cw;
                flowCross = Math.max(flowCross, ch);
            } else {
                flowMain += ch;
                flowCross = Math.max(flowCross, cw);
            }
        }
        if (flowCount > 1) {
            flowMain += gap * (flowCount - 1);
        }

        float autoW = (direction == UiDirection.ROW ? flowMain : flowCross) + padding.horizontal();
        float autoH = (direction == UiDirection.ROW ? flowCross : flowMain) + padding.vertical();

        float finalW = switch (width.mode()) {
            case FIXED -> width.value();
            case PERCENT -> availW * (width.value() / 100.0f);
            case FLEX -> Math.max(autoW, availW);
            case AUTO -> autoW;
        };
        float finalH = switch (height.mode()) {
            case FIXED -> height.value();
            case PERCENT -> availH * (height.value() / 100.0f);
            case FLEX -> Math.max(autoH, availH);
            case AUTO -> autoH;
        };
        setMeasuredSize(finalW, finalH);
    }

    /**
     * Pass 2: assign final absolute bounds and recursively lay out children.
     */
    public void layout(UiCanvas canvas, float x, float y, float w, float h) {
        float finalW = clampW(w);
        float finalH = clampH(h);
        this.bounds = new UiRect(x, y, finalW, finalH);
        if (!visible) {
            return;
        }
        layoutChildren(canvas);
    }

    protected void layoutChildren(UiCanvas canvas) {
        float innerX = bounds.x() + padding.left();
        float innerY = bounds.y() + padding.top();
        float innerW = Math.max(0.0f, bounds.width() - padding.horizontal());
        float innerH = Math.max(0.0f, bounds.height() - padding.vertical());

        List<UiNode> flow = new ArrayList<>();
        for (UiNode child : children) {
            if (!child.visible) {
                continue;
            }
            if (child.absolute) {
                float cw = child.width.isFixed() ? child.width.value()
                        : (child.width.isPercent() ? bounds.width() * (child.width.value() / 100.0f) : child.measuredWidth());
                float ch = child.height.isFixed() ? child.height.value()
                        : (child.height.isPercent() ? bounds.height() * (child.height.value() / 100.0f) : child.measuredHeight());
                child.layout(canvas, bounds.x() + child.absX, bounds.y() + child.absY, cw, ch);
            } else {
                flow.add(child);
            }
        }
        if (flow.isEmpty()) {
            return;
        }

        boolean isRow = direction == UiDirection.ROW;
        float mainAvail = isRow ? innerW : innerH;
        float crossAvail = isRow ? innerH : innerW;
        float totalGap = gap * Math.max(0, flow.size() - 1);

        float fixedMain = 0.0f;
        float totalFlex = 0.0f;
        float[] childMain = new float[flow.size()];
        for (int i = 0; i < flow.size(); i++) {
            UiNode child = flow.get(i);
            UiSize mainSpec = isRow ? child.width : child.height;
            if (mainSpec.isFlex()) {
                totalFlex += mainSpec.value();
            } else {
                float sz = switch (mainSpec.mode()) {
                    case FIXED -> mainSpec.value();
                    case PERCENT -> mainAvail * (mainSpec.value() / 100.0f);
                    case AUTO -> isRow ? child.measuredWidth() : child.measuredHeight();
                    case FLEX -> 0.0f;
                };
                sz = isRow ? child.clampW(sz) : child.clampH(sz);
                childMain[i] = sz;
                fixedMain += sz;
            }
        }

        float freeMain = Math.max(0.0f, mainAvail - fixedMain - totalGap);
        if (totalFlex > 0.0f) {
            for (int i = 0; i < flow.size(); i++) {
                UiNode child = flow.get(i);
                UiSize mainSpec = isRow ? child.width : child.height;
                if (mainSpec.isFlex()) {
                    float sz = freeMain * (mainSpec.value() / totalFlex);
                    childMain[i] = isRow ? child.clampW(sz) : child.clampH(sz);
                }
            }
        }

        float usedMain = totalGap;
        for (float sz : childMain) {
            usedMain += sz;
        }

        float cursorMain = switch (mainAlign) {
            case CENTER -> Math.max(0.0f, (mainAvail - usedMain) * 0.5f);
            case END -> Math.max(0.0f, mainAvail - usedMain);
            case START, STRETCH -> 0.0f;
        };

        for (int i = 0; i < flow.size(); i++) {
            UiNode child = flow.get(i);
            float mainSz = childMain[i];
            UiSize crossSpec = isRow ? child.height : child.width;
            float crossSz = switch (crossSpec.mode()) {
                case FIXED -> crossSpec.value();
                case PERCENT -> crossAvail * (crossSpec.value() / 100.0f);
                case FLEX -> crossAvail;
                case AUTO -> {
                    float m = isRow ? child.measuredHeight() : child.measuredWidth();
                    yield crossAlign == UiAlign.STRETCH ? crossAvail : m;
                }
            };
            crossSz = isRow ? child.clampH(crossSz) : child.clampW(crossSz);

            float crossOffset = switch (crossAlign) {
                case CENTER -> (crossAvail - crossSz) * 0.5f;
                case END -> crossAvail - crossSz;
                case START, STRETCH -> 0.0f;
            };

            if (isRow) {
                child.layout(canvas, innerX + cursorMain, innerY + crossOffset, mainSz, crossSz);
            } else {
                child.layout(canvas, innerX + crossOffset, innerY + cursorMain, crossSz, mainSz);
            }
            cursorMain += mainSz + gap;
        }
    }

    /**
     * Renders background, border, self content, children (ordered by zIndex), and overlay.
     */
    public void render(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (!visible || bounds.isEmpty()) {
            return;
        }
        if ((backgroundColor & 0xFF000000) != 0) {
            canvas.fillRect(bounds.x(), bounds.y(), bounds.right(), bounds.bottom(), backgroundColor);
        }
        if ((borderColor & 0xFF000000) != 0) {
            canvas.drawOutline(bounds.x(), bounds.y(), bounds.width(), bounds.height(), borderColor);
        }
        renderSelf(canvas, mouseX, mouseY, partialTick);
        renderChildren(canvas, mouseX, mouseY, partialTick);
        renderOverlay(canvas, mouseX, mouseY, partialTick);
    }

    protected void renderSelf(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
    }

    protected void renderChildren(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
        if (children.isEmpty()) {
            return;
        }
        boolean hasNonZeroZ = false;
        for (UiNode child : children) {
            if (child.zIndex != 0) {
                hasNonZeroZ = true;
                break;
            }
        }
        if (!hasNonZeroZ) {
            for (UiNode child : children) {
                child.render(canvas, mouseX, mouseY, partialTick);
            }
            return;
        }
        List<UiNode> sorted = new ArrayList<>(children);
        sorted.sort((a, b) -> Integer.compare(a.zIndex, b.zIndex));
        for (UiNode child : sorted) {
            child.render(canvas, mouseX, mouseY, partialTick);
        }
    }

    protected void renderOverlay(UiCanvas canvas, float mouseX, float mouseY, float partialTick) {
    }

    /**
     * Top-most hit test inside this subtree.
     */
    public UiNode hitTest(float x, float y) {
        if (!visible || !hitTestable || !bounds.contains(x, y)) {
            return null;
        }
        for (int i = children.size() - 1; i >= 0; i--) {
            UiNode child = children.get(i);
            if (child.zIndex == 0) {
                continue;
            }
            // handled in sorted pass below if any zIndex != 0
        }
        List<UiNode> ordered = children;
        for (UiNode c : children) {
            if (c.zIndex != 0) {
                ordered = new ArrayList<>(children);
                ordered.sort((a, b) -> Integer.compare(a.zIndex, b.zIndex));
                break;
            }
        }
        for (int i = ordered.size() - 1; i >= 0; i--) {
            UiNode hit = ordered.get(i).hitTest(x, y);
            if (hit != null) {
                return hit;
            }
        }
        return this;
    }

    public boolean isHovered() {
        UiRoot root = findRoot();
        return root != null && root.hoveredNode() == this;
    }

    public boolean isFocused() {
        UiRoot root = findRoot();
        return root != null && root.focusedNode() == this;
    }

    public void tick() {
        onTick();
        for (int i = 0; i < children.size(); i++) {
            children.get(i).tick();
        }
    }

    public void onTick() {
    }

    public boolean onMouseDown(UiMouseEvent event) {
        return false;
    }

    public boolean onMouseUp(UiMouseEvent event) {
        return false;
    }

    public boolean onMouseDrag(UiMouseEvent event, double dragX, double dragY) {
        return false;
    }

    public void onMouseMove(float mouseX, float mouseY) {
    }

    public boolean onMouseWheel(UiScrollEvent event) {
        return false;
    }

    public boolean onKeyPressed(UiKeyEvent event) {
        return false;
    }

    public boolean onKeyReleased(UiKeyEvent event) {
        return false;
    }

    public boolean onCharTyped(UiCharEvent event) {
        return false;
    }

    public void onFocusGained() {
    }

    public void onFocusLost() {
    }
}
