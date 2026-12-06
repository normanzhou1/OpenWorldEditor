package com.norman.client.ui.editor;

import com.norman.client.tool.ClientBlockPalette;
import com.norman.openworldeditor.engine.world.compat.ModCompatRegistry;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * Helper converting block/palette entries into renderable {@link ItemStack} payloads.
 */
public final class EditorItemPayload {

    private EditorItemPayload() {
    }

    public static ItemStack iconForEntry(ClientBlockPalette.PaletteEntry entry) {
        if (entry == null) {
            return null;
        }
        ItemStack compatStack = ModCompatRegistry.formatPaletteIcon(entry.state(), entry.compatTag());
        if (compatStack != null && !compatStack.isEmpty()) {
            return compatStack;
        }
        return iconForBlock(entry.state().getBlock());
    }

    public static ItemStack iconForBlock(Block block) {
        if (block == null || block == Blocks.AIR || block == Blocks.CAVE_AIR || block == Blocks.VOID_AIR) {
            return null;
        }
        Item item = block.asItem();
        if (item != Items.AIR) {
            return new ItemStack(item);
        }
        return null;
    }
}
