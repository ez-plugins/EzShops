package com.skyblockexp.ezshops.shop;

import com.skyblockexp.ezshops.common.EconomyUtils;
import com.skyblockexp.ezshops.config.ShopMessageConfiguration;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.block.CreatureSpawner;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.EnchantmentStorageMeta;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.NumberFormat;
import java.util.*;
import java.util.function.IntFunction;
import java.util.stream.Collectors;

/**
 * Provides shared logic for buying and selling items through the shop.
 */
public class ShopTransactionService {

    public static final String PERMISSION_BUY = "ezshops.shop.buy";
    public static final String PERMISSION_SELL = "ezshops.shop.sell";
    public static final String PERMISSION_ADMIN_MINION_HEAD = "ezshops.shop.admin.minionhead";

    private static final NumberFormat CURRENCY_FORMAT = NumberFormat.getCurrencyInstance(Locale.US);

    private final ShopPricingManager pricingManager;
    private final Economy economy;
    private final ShopMessageConfiguration.TransactionMessages.ErrorMessages errorMessages;
    private final ShopMessageConfiguration.TransactionMessages.SuccessMessages successMessages;
    private final ShopMessageConfiguration.TransactionMessages.NotificationMessages notificationMessages;
    private final ShopMessageConfiguration.TransactionMessages.CustomItemMessages customItemMessages;
    private final Map<EntityType, ItemStack> spawnerCache = new EnumMap<>(EntityType.class);
    private com.skyblockexp.ezshops.hook.TransactionHookService hookService;
    private boolean ignoreItemsWithNBT = false; // Default: false
    private String nbtFilterMode = "off"; // off, whitelist, blacklist
    private Set<String> nbtWhitelist = new HashSet<>();
    private Set<String> nbtBlacklist = new HashSet<>();
    private com.skyblockexp.ezshops.teams.TeamsIntegration teamsIntegration;
    private com.skyblockexp.ezshops.teams.TeamTreasury teamTreasury;
    private double treasurySplit = 0.0;
    private EzBoostBridge ezBoostBridge;

    public ShopTransactionService(ShopPricingManager pricingManager, Economy economy,
            ShopMessageConfiguration.TransactionMessages transactionMessages) {
        this.pricingManager = pricingManager;
        this.economy = economy;
        this.errorMessages = transactionMessages.errors();
        this.successMessages = transactionMessages.success();
        this.notificationMessages = transactionMessages.notifications();
        this.customItemMessages = transactionMessages.customItems();
    }

    public void setEzBoostBridge(EzBoostBridge bridge) {
        this.ezBoostBridge = bridge;
    }

    public void setTransactionHookService(com.skyblockexp.ezshops.hook.TransactionHookService hookService) {
        this.hookService = hookService;
    }

    public void setIgnoreItemsWithNBT(boolean ignoreItemsWithNBT) {
        this.ignoreItemsWithNBT = ignoreItemsWithNBT;
    }

    public void setNBTFilter(String mode, List<String> whitelist, List<String> blacklist) {
        this.nbtFilterMode = mode != null ? mode : "off";
        this.nbtWhitelist = whitelist != null ? new HashSet<>(whitelist) : new HashSet<>();
        this.nbtBlacklist = blacklist != null ? new HashSet<>(blacklist) : new HashSet<>();
    }

    public void setTeamsIntegration(com.skyblockexp.ezshops.teams.TeamsIntegration teamsIntegration,
                                    com.skyblockexp.ezshops.teams.TeamTreasury teamTreasury,
                                    double treasurySplit) {
        this.teamsIntegration = teamsIntegration;
        this.teamTreasury = teamTreasury;
        this.treasurySplit = Math.max(0.0, Math.min(1.0, treasurySplit));
    }

    private double getSellPriceMultiplier(Player player) {
        if (ezBoostBridge == null) return EzBoostBridge.NEUTRAL;
        return ezBoostBridge.getSellMultiplier(player);
    }

    private double getBuyPriceMultiplier(Player player) {
        if (ezBoostBridge == null) return EzBoostBridge.NEUTRAL;
        return ezBoostBridge.getBuyMultiplier(player);
    }

    private double getTeamSellMultiplier(Player player) {
        if (teamsIntegration == null) return 1.0;
        return teamsIntegration.getSellMultiplier(player);
    }

    private double getTeamBuyMultiplier(Player player) {
        if (teamsIntegration == null) return 1.0;
        return teamsIntegration.getBuyMultiplier(player);
    }

    private void doTreasurySplit(Player player, double totalGain) {
        if (teamTreasury == null || teamsIntegration == null || treasurySplit <= 0.0) return;
        teamsIntegration.getPlayerTeam(player.getUniqueId())
                .ifPresent(team -> teamTreasury.splitDeposit(team.getId(), totalGain * treasurySplit));
    }

