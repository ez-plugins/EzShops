package com.skyblockexp.ezshops.gui.shop;

import com.skyblockexp.ezshops.shop.ShopMenuLayout;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CategoryShopMenuHolderSubcategoryTest {

    @Test
    void subcategory_slots_are_reserved_and_not_used_for_items() {
        ShopMenuLayout.Category parent = category("main", 27, null, 0);
        ShopMenuLayout.Category child = category("blocks", 27, "main", 10);

        CategoryShopMenuHolder plain = new CategoryShopMenuHolder(UUID.randomUUID(), parent, List.of());
        CategoryShopMenuHolder withChild = new CategoryShopMenuHolder(UUID.randomUUID(), parent, List.of(),
                List.of(child));

        assertTrue(plain.itemSlots().contains(10));
        assertFalse(withChild.itemSlots().contains(10));
        assertEquals(plain.itemsPerPage() - 1, withChild.itemsPerPage());
    }

    @Test
    void finds_subcategory_by_id_case_insensitively() {
        ShopMenuLayout.Category parent = category("main", 27, null, 0);
        ShopMenuLayout.Category child = category("blocks", 27, "main", 10);
        CategoryShopMenuHolder holder = new CategoryShopMenuHolder(UUID.randomUUID(), parent, List.of(),
                List.of(child));

        assertNotNull(holder.findSubcategory("BLOCKS"));
        assertNull(holder.findSubcategory("main"));
        assertNull(holder.findSubcategory(null));
    }

    private static ShopMenuLayout.Category category(String id, int size, String parentId, int slot) {
        return new ShopMenuLayout.Category(id, id, null, slot, id, size, null, List.of(), true, List.of(), null,
                null, parentId);
    }
}
