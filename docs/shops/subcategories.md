---
layout: default
title: Subcategories
parent: Shops
nav_order: 2
description: "Nest categories inside other categories with the parent option."
---

# Subcategories

A category can be placed inside another category with the `parent` option. The subcategory is hidden from the main shop menu and appears as an icon inside its parent's menu. Clicking the icon opens the subcategory, and the **Back** button in the subcategory returns to the parent.

## Options

| Key | Type | Description |
|-----|------|-------------|
| `parent` | string | Id of the category this category is nested in. Omit it for a normal, top-level category. |
| `slot` | integer | For a subcategory: the slot of its icon **inside the parent's menu** (not the main menu). |
| `icon` | section | The icon shown inside the parent's menu. |

The parent id is the key of the category in your config (case-insensitive). Subcategories can be nested further (a subcategory can have its own subcategories) up to 8 levels deep.

## Example

```yaml
categories:
  main_shop:
    name: "&6Main Shop"
    slot: 11
    icon:
      material: CHEST
    menu:
      title: "Main Shop"
      size: 27

  block_shop:
    parent: main_shop
    name: "&eBlock Shop"
    slot: 11            # slot inside the Main Shop menu
    icon:
      material: STONE
    items:
      stone:
        material: STONE
        buy: 5.0
        sell: 2.0

  decoration_shop:
    parent: main_shop
    name: "&dDecoration Shop"
    slot: 15
    icon:
      material: FLOWER_POT
    items:
      flower_pot:
        material: FLOWER_POT
        buy: 10.0
        sell: 4.0

  spawner_shop:         # normal top-level category
    name: "&cSpawner Shop"
    slot: 15
    items:
      zombie_spawner:
        type: SPAWNER
        material: SPAWNER
        spawner-entity: ZOMBIE
        buy: 5000.0
```

## Behavior notes

- A category that has subcategories may also contain its own `items`. Subcategory icons keep their slot on every page of the parent menu, and items are never auto-placed in those slots.
- Pick subcategory slots that fit inside the parent's menu `size`. Icons with an invalid slot are skipped and a warning is logged.
- `/shop <category>` still opens any category directly by id or name, including subcategories.
- If `parent` points to an unknown category, to the category itself, forms a loop, or nests deeper than 8 levels, a warning is logged and the category is shown in the main menu instead.
- The flat shop menu (when enabled) lists the items of all categories, including subcategories.