    public ShopTransactionResult buy(Player player, Material material, int amount) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }

        if (amount <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        // If the material is part of a rotation but not currently visible, reject the trade.
        if (!pricingManager.isVisibleInMenu(material) && pricingManager.isPartOfRotation(material)) {
            return ShopTransactionResult.failure(errorMessages.notInRotation());
        }

        ShopPrice price = pricingManager.getPrice(material).orElse(null);
        if (price == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (!price.canBuy()) {
            return ShopTransactionResult.failure(errorMessages.notBuyable());
        }

        // Apply EzBoost discount boost (if active)
        double totalCost = pricingManager.estimateBulkTotal(material, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.BUY);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        totalCost *= getBuyPriceMultiplier(player);
        totalCost *= getTeamBuyMultiplier(player);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        if (totalCost <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidBuyPrice());
        }

        if (!hasInventorySpace(player, material, amount)) {
            return ShopTransactionResult.failure(errorMessages.noInventorySpace());
        }

        if (economy.getBalance(player) < totalCost) {
            return ShopTransactionResult.failure(errorMessages.cannotAfford());
        }

        EconomyResponse response = economy.withdrawPlayer(player, totalCost);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        List<ItemStack> leftovers = giveItems(player, material, amount);
        handleLeftoverItems(player, leftovers);
        pricingManager.handlePurchase(material, amount);
        ShopTransactionResult result = ShopTransactionResult.success(successMessages.purchase(amount,
                ChatColor.AQUA + friendlyMaterialName(material), formatCurrency(totalCost)));
        return result;
    }

    public ShopTransactionResult buy(Player player, com.skyblockexp.ezshops.shop.ShopMenuLayout.Item item, int amount) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }

        if (item == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (amount <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        ShopPrice price = item.priceId() != null ? pricingManager.getPrice(item.priceId()).orElse(item.price()) : item.price();
        if (price == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (!price.canBuy()) {
            return ShopTransactionResult.failure(errorMessages.notBuyable());
        }

        String priceKey = item.priceId() != null ? item.priceId() : item.material().name();
        // Apply EzBoost discount boost (if active)
        double totalCost = pricingManager.estimateBulkTotal(priceKey, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.BUY);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        totalCost *= getBuyPriceMultiplier(player);
        totalCost *= getTeamBuyMultiplier(player);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        if (totalCost <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidBuyPrice());
        }

        if (item.delivery() == DeliveryType.ITEM) {
            if (!hasInventorySpace(player, item.material(), amount)) {
                return ShopTransactionResult.failure(errorMessages.noInventorySpace());
            }
        }

        if (economy.getBalance(player) < totalCost) {
            return ShopTransactionResult.failure(errorMessages.cannotAfford());
        }

        EconomyResponse response = economy.withdrawPlayer(player, totalCost);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        List<ItemStack> leftovers = List.of();
        if (item.delivery() == DeliveryType.ITEM) {
            leftovers = giveItems(player, item.material(), amount);
            handleLeftoverItems(player, leftovers);
        }
        pricingManager.handlePurchase(priceKey, amount);
        ShopTransactionResult result = ShopTransactionResult.success(successMessages.purchase(amount,
                ChatColor.AQUA + friendlyMaterialName(item.material()), formatCurrency(totalCost)));
        if (hookService != null && item != null && item.delivery() != DeliveryType.NONE && item.buyCommands() != null && !item.buyCommands().isEmpty()) {
            java.util.Map<String, String> tokens = new java.util.HashMap<>();
            tokens.put("amount", String.valueOf(amount));
            tokens.put("item", item.id());
            tokens.put("material", item.material().name());
            tokens.put("display", item.display() != null ? item.display().displayName() : "");
            tokens.put("price", item.price() != null ? formatCurrency(item.price().buyPrice()) : "");
            tokens.put("total", formatCurrency(totalCost));
            hookService.executeHooks(player, item.buyCommands(), item.commandsRunAsConsole() == null ? true : item.commandsRunAsConsole(), tokens);
            org.bukkit.Bukkit.getPluginManager().callEvent(new com.skyblockexp.ezshops.event.ShopPurchaseEvent(player, new ItemStack(item.material(), Math.max(1, amount)), amount, totalCost));
        }
        return result;
    }

    public ShopTransactionResult sell(Player player, Material material, int amount) {
        // Check daily sell limit for SMP mode
        java.lang.Integer limit = getDailySellLimit(player);
        if (limit != null) {
            long soldToday = getSoldsToday(player);
            long remaining = limit - soldToday;
            if (remaining <= 0) {
                return ShopTransactionResult.failure("§cYou have reached your daily sell limit of " + limit + " items.");
            }
            if (amount > remaining) {
                return ShopTransactionResult.failure("§cYou can only sell " + remaining + " more items today (daily limit: " + limit + ").");
            }
        }

        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_SELL)) {
            return ShopTransactionResult.failure(errorMessages.noSellPermission());
        }

        if (amount <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        // If the material is part of a rotation but not currently visible, reject the trade.
        if (!pricingManager.isVisibleInMenu(material) && pricingManager.isPartOfRotation(material)) {
            return ShopTransactionResult.failure(errorMessages.notInRotation());
        }

        ShopPrice price = pricingManager.getPrice(material).orElse(null);
        if (price == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (!price.canSell()) {
            return ShopTransactionResult.failure(errorMessages.notSellable());
        }

        double totalGain = pricingManager.estimateBulkTotal(material, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.SELL);
        totalGain = EconomyUtils.normalizeCurrency(totalGain);
        totalGain *= getSellPriceMultiplier(player);
        totalGain *= getTeamSellMultiplier(player);
        if (totalGain <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidSellPrice());
        }

        int sellableAmount = countMaterial(player, material);
        if (sellableAmount < amount) {
            return ShopTransactionResult.failure(errorMessages.insufficientItems());
        }

        removeItems(player, material, amount);
        EconomyResponse response = economy.depositPlayer(player, totalGain);
        if (!response.transactionSuccess()) {
            List<ItemStack> leftovers = giveItems(player, material, amount);
            handleLeftoverItems(player, leftovers);
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        recordSolds(player, amount);
        pricingManager.handleSale(material, amount);
        doTreasurySplit(player, totalGain);
        publishSaleEvent(player, material, amount, totalGain);
        ShopTransactionResult result = ShopTransactionResult.success(successMessages.sale(amount,
                ChatColor.AQUA + friendlyMaterialName(material), formatCurrency(totalGain)));
        return result;
    }

    private java.lang.Integer getDailySellLimit(Player player) {
        if (player == null) return null;
        org.bukkit.plugin.Plugin plugin = player.getServer().getPluginManager().getPlugin("EzShops");
        if (plugin == null) return null;
        
        // Check if daily sell limits are enabled
        boolean enabled = plugin.getConfig().getBoolean("daily-sell-limits.enabled", true);
        if (!enabled) return null;
        
        String gameMode = plugin.getConfig().getString("game-mode", "prison");
        
        // Try new array format first
        java.util.List<?> limitsList = plugin.getConfig().getList("daily-sell-limits.limits", new java.util.ArrayList<>());
        if (limitsList != null && !limitsList.isEmpty()) {
            for (Object entry : limitsList) {
                if (entry instanceof org.bukkit.configuration.ConfigurationSection) {
                    org.bukkit.configuration.ConfigurationSection section = (org.bukkit.configuration.ConfigurationSection) entry;
                    String mode = section.getString("mode", "");
                    if (mode != null && mode.equalsIgnoreCase(gameMode)) {
                        return section.getInt("limit", -1);
                    }
                }
            }
            return null;
        }
        
        // Fallback to legacy string format for backward compatibility
        String limitsConfig = plugin.getConfig().getString("daily-sell-limits", "");
        if (limitsConfig != null && !limitsConfig.isEmpty()) {
            for (String entry : limitsConfig.split(",")) {
                String[] parts = entry.trim().split(":");
                if (parts.length == 2) {
                    String mode = parts[0].trim();
                    if (mode.equalsIgnoreCase(gameMode)) {
                        try {
                            return Integer.parseInt(parts[1].trim());
                        } catch (NumberFormatException ignored) {}
                    }
                }
            }
        }
        return null;
    }

    private long getSoldsToday(Player player) {
        java.io.File dataFile = new java.io.File(player.getServer().getPluginManager().getPlugin("EzShops").getDataFolder(), 
                "daily-sells/" + player.getUniqueId() + ".yml");
        if (!dataFile.exists()) return 0L;
        
        org.bukkit.configuration.file.YamlConfiguration config = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(dataFile);
        String today = java.time.LocalDate.now().toString();
        return config.getLong(today, 0L);
    }

    /** Fires a {@link com.skyblockexp.ezshops.event.ShopSaleEvent} so transactions are persisted and observable. */
    private void publishSaleEvent(Player player, Material material, int amount, double total) {
        org.bukkit.Bukkit.getPluginManager().callEvent(new com.skyblockexp.ezshops.event.ShopSaleEvent(
                player, new ItemStack(material, 1), amount, total));
    }

    private void recordSolds(Player player, int amount) {
        org.bukkit.plugin.Plugin plugin = player.getServer().getPluginManager().getPlugin("EzShops");
        if (plugin == null) return;
        
        java.io.File dataDir = new java.io.File(plugin.getDataFolder(), "daily-sells");
        if (!dataDir.exists()) dataDir.mkdirs();
        
        java.io.File dataFile = new java.io.File(dataDir, player.getUniqueId() + ".yml");
        org.bukkit.configuration.file.YamlConfiguration config = dataFile.exists() 
                ? org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(dataFile) 
                : new org.bukkit.configuration.file.YamlConfiguration();
        
        String today = java.time.LocalDate.now().toString();
        long current = config.getLong(today, 0L);
        config.set(today, current + amount);
        
        try {
            config.save(dataFile);
        } catch (java.io.IOException ignored) {}
    }

    /**
     * Sells {@code amount} of {@code material} on behalf of {@code player} without checking or removing
     * items from the player's own inventory. Use this when the items have already been removed from an
     * external inventory (e.g. the Quick Sell GUI) before calling this method.
     *
     * <p>Unlike {@link #sell(Player, Material, int)}, this method does <em>not</em> apply the rotation
     * restriction. The Quick Sell GUI accepts any item that has a configured sell price, regardless of
     * which rotation option is currently active.</p>
     */
    public ShopTransactionResult sellDirect(Player player, Material material, int amount) {
        // Check daily sell limit for SMP mode
        java.lang.Integer limit = getDailySellLimit(player);
        if (limit != null) {
            long soldToday = getSoldsToday(player);
            long remaining = limit - soldToday;
            if (remaining <= 0) {
                return ShopTransactionResult.failure("§cYou have reached your daily sell limit of " + limit + " items.");
            }
            if (amount > remaining) {
                return ShopTransactionResult.failure("§cYou can only sell " + remaining + " more items today (daily limit: " + limit + ").");
            }
        }

        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_SELL)) {
            return ShopTransactionResult.failure(errorMessages.noSellPermission());
        }

        if (amount <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        ShopPrice price = pricingManager.getPrice(material).orElse(null);
        if (price == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (!price.canSell()) {
            return ShopTransactionResult.failure(errorMessages.notSellable());
        }

        double totalGain = pricingManager.estimateBulkTotal(material, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.SELL);
        totalGain = EconomyUtils.normalizeCurrency(totalGain);
        totalGain *= getSellPriceMultiplier(player);
        totalGain *= getTeamSellMultiplier(player);
        if (totalGain <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidSellPrice());
        }

        // Items are already outside the player's inventory — skip countMaterial / removeItems.
        EconomyResponse response = economy.depositPlayer(player, totalGain);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        recordSolds(player, amount);
        pricingManager.handleSale(material, amount);
        doTreasurySplit(player, totalGain);
        publishSaleEvent(player, material, amount, totalGain);
        return ShopTransactionResult.success(successMessages.sale(amount,
                ChatColor.AQUA + friendlyMaterialName(material), formatCurrency(totalGain)));
    }

    public ShopTransactionResult sell(Player player, com.skyblockexp.ezshops.shop.ShopMenuLayout.Item item, int amount) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_SELL)) {
            return ShopTransactionResult.failure(errorMessages.noSellPermission());
        }

        if (item == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (amount <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        ShopPrice price = item.priceId() != null ? pricingManager.getPrice(item.priceId()).orElse(item.price()) : item.price();
        if (price == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (!price.canSell()) {
            return ShopTransactionResult.failure(errorMessages.notSellable());
        }

        String priceKey = item.priceId() != null ? item.priceId() : item.material().name();
        double totalGain = pricingManager.estimateBulkTotal(priceKey, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.SELL);
        totalGain = EconomyUtils.normalizeCurrency(totalGain);
        totalGain *= getSellPriceMultiplier(player);
        totalGain *= getTeamSellMultiplier(player);
        if (totalGain <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidSellPrice());
        }

        if (item.delivery() != DeliveryType.COMMAND) {
            int sellableAmount = countMaterial(player, item.material());
            if (sellableAmount < amount) {
                return ShopTransactionResult.failure(errorMessages.insufficientItems());
            }
            removeItems(player, item.material(), amount);
        }

        EconomyResponse response = economy.depositPlayer(player, totalGain);
        if (!response.transactionSuccess()) {
            if (item.delivery() != DeliveryType.COMMAND) {
                List<ItemStack> leftovers = giveItems(player, item.material(), amount);
                handleLeftoverItems(player, leftovers);
            }
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        pricingManager.handleSale(priceKey, amount);
        recordSolds(player, amount);
        doTreasurySplit(player, totalGain);
        ShopTransactionResult result = ShopTransactionResult.success(successMessages.sale(amount,
                ChatColor.AQUA + friendlyMaterialName(item.material()), formatCurrency(totalGain)));
        if (hookService != null && item != null) {
            java.util.Map<String, String> tokens = new java.util.HashMap<>();
            tokens.put("amount", String.valueOf(amount));
            tokens.put("item", item.id());
            tokens.put("material", item.material().name());
            tokens.put("display", item.display() != null ? item.display().displayName() : "");
            tokens.put("price", item.price() != null ? formatCurrency(item.price().sellPrice()) : "");
            tokens.put("total", formatCurrency(totalGain));
            hookService.executeHooks(player, item.sellCommands(), item.sellCommandsRunAsConsole() == null ? true : item.sellCommandsRunAsConsole(), tokens);
            org.bukkit.Bukkit.getPluginManager().callEvent(new com.skyblockexp.ezshops.event.ShopSaleEvent(player, new ItemStack(item.material(), Math.max(1, amount)), amount, totalGain));
        }
        return result;
    }

    public ShopTransactionResult sellInventory(Player player) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_SELL)) {
            return ShopTransactionResult.failure(errorMessages.noSellPermission());
        }

        PlayerInventory inventory = player.getInventory();
        Map<Material, Integer> soldAmounts = new EnumMap<>(Material.class);
        Map<Material, Double> rawTotals = new EnumMap<>(Material.class);
        double totalGain = 0.0D;

        for (ItemStack stack : inventory.getStorageContents()) {
            if (stack == null || stack.getType() == Material.AIR || shouldIgnoreItem(stack)) {
                continue;
            }

            Material material = stack.getType();
            // Skip materials that are part of a rotation but not visible in the current menu rotation
            if (!pricingManager.isVisibleInMenu(material) && pricingManager.isPartOfRotation(material)) {
                continue;
            }
            ShopPrice price = pricingManager.getPrice(material).orElse(null);
            if (price == null || !price.canSell()) {
                continue;
            }

            double unitPrice = price.sellPrice();
            if (unitPrice <= 0) {
                continue;
            }

            int amount = stack.getAmount();
            if (amount <= 0) {
                continue;
            }

            soldAmounts.merge(material, amount, Integer::sum);
            // use estimator so progressive dynamic pricing is accounted for per material
            double stackTotal = pricingManager.estimateBulkTotal(material, amount, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.SELL);
            totalGain += stackTotal;
            rawTotals.merge(material, stackTotal, Double::sum);
        }

        if (soldAmounts.isEmpty()) {
            return ShopTransactionResult.failure(errorMessages.noSellableItems());
        }

        // Check daily sell limit for SMP mode
        Integer limit = getDailySellLimit(player);
        if (limit != null) {
            long totalSold = soldAmounts.values().stream().mapToLong(Integer::longValue).sum();
            long soldToday = getSoldsToday(player);
            long remaining = limit - soldToday;
            if (remaining <= 0) {
                return ShopTransactionResult.failure("§cYou have reached your daily sell limit of " + limit + " items.");
            }
            if (totalSold > remaining) {
                return ShopTransactionResult.failure("§cYou can only sell " + remaining + " more items today (daily limit: " + limit + ").");
            }
        }

        final double rawTotal = totalGain;
        totalGain = EconomyUtils.normalizeCurrency(totalGain);
        totalGain *= getSellPriceMultiplier(player);
        totalGain *= getTeamSellMultiplier(player);
        if (totalGain <= 0) {
            return ShopTransactionResult.failure(errorMessages.noSellablePrices());
        }

        for (Map.Entry<Material, Integer> entry : soldAmounts.entrySet()) {
            removeItems(player, entry.getKey(), entry.getValue());
        }

        EconomyResponse response = economy.depositPlayer(player, totalGain);
        if (!response.transactionSuccess()) {
            List<ItemStack> leftovers = new ArrayList<>();
            for (Map.Entry<Material, Integer> entry : soldAmounts.entrySet()) {
                leftovers.addAll(giveItems(player, entry.getKey(), entry.getValue()));
            }
            handleLeftoverItems(player, leftovers);
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        for (Map.Entry<Material, Integer> entry : soldAmounts.entrySet()) {
            pricingManager.handleSale(entry.getKey(), entry.getValue());
        }
        long totalSold = soldAmounts.values().stream().mapToLong(Integer::longValue).sum();
        recordSolds(player, (int) totalSold);
        doTreasurySplit(player, totalGain);
        final double scale = rawTotal > 0 ? totalGain / rawTotal : 0.0D;
        for (Map.Entry<Material, Integer> entry : soldAmounts.entrySet()) {
            double share = rawTotals.getOrDefault(entry.getKey(), 0.0D) * scale;
            publishSaleEvent(player, entry.getKey(), entry.getValue(), share);
        }

        String soldItems = formatSoldInventorySummary(soldAmounts);
        return ShopTransactionResult.success(successMessages.sellInventory(soldItems, formatCurrency(totalGain)));
    }

    /** Sellable items found in a container, collected before anything is removed. */
    private static final class ContainerQuote {
        private final Map<Material, Integer> amounts = new EnumMap<>(Material.class);
        private final Map<Material, Double> rawTotals = new EnumMap<>(Material.class);
        private final List<Integer> slots = new ArrayList<>();
        private double total;
        private long itemCount;
    }

    /**
     * Sells every sellable item inside {@code container} on behalf of {@code player}.
     *
     * <p>Uses the same pricing, permission, daily-limit, boost and event rules as
     * {@link #sellInventory(Player)}. Nothing is removed unless the deposit succeeds.
     *
     * @param player     the seller who receives the money
     * @param container  the inventory to sell from; only sold slots are modified
     * @param multiplier additional price multiplier (non-finite or non-positive values are treated as 1.0)
     * @return a typed result describing what happened
     */
    public ContainerSaleResult sellContainer(Player player, Inventory container, double multiplier) {
        if (player == null || container == null) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.NOTHING_SELLABLE, errorMessages.noSellableItems());
        }
        if (economy == null) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.NO_ECONOMY, errorMessages.noEconomy());
        }
        if (!player.hasPermission(PERMISSION_SELL)) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.NO_PERMISSION, errorMessages.noSellPermission());
        }

        final ItemStack[] contents = container.getContents();
        final ContainerQuote quote = quoteContainer(contents);
        if (quote.amounts.isEmpty()) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.NOTHING_SELLABLE, errorMessages.noSellableItems());
        }

        final String limitMessage = dailyLimitMessage(player, quote.itemCount);
        if (limitMessage != null) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.DAILY_LIMIT, limitMessage);
        }

        final double safeMultiplier = Double.isFinite(multiplier) && multiplier > 0.0D ? multiplier : 1.0D;
        final double rawTotal = quote.total;
        double totalGain = EconomyUtils.normalizeCurrency(rawTotal);
        totalGain *= getSellPriceMultiplier(player) * getTeamSellMultiplier(player) * safeMultiplier;
        if (totalGain <= 0) {
            return ContainerSaleResult.failure(ContainerSaleResult.Status.NOTHING_SELLABLE, errorMessages.noSellablePrices());
        }

        final ItemStack[] backup = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            backup[i] = contents[i] == null ? null : contents[i].clone();
        }
        for (int slot : quote.slots) {
            container.setItem(slot, null);
        }

        final EconomyResponse response = economy.depositPlayer(player, totalGain);
        if (!response.transactionSuccess()) {
            container.setContents(backup);
            return ContainerSaleResult.failure(ContainerSaleResult.Status.TRANSACTION_FAILED,
                    errorMessages.transactionFailed(response.errorMessage));
        }

        finishContainerSale(player, quote, rawTotal, totalGain);
        return ContainerSaleResult.sold(totalGain, (int) Math.min(Integer.MAX_VALUE, quote.itemCount),
                formatSoldInventorySummary(quote.amounts));
    }

    private ContainerQuote quoteContainer(ItemStack[] contents) {
        final ContainerQuote quote = new ContainerQuote();
        for (int slot = 0; slot < contents.length; slot++) {
            final ItemStack stack = contents[slot];
            if (stack == null || stack.getType() == Material.AIR || stack.getAmount() <= 0 || shouldIgnoreItem(stack)) {
                continue;
            }
            final Material material = stack.getType();
            if (!pricingManager.isVisibleInMenu(material) && pricingManager.isPartOfRotation(material)) {
                continue;
            }
            final ShopPrice price = pricingManager.getPrice(material).orElse(null);
            if (price == null || !price.canSell() || price.sellPrice() <= 0) {
                continue;
            }
            final double stackTotal = pricingManager.estimateBulkTotal(material, stack.getAmount(),
                    com.skyblockexp.ezshops.gui.shop.ShopTransactionType.SELL);
            quote.amounts.merge(material, stack.getAmount(), Integer::sum);
            quote.rawTotals.merge(material, stackTotal, Double::sum);
            quote.slots.add(slot);
            quote.total += stackTotal;
            quote.itemCount += stack.getAmount();
        }
        return quote;
    }

    /** Returns a failure message when selling {@code itemCount} items would exceed the daily limit, else null. */
    private String dailyLimitMessage(Player player, long itemCount) {
        final Integer limit = getDailySellLimit(player);
        if (limit == null) {
            return null;
        }
        final long remaining = limit - getSoldsToday(player);
        if (remaining <= 0) {
            return "§cYou have reached your daily sell limit of " + limit + " items.";
        }
        if (itemCount > remaining) {
            return "§cYou can only sell " + remaining + " more items today (daily limit: " + limit + ").";
        }
        return null;
    }

    private void finishContainerSale(Player player, ContainerQuote quote, double rawTotal, double totalGain) {
        for (Map.Entry<Material, Integer> entry : quote.amounts.entrySet()) {
            pricingManager.handleSale(entry.getKey(), entry.getValue());
        }
        recordSolds(player, (int) Math.min(Integer.MAX_VALUE, quote.itemCount));
        doTreasurySplit(player, totalGain);
        final double scale = rawTotal > 0 ? totalGain / rawTotal : 0.0D;
        for (Map.Entry<Material, Integer> entry : quote.amounts.entrySet()) {
            final double share = quote.rawTotals.getOrDefault(entry.getKey(), 0.0D) * scale;
            publishSaleEvent(player, entry.getKey(), entry.getValue(), share);
        }
    }

    public ShopTransactionResult buyMinionCrateKey(Player player, double unitPrice, int quantity) {
        return purchaseCustomItem(player, unitPrice, quantity, Material.TRIPWIRE_HOOK,
                customItemMessages.minionCrateName(), customItemMessages.minionCrateLore());
    }

    public ShopTransactionResult buyVoteCrateKey(Player player, double unitPrice, int quantity) {
        return purchaseCustomItem(player, unitPrice, quantity, Material.TRIPWIRE_HOOK,
                customItemMessages.voteCrateName(), customItemMessages.voteCrateLore());
    }

    public ShopTransactionResult buySpawner(Player player, EntityType entityType, double unitPrice, int quantity) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }

        if (entityType == null) {
            return ShopTransactionResult.failure(errorMessages.invalidSpawner());
        }

        if (quantity <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        // Apply EzBoost discount boost (if active)
        double totalCost = EconomyUtils.normalizeCurrency(unitPrice * quantity);
        totalCost *= getBuyPriceMultiplier(player);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        if (totalCost <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidCustomPrice());
        }

        if (economy.getBalance(player) < totalCost) {
            return ShopTransactionResult.failure(errorMessages.cannotAfford());
        }

        ItemStack template = spawnerCache.computeIfAbsent(entityType, this::createSpawnerItem);
        IntFunction<ItemStack> spawnerFactory = count -> {
            ItemStack stack = template.clone();
            stack.setAmount(count);
            return stack;
        };
        if (!hasInventorySpace(player, spawnerFactory, quantity)) {
            return ShopTransactionResult.failure(errorMessages.noInventorySpace());
        }

        EconomyResponse response = economy.withdrawPlayer(player, totalCost);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        List<ItemStack> leftovers = giveSpawner(player, spawnerFactory, quantity);
        handleLeftoverItems(player, leftovers);
        String friendlyName = friendlyEntityName(entityType);
        return ShopTransactionResult.success(
                successMessages.spawnerPurchase(quantity, ChatColor.AQUA + friendlyName, formatCurrency(totalCost)));
    }

    public ShopTransactionResult buySpawner(Player player, com.skyblockexp.ezshops.shop.ShopMenuLayout.Item item, int quantity) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }

        if (item == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (item.type() != com.skyblockexp.ezshops.shop.ShopMenuLayout.ItemType.SPAWNER) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        EntityType entityType = item.spawnerEntity();
        if (entityType == null) {
            return ShopTransactionResult.failure(errorMessages.invalidSpawner());
        }

        if (quantity <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        ShopPrice price = item.price();
        if (price == null || !price.canBuy()) {
            return ShopTransactionResult.failure(errorMessages.notBuyable());
        }

        double unitPrice = price.buyPrice();
        if (unitPrice <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidCustomPrice());
        }

        // Delegate core purchase logic to existing method which handles economy and item delivery
        ShopTransactionResult base = buySpawner(player, entityType, unitPrice, quantity);
        if (!base.success()) return base;

        String priceKey = item.priceId() != null ? item.priceId() : item.material().name();
        pricingManager.handlePurchase(priceKey, quantity);
        ItemStack purchased = createSpawnerItem(entityType);
        purchased.setAmount(Math.max(1, quantity));
        double eventTotal = pricingManager.estimateBulkTotal(priceKey, quantity, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.BUY);
        if (hookService != null && item.delivery() != DeliveryType.NONE && item.buyCommands() != null && !item.buyCommands().isEmpty()) {
            java.util.Map<String, String> tokens = new java.util.HashMap<>();
            tokens.put("amount", String.valueOf(quantity));
            tokens.put("item", item.id());
            tokens.put("material", item.material().name());
            tokens.put("display", item.display() != null ? item.display().displayName() : "");
            tokens.put("price", item.price() != null ? formatCurrency(item.price().buyPrice()) : "");
            tokens.put("total", formatCurrency(eventTotal));
            hookService.executeHooks(player, item.buyCommands(), item.commandsRunAsConsole() == null ? true : item.commandsRunAsConsole(), tokens);
        }
        org.bukkit.Bukkit.getPluginManager().callEvent(new com.skyblockexp.ezshops.event.ShopPurchaseEvent(player, purchased, quantity, eventTotal));
        return base;
    }

    public ShopTransactionResult buyEnchantedBook(Player player, ShopMenuLayout.Item item, int quantity) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }

        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }

        if (item == null) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (item.material() != Material.ENCHANTED_BOOK) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        if (quantity <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        Map<Enchantment, Integer> enchantments = item.enchantments();
        if (enchantments == null || enchantments.isEmpty()) {
            return ShopTransactionResult.failure(errorMessages.notConfigured());
        }

        ShopPrice price = item.price();
        if (price == null || !price.canBuy()) {
            return ShopTransactionResult.failure(errorMessages.notBuyable());
        }

        double unitPrice = price.buyPrice();
        if (unitPrice <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidCustomPrice());
        }

        // Apply EzBoost discount boost (if active)
        double totalCost = EconomyUtils.normalizeCurrency(unitPrice * quantity);
        totalCost *= getBuyPriceMultiplier(player);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        if (totalCost <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidCustomPrice());
        }

        String bookName = formatEnchantedBookName(enchantments);
        String displayName = bookName.isEmpty() ? null : ChatColor.LIGHT_PURPLE + bookName;

        IntFunction<ItemStack> bookFactory = count -> {
            ItemStack book = createEnchantedBook(enchantments, displayName);
            book.setAmount(Math.max(1, Math.min(book.getMaxStackSize(), count)));
            return book;
        };

        if (!hasInventorySpace(player, bookFactory, quantity)) {
            return ShopTransactionResult.failure(errorMessages.noInventorySpace());
        }

        if (economy.getBalance(player) < totalCost) {
            return ShopTransactionResult.failure(errorMessages.cannotAfford());
        }

        EconomyResponse response = economy.withdrawPlayer(player, totalCost);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        List<ItemStack> leftovers = giveItems(player, bookFactory, quantity);
        handleLeftoverItems(player, leftovers);

        String friendlyName = bookName.isEmpty() ? friendlyMaterialName(item.material()) : bookName;
        String priceKey = item.priceId() != null ? item.priceId() : item.material().name();
        pricingManager.handlePurchase(priceKey, quantity);
        ShopTransactionResult result = ShopTransactionResult.success(successMessages.purchase(quantity,
            ChatColor.AQUA + friendlyName, formatCurrency(totalCost)));
        double eventTotal = pricingManager.estimateBulkTotal(priceKey, quantity, com.skyblockexp.ezshops.gui.shop.ShopTransactionType.BUY);
        if (hookService != null && item.delivery() != DeliveryType.NONE && item.buyCommands() != null && !item.buyCommands().isEmpty()) {
            java.util.Map<String, String> tokens = new java.util.HashMap<>();
            tokens.put("amount", String.valueOf(quantity));
            tokens.put("item", item.id());
            tokens.put("material", item.material().name());
            tokens.put("display", item.display() != null ? item.display().displayName() : "");
            tokens.put("price", item.price() != null ? formatCurrency(item.price().buyPrice()) : "");
            tokens.put("total", formatCurrency(eventTotal));
            hookService.executeHooks(player, item.buyCommands(), item.commandsRunAsConsole() == null ? true : item.commandsRunAsConsole(), tokens);
        }
        org.bukkit.Bukkit.getPluginManager().callEvent(new com.skyblockexp.ezshops.event.ShopPurchaseEvent(player, new ItemStack(item.material(), Math.max(1, quantity)), quantity, eventTotal));
        return result;
    }

    public String formatCurrency(double amount) {
        if (economy != null) {
            return economy.format(amount);
        }
        synchronized (CURRENCY_FORMAT) {
            return CURRENCY_FORMAT.format(amount);
        }
    }

    public static String friendlyMaterialName(Material material) {
        String name = material.name().toLowerCase(Locale.ENGLISH).replace('_', ' ');
        String[] parts = name.split(" ");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
            builder.append(' ');
        }
        if (builder.length() == 0) {
            return name;
        }
        builder.setLength(builder.length() - 1);
        return builder.toString();
    }

    private ShopTransactionResult purchaseCustomItem(Player player, double unitPrice, int quantity, Material material,
            String displayName, String loreLine) {
        if (economy == null) {
            return ShopTransactionResult.failure(errorMessages.noEconomy());
        }
        if (!player.hasPermission(PERMISSION_BUY)) {
            return ShopTransactionResult.failure(errorMessages.noBuyPermission());
        }
        if (quantity <= 0) {
            return ShopTransactionResult.failure(errorMessages.amountPositive());
        }

        // Apply EzBoost discount boost (if active)
        double totalCost = EconomyUtils.normalizeCurrency(unitPrice * quantity);
        totalCost *= getBuyPriceMultiplier(player);
        totalCost = EconomyUtils.normalizeCurrency(totalCost);
        if (totalCost <= 0) {
            return ShopTransactionResult.failure(errorMessages.invalidCustomPrice());
        }

        IntFunction<ItemStack> itemFactory = count -> {
            ItemStack custom = createCustomItem(material, displayName, loreLine);
            custom.setAmount(count);
            return custom;
        };
        if (!hasInventorySpace(player, itemFactory, quantity)) {
            return ShopTransactionResult.failure(errorMessages.noInventorySpace());
        }

        if (economy.getBalance(player) < totalCost) {
            return ShopTransactionResult.failure(errorMessages.cannotAfford());
        }

        EconomyResponse response = economy.withdrawPlayer(player, totalCost);
        if (!response.transactionSuccess()) {
            return ShopTransactionResult.failure(errorMessages.transactionFailed(response.errorMessage));
        }

        List<ItemStack> leftovers = giveItems(player, itemFactory, quantity);
        handleLeftoverItems(player, leftovers);
        return ShopTransactionResult.success(successMessages.purchase(quantity, displayName,
                formatCurrency(totalCost)));
    }

    private ItemStack createCustomItem(Material material, String displayName, String loreLine) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (displayName != null) {
                meta.setDisplayName(displayName);
            }
            if (loreLine != null && !loreLine.isEmpty()) {
                meta.setLore(java.util.List.of(loreLine));
            }
            item.setItemMeta(meta);
        }
        return item;
    }

    private boolean hasInventorySpace(Player player, Material material, int amount) {
        return hasInventorySpace(player, count -> new ItemStack(material, count), amount);
    }

    private boolean hasInventorySpace(Player player, IntFunction<ItemStack> itemFactory, int quantity) {
        if (quantity <= 0) {
            return true;
        }
        Inventory snapshot = cloneStorageInventory(player);
        int remaining = quantity;
        while (remaining > 0) {
            ItemStack stack = itemFactory.apply(remaining);
            if (stack == null || stack.getType() == Material.AIR) {
                return true;
            }
            int stackSize = Math.min(stack.getMaxStackSize(), remaining);
            stack.setAmount(stackSize);
            Map<Integer, ItemStack> leftovers = snapshot.addItem(stack);
            if (!leftovers.isEmpty()) {
                return false;
            }
            remaining -= stackSize;
        }
        return true;
    }

    private int countMaterial(Player player, Material material) {
        int total = 0;
        for (ItemStack stack : player.getInventory().getStorageContents()) {
            if (stack != null && stack.getType() == material && !shouldIgnoreItem(stack)) {
                total += stack.getAmount();
            }
        }
        return total;
    }

    private void removeItems(Player player, Material material, int amount) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        int remaining = amount;

        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack stack = contents[i];
            if (stack == null || stack.getType() != material || shouldIgnoreItem(stack)) {
                continue;
            }

            int toRemove = Math.min(stack.getAmount(), remaining);
            remaining -= toRemove;
            int newAmount = stack.getAmount() - toRemove;
            if (newAmount <= 0) {
                contents[i] = null;
            } else {
                stack.setAmount(newAmount);
                contents[i] = stack;
            }
        }

        inventory.setStorageContents(contents);
    }

    private boolean shouldIgnoreItem(ItemStack stack) {
        if (!ignoreItemsWithNBT || stack == null || !stack.hasItemMeta()) {
            return false;
        }

        ItemMeta meta = stack.getItemMeta();
        if (meta == null) {
            return false;
        }

        Set<String> keys = meta.getPersistentDataContainer().getKeys()
                .stream()
                .map(k -> k.getNamespace() + ":" + k.getKey())
                .collect(Collectors.toSet());

        if (keys.isEmpty()) {
            return false;
        }

        if ("off".equalsIgnoreCase(nbtFilterMode)) {
            return true;
        }

        if ("whitelist".equalsIgnoreCase(nbtFilterMode)) {
            for (String key : keys) {
                if (!nbtWhitelist.contains(key)) {
                    return true;
                }
            }
            return false;
        }

        if ("blacklist".equalsIgnoreCase(nbtFilterMode)) {
            for (String key : keys) {
                if (nbtBlacklist.contains(key)) {
                    return true;
                }
            }
            return false;
        }

        return true;
    }

    private List<ItemStack> giveItems(Player player, Material material, int amount) {
        return giveItems(player, count -> new ItemStack(material, count), amount);
    }

    private List<ItemStack> giveItems(Player player, IntFunction<ItemStack> itemFactory, int quantity) {
        List<ItemStack> leftovers = new ArrayList<>();
        if (quantity <= 0) {
            return leftovers;
        }
        PlayerInventory inventory = player.getInventory();
        int remaining = quantity;
        while (remaining > 0) {
            ItemStack stack = itemFactory.apply(remaining);
            if (stack == null || stack.getType() == Material.AIR) {
                break;
            }
            int stackSize = Math.min(stack.getMaxStackSize(), remaining);
            stack.setAmount(stackSize);
            Map<Integer, ItemStack> result = inventory.addItem(stack);
            if (!result.isEmpty()) {
                leftovers.addAll(result.values());
            }
            remaining -= stackSize;
        }
        return leftovers;
    }

    private List<ItemStack> giveSpawner(Player player, IntFunction<ItemStack> spawnerFactory, int quantity) {
        return giveItems(player, spawnerFactory, quantity);
    }

    private String formatSoldInventorySummary(Map<Material, Integer> soldAmounts) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<Material, Integer> entry : soldAmounts.entrySet()) {
            parts.add(ChatColor.AQUA + String.valueOf(entry.getValue()) + ChatColor.GREEN + "x " + ChatColor.AQUA
                    + friendlyMaterialName(entry.getKey()));
        }
        return String.join(ChatColor.GREEN + ", ", parts);
    }

    private void handleLeftoverItems(Player player, List<ItemStack> leftovers) {
        if (leftovers == null || leftovers.isEmpty()) {
            return;
        }
        for (ItemStack leftover : leftovers) {
            if (leftover == null || leftover.getType() == Material.AIR) {
                continue;
            }
            player.getWorld().dropItemNaturally(player.getLocation(), leftover.clone());
        }
        player.sendMessage(notificationMessages.inventoryLeftovers());
    }

    private Inventory cloneStorageInventory(Player player) {
        PlayerInventory inventory = player.getInventory();
        ItemStack[] contents = inventory.getStorageContents();
        Inventory snapshot = Bukkit.createInventory(null, contents.length);
        for (int i = 0; i < contents.length; i++) {
            ItemStack item = contents[i];
            snapshot.setItem(i, item == null ? null : item.clone());
        }
        return snapshot;
    }

    private ItemStack createEnchantedBook(Map<Enchantment, Integer> enchantments, String displayName) {
        ItemStack book = new ItemStack(Material.ENCHANTED_BOOK);
        ItemMeta meta = book.getItemMeta();
        if (meta instanceof EnchantmentStorageMeta storageMeta) {
            for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
                storageMeta.addStoredEnchant(entry.getKey(), entry.getValue(), true);
            }
            if (displayName != null && !displayName.isEmpty()) {
                storageMeta.setDisplayName(displayName);
            }
            book.setItemMeta(storageMeta);
            return book;
        }

        if (meta != null) {
            for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
                meta.addEnchant(entry.getKey(), entry.getValue(), true);
            }
            if (displayName != null && !displayName.isEmpty()) {
                meta.setDisplayName(displayName);
            }
            book.setItemMeta(meta);
        }
        return book;
    }

    private String formatEnchantedBookName(Map<Enchantment, Integer> enchantments) {
        if (enchantments == null || enchantments.isEmpty()) {
            return "";
        }

        List<String> parts = new ArrayList<>();
        for (Map.Entry<Enchantment, Integer> entry : enchantments.entrySet()) {
            String name = friendlyEnchantmentName(entry.getKey());
            String level = toRomanNumeral(Math.max(1, entry.getValue()));
            parts.add(name + " " + level);
        }
        return String.join(", ", parts) + " Book";
    }

    private String friendlyEnchantmentName(Enchantment enchantment) {
        if (enchantment == null) {
            return "";
        }
        String key = enchantment.getKey().getKey().toLowerCase(Locale.ENGLISH).replace('_', ' ');
        String[] parts = key.split(" ");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
            builder.append(' ');
        }
        if (builder.length() == 0) {
            return key;
        }
        builder.setLength(builder.length() - 1);
        return builder.toString();
    }

    private String toRomanNumeral(int number) {
        if (number <= 0) {
            return Integer.toString(number);
        }

        int[] values = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
        String[] numerals = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};
        int remaining = number;
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < values.length && remaining > 0; i++) {
            while (remaining >= values[i]) {
                builder.append(numerals[i]);
                remaining -= values[i];
            }
        }
        return builder.toString();
    }

    private ItemStack createSpawnerItem(EntityType entityType) {
        ItemStack item = new ItemStack(Material.SPAWNER);
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BlockStateMeta blockStateMeta) {
            if (blockStateMeta.getBlockState() instanceof CreatureSpawner spawner) {
                spawner.setSpawnedType(entityType);
                blockStateMeta.setBlockState(spawner);
            }
            blockStateMeta.setDisplayName(customItemMessages
                    .spawnerDisplayName(friendlyEntityName(entityType)));
            item.setItemMeta(blockStateMeta);
        }
        return item;
    }

    private String friendlyEntityName(EntityType entityType) {
        if (entityType == null) {
            return "";
        }
        String name = entityType.name().toLowerCase(Locale.ENGLISH).replace('_', ' ');
        String[] parts = name.split(" ");
        StringBuilder builder = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            builder.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                builder.append(part.substring(1));
            }
            builder.append(' ');
        }
        if (builder.length() == 0) {
            return name;
        }
        builder.setLength(builder.length() - 1);
        return builder.toString();
    }
}
