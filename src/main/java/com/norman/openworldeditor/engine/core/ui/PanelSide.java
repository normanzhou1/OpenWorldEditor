package com.norman.openworldeditor.engine.core.ui;

/** Which screen edge the editor panel is docked to. */
public enum PanelSide {

    LEFT,
    RIGHT;

    public PanelSide toggled() {
        return this == LEFT ? RIGHT : LEFT;
    }
}
