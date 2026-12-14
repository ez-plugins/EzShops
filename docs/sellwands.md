---
layout: default
title: Sell Wands
nav_order: 5
description: "Configurable, limited-use sell wands with anti-dupe protection and admin alerts."
permalink: /sellwands
---

# Sell Wands

Sell wands let players sell the contents of a container at shop prices with a single right-click. Every wand has a configurable number of uses, a price multiplier and a cooldown, and is protected against duplication.

---

## How it works

1. An admin gives a player a wand with `/sellwand give <player> <type>`.
2. The player right-clicks an allowed container (chest, trapped chest or barrel by default) while holding the wand.
3. Everything sellable in the container is sold at the normal shop price. Boosts (EzBoost, TeamsAPI), dynamic pricing, daily sell limits and treasury splits apply exactly as they do for `/sellinventory`. The wand's own `multiplier` is applied on top.
4. One use is consumed. When the last use is spent the wand breaks.

Items that are not sellable stay in the container. If the payment fails nothing is taken from the container and no use is consumed. Protection plugins that cancel the interaction (claims, WorldGuard, ...) also prevent selling.

---

## Configuration (`sellwands.yml`)

The file is created on first start in `plugins/EzShops/`. Use `/sellwand reload` to apply changes without a restart.

```yaml
enabled: true

allowed-containers:
  - CHEST
  - TRAPPED_CHEST
  - BARREL

sellwands:
  basic:
    material: BLAZE_ROD
    display-name: "&6Basic Sell Wand"
    lore:
      - "&7Right-click a container to sell its contents."
      - "&7Uses: &e{uses}&7/&e{max-uses}"
    max-uses: 100
    multiplier: 1.0
    cooldown-seconds: 1.0
    glow: true
```

| Key | Description | Limits |
|-----|-------------|--------|
| `enabled` | Master switch for the feature | |
| `allowed-containers` | Block materials a wand can sell from (must have an inventory). Defaults to chest, trapped chest, barrel | |
| `sellwands.<id>` | One wand type. The id is lowercase letters, digits, `_` or `-` (max 32 characters) and is used in commands | max 100 types |
| `material` | Item material of the wand | must be a valid item |
| `display-name` | Item name (supports `&` colours) | |
| `lore` | Item lore. Placeholders: `{uses}`, `{max-uses}`, `{multiplier}` | |
| `max-uses` | Containers the wand can sell before it breaks. `-1` means unlimited | `-1`, or 1 – 1,000,000 |
| `multiplier` | Extra sell price multiplier on top of other boosts | 0.01 – 1000 |
| `cooldown-seconds` | Per-player time between two uses | 0 – 3600 |
| `glow` | Show an enchantment glint | |

Out-of-range values are clamped on load and invalid wand types are skipped with a console warning, so a typo can never create an unsafe wand.

### Messages

All player and admin messages live under an optional `messages:` section in `sellwands.yml`. Keys you leave out use the built-in English defaults. Supported placeholders depend on the message, for example `{items}`, `{total}` and `{uses}` for `sold`. Commented examples, including the dupe alert texts (`alert-duplicate-copy`, `alert-unregistered-wand`, `alert-malformed-tag`), are at the bottom of the bundled `sellwands.yml`.

---

## Anti-dupe protection

Every wand is tagged on the item with its **type** and a **unique wand id**. The remaining uses are tracked by the server in `plugins/EzShops/sellwand-usage.yml`, not by the item:

- A **duplicated wand** has the same id, so it shares the original's pool of uses. Duplicating a wand never creates extra uses.
- A **forged or edited wand** whose id the server never issued is rejected.
- A wand that is **used up** is removed from the usage file, so any remaining copies of it are rejected.

> **Do not delete `sellwand-usage.yml`.** Doing so invalidates every wand that has been handed out.

### Dupe alerts

Each wand also mirrors its remaining uses onto the item. Whenever a wand is used the server compares that mirror with its own count. Admins are alerted when:

| Alert | Meaning |
|-------|---------|
| Stale copy | The item claims more uses than the server has left, so another copy of the same wand was used in the meantime. The use still succeeds against the shared pool and the copy is re-synced |
| Unregistered or used-up wand | The wand id is unknown: forged, or a copy of a wand that was already spent. The use is rejected |
| Malformed tag | The wand tag is corrupted. The use is rejected |

Alerts are written to the console as warnings and sent in-game to players with `ezshops.sellwand.notify`. They include the player, wand type, wand id and location. Identical alerts are throttled to one per 30 seconds.

Unlimited wands (`max-uses: -1`) have no use counter, so stale copies of them cannot be detected.

---

## Commands

| Command | Description | Permission |
|---------|-------------|------------|
| `/sellwand give <player> <type> [amount] [uses]` | Give wands. `amount` is capped at 64; `uses` overrides the configured uses | `ezshops.sellwand.admin` |
| `/sellwand list` | List the configured wand types | `ezshops.sellwand.admin` |
| `/sellwand reload` | Reload `sellwands.yml` | `ezshops.sellwand.admin` |

Alias: `/sellwands`.

## Permissions

| Permission | Default | Description |
|------------|---------|-------------|
| `ezshops.sellwand.use` | true | Use sell wands |
| `ezshops.sellwand.admin` | op | Use `/sellwand` |
| `ezshops.sellwand.notify` | op | Receive in-game dupe alerts |
| `ezshops.shop.sell` | true | Also required, as for every other way of selling |
