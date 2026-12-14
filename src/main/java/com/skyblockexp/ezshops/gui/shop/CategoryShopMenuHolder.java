package com.skyblockexp.ezshops.gui.shop;

import com.skyblockexp.ezshops.shop.ShopMenuLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class CategoryShopMenuHolder extends AbstractShopMenuHolder {

    private final ShopMenuLayout.Category category;
    private final List<Integer> itemSlots;
    private final int previousSlot;
    private final int nextSlot;
    private final Map<Integer, ShopMenuLayout.Item> slotEntries = new HashMap<>();
    private final List<ShopMenuLayout.Category> subcategories;
    private int page;

    public CategoryShopMenuHolder(UUID owner, ShopMenuLayout.Category category,
            List<ShopMenuLayout.ConfigurableButton> globalDefaultButtons) {
        this(owner, category, globalDefaultButtons, List.of());
    }

    public CategoryShopMenuHolder(UUID owner, ShopMenuLayout.Category category,
            List<ShopMenuLayout.ConfigurableButton> globalDefaultButtons,
            List<ShopMenuLayout.Category> subcategories) {
        super(owner);
        this.category = category;
        this.subcategories = subcategories == null ? List.of() : List.copyOf(subcategories);

        int inventorySize = Math.max(0, category.menuSize());
        boolean preserveLastRow = category.preserveLastRow();
        if (inventorySize >= 18) {
            this.previousSlot = inventorySize - 9;
            this.nextSlot = inventorySize - 1;
        } else {
            this.previousSlot = -1;
            this.nextSlot = -1;
        }

        // Merge buttons: global defaults first, then category-specific overrides
        Map<String, ShopMenuLayout.ConfigurableButton> merged = new LinkedHashMap<>();
        if (globalDefaultButtons != null) {
            for (ShopMenuLayout.ConfigurableButton b : globalDefaultButtons) {
                merged.put(b.id(), b);
            }
        }
        for (ShopMenuLayout.ConfigurableButton b : category.buttons()) {
            merged.put(b.id(), b);
        }
        Set<Integer> buttonSlots = new HashSet<>();
        for (ShopMenuLayout.ConfigurableButton b : merged.values()) {
            buttonSlots.add(b.slot());
        }
        // Subcategory icons occupy their configured slot on every page, so items never use it.
        for (ShopMenuLayout.Category child : this.subcategories) {
            buttonSlots.add(child.slot());
        }

        List<Integer> computedSlots = new ArrayList<>();
        for (int slot = 0; slot < inventorySize; slot++) {
            if (slot == previousSlot || slot == nextSlot || buttonSlots.contains(slot)) {
                continue;
            }
            if (preserveLastRow && inventorySize >= 9 && slot >= inventorySize - 9) {
                // preserve entire last row for navigation/back/etc.
                continue;
            }
            computedSlots.add(slot);
        }
        if (computedSlots.isEmpty() && inventorySize > 0) {
            computedSlots.add(0);
        }
        this.itemSlots = List.copyOf(computedSlots);
    }

    public ShopMenuLayout.Category category() {
        return category;
    }

    public List<ShopMenuLayout.Category> subcategories() {
        return subcategories;
    }

    /** Returns the subcategory shown in this menu with the given id, or {@code null} when there is none. */
    public ShopMenuLayout.Category findSubcategory(String id) {
        if (id == null) {
            return null;
        }
        for (ShopMenuLayout.Category child : subcategories) {
            if (child.id().equalsIgnoreCase(id)) {
                return child;
            }
        }
        return null;
    }

    public List<Integer> itemSlots() {
        return itemSlots;
    }

    public int previousSlot() {
        return previousSlot;
    }

    public int nextSlot() {
        return nextSlot;
    }

    public int itemsPerPage() {
        return Math.max(1, itemSlots.size());
    }

    public int totalPages() {
        int perPage = itemsPerPage();
        List<ShopMenuLayout.Item> items = category.items();
        if (perPage <= 0 || items.isEmpty()) {
            return 1;
        }
        int autoCount = 0;
        int maxDeclared = 1;
        for (ShopMenuLayout.Item it : items) {
            if (it == null) continue;
            if (it.page() > 0) {
                maxDeclared = Math.max(maxDeclared, it.page());
            } else {
                autoCount++;
            }
        }
        int autoPages = (autoCount + perPage - 1) / perPage;
        return Math.max(Math.max(1, autoPages), maxDeclared);
    }

    public int page() {
        return page;
    }

    public void setPage(int page) {
        this.page = Math.max(0, page);
    }

    public boolean hasPreviousPage() {
        return page > 0;
    }

    public boolean hasNextPage() {
        return page + 1 < totalPages();
    }

    public void clearEntries() {
        slotEntries.clear();
    }

    public void setEntry(int slot, ShopMenuLayout.Item entry) {
        if (entry == null) {
            slotEntries.remove(slot);
        } else {
            slotEntries.put(slot, entry);
        }
    }

    public ShopMenuLayout.Item entryForSlot(int slot) {
        return slotEntries.get(slot);
    }

    public ShopMenuLayout.Item findItem(String id) {
        for (ShopMenuLayout.Item item : category.items()) {
            if (item.id().equalsIgnoreCase(id)) {
                return item;
            }
        }
        return null;
    }
}
