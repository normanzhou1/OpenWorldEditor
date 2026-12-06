package com.norman.openworldeditor.engine.core.ui;

import java.util.Locale;

/**
 * Pure-Java search matcher supporting whitespace-separated AND tokens, {@code @modid} namespace
 * filtering, and case-insensitive substring matching on display names or registry IDs.
 */
public final class BlockSearchFilter {

    private BlockSearchFilter() {
    }

    public static boolean matches(String query, String displayName, String registryId, String modId) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String nameLower = displayName == null ? "" : displayName.toLowerCase(Locale.ROOT);
        String idLower = registryId == null ? "" : registryId.toLowerCase(Locale.ROOT);
        String modLower = modId == null ? "" : modId.toLowerCase(Locale.ROOT);

        String[] tokens = query.trim().toLowerCase(Locale.ROOT).split("\\s+");
        for (String token : tokens) {
            if (token.isEmpty()) {
                continue;
            }
            if (token.startsWith("@")) {
                String modQuery = token.substring(1);
                if (!modQuery.isEmpty() && !modLower.contains(modQuery)) {
                    return false;
                }
                continue;
            }
            if (!nameLower.contains(token) && !idLower.contains(token)) {
                return false;
            }
        }
        return true;
    }
}
