package com.norman.client.ldlib;

import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.View;

/**
 * A minimal LDLib2 editor: the default dock layout plus one center view that hosts the world
 * viewport. This is the smallest shape the real editor will have — the point of the spike is that
 * all the surrounding chrome (docking, tabs, inspector, history, resource view, menus) comes from
 * LDLib2 instead of being hand-drawn.
 */
public class ViewportEditor extends Editor {

    public ViewportEditor() {
        super();
        var view = new View("Viewport");
        // A floating window would move the view into another ModularUI; keep it docked for now.
        view.setFloatable(false);
        view.addChildren(new ViewportElement());
        centerWindow.getLeftTop().addView(view);
    }

    @Override
    protected Editor createNewEditorInstance() {
        return new ViewportEditor();
    }
}
