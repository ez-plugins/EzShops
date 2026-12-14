package com.skyblockexp.ezshops.shop;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopMenuLayoutSubcategoryTest {

    private final ShopMenuLayout layout = new ShopMenuLayout("Shop", 27, null, List.of(), List.of(), List.of(
            category("Main", null), category("blocks", "main"), category("deco", "MAIN"), category("other", null)));

    @Test
    void top_level_categories_exclude_subcategories_and_keep_order() {
        assertEquals(List.of("Main", "other"), layout.topLevelCategories().stream().map(c -> c.id()).toList());
    }

    @Test
    void child_categories_are_found_case_insensitively_in_order() {
        assertEquals(List.of("blocks", "deco"), layout.childCategories("MAIN").stream().map(c -> c.id()).toList());
        assertEquals(2, layout.childCategories("main").size());
    }

    @Test
    void child_categories_are_empty_for_unknown_leaf_or_null_ids() {
        assertTrue(layout.childCategories("blocks").isEmpty());
        assertTrue(layout.childCategories("missing").isEmpty());
        assertTrue(layout.childCategories(null).isEmpty());
    }

    @Test
    void find_category_matches_ignoring_case() {
        assertEquals("blocks", layout.findCategory("BLOCKS").orElseThrow().id());
        assertTrue(layout.findCategory("missing").isEmpty());
        assertTrue(layout.findCategory(null).isEmpty());
    }

    @Test
    void blank_parent_id_means_top_level() {
        ShopMenuLayout.Category blank = category("x", "  ");
        assertFalse(blank.hasParent());
        assertNull(blank.parentId());
        assertTrue(category("y", "main").hasParent());
    }

    private static ShopMenuLayout.Category category(String id, String parentId) {
        return new ShopMenuLayout.Category(id, id, null, 0, id, 27, null, List.of(), true, List.of(), null, null,
                parentId);
    }
}
