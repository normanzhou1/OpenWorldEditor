package com.norman.client.ldlib.ui;

import com.lowdragmc.lowdraglib2.editor.ui.Editor;
import com.lowdragmc.lowdraglib2.editor.ui.menu.MenuTab;
import com.lowdragmc.lowdraglib2.gui.util.TreeBuilder;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;

/**
 * A top-bar menu whose entries are supplied by the editor, so the menu bar can be built with real
 * actions instead of LDLib2's default project/file menus (which do not exist yet in this editor).
 */
public class SimpleMenuTab extends MenuTab {

    private final Component name;
    private final Consumer<TreeBuilder.Menu> menuBuilder;

    public SimpleMenuTab(Editor editor, Component name, Consumer<TreeBuilder.Menu> menuBuilder) {
        super(editor);
        this.name = name;
        this.menuBuilder = menuBuilder;
    }

    @Override
    protected TreeBuilder.Menu createDefaultMenu() {
        var menu = TreeBuilder.Menu.start();
        menuBuilder.accept(menu);
        return menu;
    }

    @Override
    protected Component getComponent() {
        return name;
    }
}
