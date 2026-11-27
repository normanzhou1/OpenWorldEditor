package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import net.minecraft.network.chat.Component;

/**
 * Flat, dark palette and small factories shared by the editor's panels.
 *
 * <p>The editor chrome follows Axiom's full-screen layout: near-black flat panels with 1 px lighter
 * borders, lighter header strips with collapse arrows, and small muted text. LDLib2's default theme
 * is rounder and green-tabbed, so the few pieces the editor builds itself opt out of it here.
 */
public final class AxiomTheme {

    public static final int BG_TOP = 0xFF1A1A1A;
    public static final int BORDER = 0xFF3C3C3C;
    public static final int HEADER = 0xFF2B2B2B;
    public static final int PANEL = 0xFF1E1E1E;
    public static final int PANEL_DARK = 0xFF161616;
    public static final int CELL = 0xFF242424;
    public static final int TEXT = 0xFFE8E8E8;
    public static final int TEXT_MUTED = 0xFF9C9C9C;
    public static final int ACCENT = 0xFF5B8FCC;

    private AxiomTheme() {
    }

    /** A flat fill usable as a UI element background. */
    public static IGuiTexture fill(int color) {
        return new ColorRectTexture(color);
    }

    /** A single-line label in the editor's text colour. */
    public static Label label(Component text, int color, float fontSize) {
        var label = new Label();
        label.setText(text);
        label.textStyle(style -> style
                .textColor(color)
                .fontSize(fontSize)
                .textShadow(false));
        label.layout(layout -> layout.height(9));
        return label;
    }

    /** A left-aligned muted caption. */
    public static Label caption(String text) {
        return label(Component.literal(text), TEXT_MUTED, 8.0f);
    }

    /** A panel body: full width, dark, with inner padding. */
    public static UIElement body() {
        var body = new UIElement();
        body.layout(layout -> layout
                .widthPercent(100)
                .flexDirection(dev.vfyjxf.taffy.style.FlexDirection.COLUMN)
                .paddingAll(4)
                .gapAll(2));
        body.style(style -> style.backgroundTexture(fill(PANEL)));
        return body;
    }

    /** A full-width section title row, with the collapse arrow at its left like Axiom. */
    public static Label title(Component text) {
        var label = label(text, TEXT, 9.0f);
        label.textStyle(style -> style
                .textAlignHorizontal(Horizontal.LEFT)
                .textAlignVertical(Vertical.CENTER));
        label.layout(layout -> layout.flex(1).heightPercent(100));
        return label;
    }
}
