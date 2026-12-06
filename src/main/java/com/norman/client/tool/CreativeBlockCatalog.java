package com.norman.client.tool;

import com.norman.openworldeditor.engine.core.ui.BlockSearchFilter;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Client-side catalog grouping all placeable blocks by Minecraft's {@link CreativeModeTab}s
 * (plus an {@code "all"} tab) for tab-scoped creative block picking.
 */
public final class CreativeBlockCatalog {

    private static final Logger LOGGER = LoggerFactory.getLogger("openworldeditor");
    public static final String ALL_TAB_ID = "all";

    public record BlockEntry(
            Block block,
            ItemStack iconStack,
            String displayName,
            String registryId,
            String modId) {
    }

    public record TabEntry(
            String id,
            Component title,
            ItemStack iconStack,
            List<BlockEntry> blocks) {
    }

    public record CatalogItem(
            ItemStack iconStack,
            Block blockOrNull,
            String displayName,
            String registryId,
            String modId) {
    }

    public record CatalogTab(
            String id,
            Component title,
            ItemStack iconStack,
            List<CatalogItem> items) {
    }

    private static List<TabEntry> cachedTabs = List.of();
    private static Map<String, TabEntry> tabsById = Map.of();
    private static List<CatalogTab> cachedItemTabs = List.of();
    private static Map<String, CatalogTab> itemTabsById = Map.of();
    private static boolean initialized;
    private static long lastRebuildMillis;

    private CreativeBlockCatalog() {
    }

    public static synchronized List<TabEntry> tabs(Minecraft client) {
        ensureBuilt(client);
        return cachedTabs;
    }

    public static synchronized TabEntry tab(Minecraft client, String tabId) {
        ensureBuilt(client);
        if (tabId == null || tabId.isBlank()) {
            return tabsById.get(ALL_TAB_ID);
        }
        return tabsById.getOrDefault(tabId, tabsById.get(ALL_TAB_ID));
    }

    public static synchronized List<BlockEntry> search(Minecraft client, String tabId, String query) {
        TabEntry target = tab(client, tabId);
        if (target == null) {
            return List.of();
        }
        if (query == null || query.isBlank()) {
            return target.blocks();
        }
        List<BlockEntry> out = new ArrayList<>();
        for (BlockEntry entry : target.blocks()) {
            if (BlockSearchFilter.matches(query, entry.displayName(), entry.registryId(), entry.modId())) {
                out.add(entry);
            }
        }
        return List.copyOf(out);
    }

    public static synchronized List<CatalogTab> allItemTabs(Minecraft client) {
        ensureBuilt(client);
        return cachedItemTabs;
    }

    public static synchronized CatalogTab allItemTab(Minecraft client, String tabId) {
        ensureBuilt(client);
        if (tabId == null || tabId.isBlank()) {
            return itemTabsById.get(ALL_TAB_ID);
        }
        return itemTabsById.getOrDefault(tabId, itemTabsById.get(ALL_TAB_ID));
    }

    public static synchronized List<CatalogItem> searchItems(
            Minecraft client, String tabId, String query, boolean blocksOnly) {
        CatalogTab target = allItemTab(client, tabId);
        if (target == null) {
            return List.of();
        }
        String normalized = query == null ? "" : query.trim();
        List<CatalogItem> out = new ArrayList<>();
        for (CatalogItem item : target.items()) {
            if (blocksOnly && item.blockOrNull() == null) {
                continue;
            }
            if (normalized.isEmpty()
                    || BlockSearchFilter.matches(normalized, item.displayName(), item.registryId(), item.modId())) {
                out.add(item);
            }
        }
        return List.copyOf(out);
    }

    public static synchronized void invalidate() {
        initialized = false;
        cachedTabs = List.of();
        tabsById = Map.of();
        cachedItemTabs = List.of();
        itemTabsById = Map.of();
    }

    private static void ensureBuilt(Minecraft client) {
        long now = System.currentTimeMillis();
        boolean retryEmpty = cachedTabs.size() <= 1 && (now - lastRebuildMillis) >= 1_500L;
        if (initialized && !retryEmpty) {
            return;
        }
        rebuild(client);
    }

    private static void rebuild(Minecraft client) {
        initialized = true;
        lastRebuildMillis = System.currentTimeMillis();
        CreativeModeTab.ItemDisplayParameters fallbackParams = null;
        if (client != null && client.player != null && client.level != null && client.player.connection != null) {
            fallbackParams = new CreativeModeTab.ItemDisplayParameters(
                    client.player.connection.enabledFeatures(),
                    true,
                    client.level.registryAccess());
            try {
                CreativeModeTabs.tryRebuildTabContents(
                        fallbackParams.enabledFeatures(),
                        fallbackParams.hasPermissions(),
                        fallbackParams.holders());
            } catch (Throwable t) {
                LOGGER.warn("CreativeModeTabs.tryRebuildTabContents failed: {}", t.toString());
            }
        }

        List<BlockEntry> allBlocks = new ArrayList<>();
        List<CatalogItem> allItems = new ArrayList<>();
        Set<Item> seenAllItems = new LinkedHashSet<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier key = BuiltInRegistries.BLOCK.getKey(block);
            String id = key.toString();
            String modId = key.getNamespace();
            String name = block.getName().getString();
            Item asItem = block.asItem();
            ItemStack stack = asItem != Items.AIR ? new ItemStack(asItem) : ItemStack.EMPTY;
            allBlocks.add(new BlockEntry(block, stack, name, id, modId));
            if (asItem != Items.AIR && seenAllItems.add(asItem)) {
                allItems.add(new CatalogItem(stack.copy(), block, name, id, modId));
            }
        }
        for (Item item : BuiltInRegistries.ITEM) {
            if (item == Items.AIR || !seenAllItems.add(item)) {
                continue;
            }
            Identifier key = BuiltInRegistries.ITEM.getKey(item);
            ItemStack stack = new ItemStack(item);
            Block blockOrNull = item instanceof BlockItem bi ? bi.getBlock() : null;
            allItems.add(new CatalogItem(
                    stack, blockOrNull, stack.getHoverName().getString(), key.toString(), key.getNamespace()));
        }

