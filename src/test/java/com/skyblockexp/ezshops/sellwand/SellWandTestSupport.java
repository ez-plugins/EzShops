package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.shop.ContainerSaleResult;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

/** Shared builders for sell wand tests. */
final class SellWandTestSupport {

    static final String CONFIG = """
            sellwands:
              basic:
                material: BLAZE_ROD
                max-uses: 3
                multiplier: 2.0
                cooldown-seconds: 0
              forever:
                material: STICK
                max-uses: -1
                cooldown-seconds: 0
            """;

    private SellWandTestSupport() {
    }

    static SellWandConfiguration config(String yaml) {
        try {
            final YamlConfiguration parsed = new YamlConfiguration();
            parsed.loadFromString(yaml);
            return SellWandConfiguration.from(parsed, Logger.getAnonymousLogger());
        } catch (InvalidConfigurationException ex) {
            throw new IllegalStateException(ex);
        }
    }

    static SellWandService service(Path dir, SellWandAlerts alerts, boolean saleSucceeds) {
        final SellWandUsageStore store = new SellWandUsageStore(new File(dir.toFile(), "usage.yml"),
                Logger.getAnonymousLogger());
        return new SellWandService(new SellWandItems("ezshops"), store,
                (player, inventory, multiplier) -> saleSucceeds
                        ? ContainerSaleResult.sold(10.0D * multiplier, 3, "3x Stone")
                        : ContainerSaleResult.failure(ContainerSaleResult.Status.NOTHING_SELLABLE, ""),
                config(CONFIG), alerts);
    }

    /** Collects alerts for assertions. */
    static final class Recorder implements SellWandAlerts {
        final List<SellWandAlert> alerts = new ArrayList<>();

        @Override
        public void raise(SellWandAlert alert) {
            alerts.add(alert);
        }
    }
}
