# Player shop QA on Paper 26.4.1

Tested locally with EzShops 2.6.1, Vault and EzEconomy using the Minecraft
26.4.1 client. Additional seller records were seeded into the isolated test
server to exercise buyer flows with one connected client.

## Findings

1. **Negative sign prices become positive.** Enter `[playershop]`, `1`,
   and `-10` on the first three sign lines of a stocked chest. The shop was
   created at $10.00. The sign listener strips the minus sign before parsing.
   Validate the complete numeric input and reject negative or malformed prices.
2. **Default signs omit the owner for short item names.** A Diamond sign
   showed the item, a blank line, quantity and price. The default
   `owner-format` uses `{item2}` while the listing and sign appearance guide
   describe an owner line. Decide whether to retain split names or show
   `{owner}` by default, then align the documentation.
3. **Browse entries can become stale while the menu is open.** The menu
   refreshes after a successful purchase, but a failed purchase leaves the
   existing item lore in place. This is a code-review finding that still needs
   a concurrent-stock-change reproduction. Refresh on out-of-stock failure.

## Verified

- Setup selected an item and saved quantity and price.
- A stocked chest sign created a shop and displayed its price.
- Browsing showed listings and rejected buying one's own shop.
- Buying from a seeded seller delivered 8 gold ingots and reduced chest stock
  from 48 to 40.
- A physical sign purchase delivered 4 emeralds. An insufficient-stock
  purchase was rejected and the sign turned red.
- A non-owner was denied access to the shop chest.

The listings use unedited Minecraft captures from `listings/images`.