        List<TabEntry> tabs = new ArrayList<>();
        Map<String, TabEntry> byId = new LinkedHashMap<>();
        List<CatalogTab> itemTabs = new ArrayList<>();
        Map<String, CatalogTab> itemById = new LinkedHashMap<>();

        TabEntry allTab = new TabEntry(
                ALL_TAB_ID,
                Component.literal("全部"),
                new ItemStack(Blocks.GRASS_BLOCK),
                List.copyOf(allBlocks));
        tabs.add(allTab);
        byId.put(ALL_TAB_ID, allTab);

        CatalogTab allItemTab = new CatalogTab(
                ALL_TAB_ID,
                Component.literal("全部"),
                new ItemStack(Blocks.CHEST),
                List.copyOf(allItems));
        itemTabs.add(allItemTab);
        itemById.put(ALL_TAB_ID, allItemTab);

        for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
            if (tab == null || tab.getType() != CreativeModeTab.Type.CATEGORY) {
                continue;
            }
            Identifier tabKey = BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab);
            if (tabKey == null) {
                continue;
            }
            try {
                Collection<ItemStack> displayItems = tab.getDisplayItems();
                if ((displayItems == null || displayItems.isEmpty()) && fallbackParams != null) {
                    tab.buildContents(fallbackParams);
                    displayItems = tab.getDisplayItems();
                }
                if (displayItems == null || displayItems.isEmpty()) {
                    continue;
                }
                List<BlockEntry> tabBlocks = new ArrayList<>();
                Set<Block> seenBlocks = new LinkedHashSet<>();
                List<CatalogItem> tabItems = new ArrayList<>();
                Set<Item> seenTabItems = new LinkedHashSet<>();
                for (ItemStack stack : displayItems) {
                    if (stack == null || stack.isEmpty()) {
                        continue;
                    }
                    Item item = stack.getItem();
                    Block blockOrNull = item instanceof BlockItem bi ? bi.getBlock() : null;
                    if (blockOrNull != null && seenBlocks.add(blockOrNull)) {
                        Identifier blockKey = BuiltInRegistries.BLOCK.getKey(blockOrNull);
                        tabBlocks.add(new BlockEntry(
                                blockOrNull,
                                stack.copy(),
                                blockOrNull.getName().getString(),
                                blockKey.toString(),
                                blockKey.getNamespace()));
                    }
                    if (seenTabItems.add(item)) {
                        Identifier itemKey = BuiltInRegistries.ITEM.getKey(item);
                        tabItems.add(new CatalogItem(
                                stack.copy(),
                                blockOrNull,
                                stack.getHoverName().getString(),
                                itemKey.toString(),
                                itemKey.getNamespace()));
                    }
                }
                if (!tabBlocks.isEmpty()) {
                    ItemStack icon = tab.getIconItem();
                    if (icon == null || icon.isEmpty()) {
                        icon = tabBlocks.getFirst().iconStack();
                    }
                    Component title = tab.getDisplayName();
                    if (title == null) {
                        title = Component.literal(tabKey.getPath());
                    }
                    TabEntry entry = new TabEntry(tabKey.toString(), title, icon.copy(), List.copyOf(tabBlocks));
                    tabs.add(entry);
                    byId.put(entry.id(), entry);
                }
                if (!tabItems.isEmpty()) {
                    ItemStack icon = tab.getIconItem();
                    if (icon == null || icon.isEmpty()) {
                        icon = tabItems.getFirst().iconStack();
                    }
                    Component title = tab.getDisplayName();
                    if (title == null) {
                        title = Component.literal(tabKey.getPath());
                    }
                    CatalogTab itemTab = new CatalogTab(tabKey.toString(), title, icon.copy(), List.copyOf(tabItems));
                    itemTabs.add(itemTab);
                    itemById.put(itemTab.id(), itemTab);
                }
            } catch (Throwable t) {
                LOGGER.warn("Skipping creative tab {} due to error: {}", tabKey, t.toString());
            }
        }

        cachedTabs = List.copyOf(tabs);
        tabsById = Map.copyOf(byId);
        cachedItemTabs = List.copyOf(itemTabs);
        itemTabsById = Map.copyOf(itemById);
    }
}
