package com.skyblockexp.ezshops.shop;

import com.skyblockexp.ezshops.event.ShopPurchaseEvent;
import com.skyblockexp.ezshops.event.ShopSaleEvent;
import com.skyblockexp.ezshops.event.ShopTransactionEvent;
import com.skyblockexp.ezshops.repository.transaction.TransactionRecord;
import com.skyblockexp.ezshops.repository.transaction.TransactionRepository;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.ItemStack;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Listens to in-game shop transactions and persists them via a repository. */
public final class ShopTransactionPersistenceListener implements Listener {

    private static final Logger LOGGER = Logger.getLogger("EzShops");

    private final TransactionRepository repository;

    public ShopTransactionPersistenceListener(TransactionRepository repository) {
        this.repository = repository;
    }

    /** Records the item type only; the traded quantity is stored in the record's amount. */
    private static ItemStack singleItem(ItemStack item) {
        if (item == null) {
            return null;
        }
        ItemStack copy = item.clone();
        copy.setAmount(1);
        return copy;
    }

    @EventHandler
    public void onSale(ShopSaleEvent ev) {
        persist(TransactionRecord.Type.SALE, ev);
    }

    @EventHandler
    public void onPurchase(ShopPurchaseEvent ev) {
        persist(TransactionRecord.Type.PURCHASE, ev);
    }

    private void persist(TransactionRecord.Type type, ShopTransactionEvent ev) {
        try {
            YamlConfiguration c = new YamlConfiguration();
            c.set("item", singleItem(ev.getItem()));
            TransactionRecord rec = new TransactionRecord(System.currentTimeMillis(), type,
                    ev.getPlayer() != null ? ev.getPlayer().getUniqueId() : null,
                    c.saveToString(), ev.getAmount(), ev.getTotal());
            repository.record(rec);
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Failed to record " + type + " transaction: " + ex.getMessage());
            LOGGER.log(Level.FINE, "Transaction recording failure details", ex);
        }
    }
}
