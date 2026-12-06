package com.norman.client.ui.core;

/**
 * Size specification along one axis.
 */
public final class UiSize {

    public enum Mode {
        AUTO,
        FIXED,
        PERCENT,
        FLEX
    }

    private static final UiSize AUTO_INSTANCE = new UiSize(Mode.AUTO, 0.0f);

    private final Mode mode;
    private final float value;

    private UiSize(Mode mode, float value) {
        this.mode = mode;
        this.value = value;
    }

    public static UiSize auto() {
        return AUTO_INSTANCE;
    }

    public static UiSize fixed(float px) {
        return new UiSize(Mode.FIXED, Math.max(0.0f, px));
    }

    public static UiSize percent(float percent) {
        return new UiSize(Mode.PERCENT, Math.max(0.0f, percent));
    }

    public static UiSize flex(float weight) {
        return new UiSize(Mode.FLEX, Math.max(0.0001f, weight));
    }

    public Mode mode() {
        return mode;
    }

    public float value() {
        return value;
    }

    public boolean isAuto() {
        return mode == Mode.AUTO;
    }

    public boolean isFixed() {
        return mode == Mode.FIXED;
    }

    public boolean isPercent() {
        return mode == Mode.PERCENT;
    }

    public boolean isFlex() {
        return mode == Mode.FLEX;
    }
}
