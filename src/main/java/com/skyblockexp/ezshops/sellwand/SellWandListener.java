package com.skyblockexp.ezshops.sellwand;

import java.util.Objects;
import java.util.function.DoubleFunction;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/**
 * Sells a container's contents when a player right-clicks it with a sell wand.
 */
public final class SellWandListener implements Listener {

    public static final String PERMISSION_USE = "ezshops.sellwand.use";

    private final SellWandService service;
    private final DoubleFunction<String> currencyFormatter;

    public SellWandListener(SellWandService service, DoubleFunction<String> currencyFormatter) {
        this.service = Objects.requireNonNull(service, "service");
        this.currencyFormatter = Objects.requireNonNull(currencyFormatter, "currencyFormatter");
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getHand() != EquipmentSlot.HAND) {
            return;
        }
        final Block block = event.getClickedBlock();
        final Player player = event.getPlayer();
        final ItemStack held = player.getInventory().getItemInMainHand();
        if (block == null || !service.isWandItem(held)) {
            return;
        }
        // Read the protection verdict first: setCancelled(true) also flips useInteractedBlock() to DENY.
        final boolean blockProtected = event.useInteractedBlock() == Event.Result.DENY;
        // A wand is never a normal item: stop placing/opening whatever is clicked.
        event.setCancelled(true);
        if (blockProtected) {
            return;
        }
        if (!service.configuration().isAllowedContainer(block.getType())) {
            return;
        }
        if (!player.hasPermission(PERMISSION_USE)) {
            player.sendMessage(service.configuration().messages().get("no-use-permission"));
            return;
        }
        final BlockState state = block.getState();
        if (!(state instanceof Container container)) {
            return;
        }
        final SellWandUseResult result = service.use(player, held, container.getInventory(), System.currentTimeMillis());
        reportResult(player, held, result);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        service.clearCooldown(event.getPlayer().getUniqueId());
    }

    private void reportResult(Player player, ItemStack held, SellWandUseResult result) {
        final SellWandMessages messages = service.configuration().messages();
        switch (result.status()) {
            case SOLD -> reportSold(player, held, result, messages);
            case COOLDOWN -> player.sendMessage(messages.get("cooldown", "{seconds}",
                    String.format(java.util.Locale.ROOT, "%.1f", result.cooldownRemainingMs() / 1000.0D)));
            case SALE_FAILED -> player.sendMessage(saleFailureMessage(result, messages));
            case UNKNOWN_TYPE -> player.sendMessage(messages.get("unknown-wand-type"));
            case DISABLED -> player.sendMessage(messages.get("disabled"));
            case INVALID_WAND, NOT_A_WAND -> player.sendMessage(messages.get("invalid-wand"));
        }
    }

    private void reportSold(Player player, ItemStack held, SellWandUseResult result, SellWandMessages messages) {
        final String uses = result.usesLeft() < 0
                ? messages.get("uses-unlimited")
                : String.valueOf(result.usesLeft());
        player.sendMessage(messages.get("sold",
                "{items}", String.valueOf(result.sale().itemsSold()),
                "{total}", currencyFormatter.apply(result.sale().total()),
                "{uses}", uses));
        if (result.wandBroke()) {
            player.getInventory().setItemInMainHand(null);
            player.sendMessage(messages.get("wand-broken"));
        } else {
            player.getInventory().setItemInMainHand(held);
        }
    }

    private String saleFailureMessage(SellWandUseResult result, SellWandMessages messages) {
        final String message = result.sale() == null ? "" : result.sale().message();
        if (message.isEmpty()) {
            return messages.get("sell-failed");
        }
        return message;
    }
}
