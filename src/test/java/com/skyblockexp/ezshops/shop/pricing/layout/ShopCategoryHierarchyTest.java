package com.skyblockexp.ezshops.shop.pricing.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShopCategoryHierarchyTest {

    private static final Logger LOGGER = Logger.getLogger("ShopCategoryHierarchyTest");

    @Test
    void keeps_valid_parent_and_resolves_canonical_id_case_insensitively() {
        Map<String, String> resolved = ShopCategoryHierarchy.resolveParents(
                List.of(template("Main", null), template("blocks", "MAIN")), LOGGER);

        assertEquals("Main", resolved.get("blocks"));
        assertFalse(resolved.containsKey("main"));
    }

    @Test
    void supports_multiple_levels() {
        Map<String, String> resolved = ShopCategoryHierarchy.resolveParents(
                List.of(template("a", null), template("b", "a"), template("c", "b")), LOGGER);

        assertEquals("a", resolved.get("b"));
        assertEquals("b", resolved.get("c"));
    }

    @Test
    void drops_unknown_and_self_parents() {
        Map<String, String> resolved = ShopCategoryHierarchy.resolveParents(
                List.of(template("a", "missing"), template("b", "b")), LOGGER);

        assertTrue(resolved.isEmpty());
    }

    @Test
    void drops_every_category_in_a_cycle() {
        Map<String, String> resolved = ShopCategoryHierarchy.resolveParents(
                List.of(template("a", "b"), template("b", "a")), LOGGER);

        assertTrue(resolved.isEmpty());
    }

    @Test
    void drops_chains_deeper_than_the_maximum_depth() {
        List<ShopPricingCategoryTemplate> templates = new ArrayList<>();
        templates.add(template("c0", null));
        for (int i = 1; i <= ShopCategoryHierarchy.MAX_DEPTH + 1; i++) {
            templates.add(template("c" + i, "c" + (i - 1)));
        }

        Map<String, String> resolved = ShopCategoryHierarchy.resolveParents(templates, LOGGER);

        assertTrue(resolved.containsKey("c" + ShopCategoryHierarchy.MAX_DEPTH));
        assertFalse(resolved.containsKey("c" + (ShopCategoryHierarchy.MAX_DEPTH + 1)));
    }

    @Test
    void empty_or_null_input_resolves_to_nothing() {
        assertTrue(ShopCategoryHierarchy.resolveParents(null, LOGGER).isEmpty());
        assertTrue(ShopCategoryHierarchy.resolveParents(List.of(), LOGGER).isEmpty());
    }

    private static ShopPricingCategoryTemplate template(String id, String parentId) {
        return new ShopPricingCategoryTemplate(id, id, null, 0, id, 27, null, List.of(), true, List.of(), null, null,
                parentId);
    }
}
