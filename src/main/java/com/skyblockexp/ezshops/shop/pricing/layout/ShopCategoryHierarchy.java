package com.skyblockexp.ezshops.shop.pricing.layout;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Validates the {@code parent} links between configured categories.
 *
 * <p>A parent link is dropped (the category becomes top-level) when the parent does not exist, points to
 * the category itself, forms a cycle, or nests deeper than {@link #MAX_DEPTH} levels.</p>
 */
public final class ShopCategoryHierarchy {

    /** Maximum number of parent links followed from any category. */
    public static final int MAX_DEPTH = 8;

    private ShopCategoryHierarchy() {
    }

    /**
     * Resolves valid parent links.
     *
     * @return map of lower-case category id to the parent's canonical id; categories without a valid parent
     *         are absent from the map
     */
    public static Map<String, String> resolveParents(List<ShopPricingCategoryTemplate> templates, Logger logger) {
        if (templates == null || templates.isEmpty()) {
            return Map.of();
        }
        Map<String, ShopPricingCategoryTemplate> byId = new HashMap<>(templates.size() * 2);
        for (ShopPricingCategoryTemplate template : templates) {
            byId.put(template.id().toLowerCase(Locale.ROOT), template);
        }

        Map<String, String> resolved = new HashMap<>();
        for (ShopPricingCategoryTemplate template : templates) {
            String parentId = template.parentId();
            if (parentId == null) {
                continue;
            }
            String failure = validateChain(template, byId);
            if (failure != null) {
                if (logger != null) {
                    logger.warning("Category '" + template.id() + "' has an invalid parent '" + parentId + "' ("
                            + failure + "); showing it in the main menu instead.");
                }
                continue;
            }
            resolved.put(template.id().toLowerCase(Locale.ROOT), byId.get(parentId.toLowerCase(Locale.ROOT)).id());
        }
        return Map.copyOf(resolved);
    }

    private static String validateChain(ShopPricingCategoryTemplate start,
            Map<String, ShopPricingCategoryTemplate> byId) {
        Set<String> visited = new HashSet<>();
        visited.add(start.id().toLowerCase(Locale.ROOT));
        ShopPricingCategoryTemplate current = start;
        for (int depth = 0; depth < MAX_DEPTH; depth++) {
            String parentId = current.parentId();
            if (parentId == null) {
                return null;
            }
            String key = parentId.toLowerCase(Locale.ROOT);
            ShopPricingCategoryTemplate parent = byId.get(key);
            if (parent == null) {
                return "unknown category";
            }
            if (!visited.add(key)) {
                return "circular reference";
            }
            current = parent;
        }
        return current.parentId() == null ? null : "nested deeper than " + MAX_DEPTH + " levels";
    }
}
