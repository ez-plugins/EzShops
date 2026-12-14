package com.skyblockexp.ezshops.sellwand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.skyblockexp.ezshops.AbstractEzShopsTest;
import java.util.logging.Logger;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SellWandConfigurationTest extends AbstractEzShopsTest {

    private static SellWandConfiguration parse(String yaml) throws InvalidConfigurationException {
        final YamlConfiguration config = new YamlConfiguration();
        config.loadFromString(yaml);
        return SellWandConfiguration.from(config, Logger.getAnonymousLogger());
    }

    @Test
    void parsesMultipleTypesWithDifferentLimits() throws Exception {
        final SellWandConfiguration config = parse("""
                sellwands:
                  Basic:
                    material: BLAZE_ROD
                    max-uses: 50
                    multiplier: 1.5
                    cooldown-seconds: 2
                  forever:
                    material: STICK
                    max-uses: -1
                """);
        assertEquals(2, config.types().size());
        assertEquals(50, config.type("basic").orElseThrow().maxUses());
        assertEquals(1.5D, config.type("BASIC").orElseThrow().multiplier());
        assertEquals(2000L, config.type("basic").orElseThrow().cooldownMillis());
        assertTrue(config.type("forever").orElseThrow().isUnlimited());
    }

    @Test
    void clampsUnsafeValues() throws Exception {
        final SellWandConfiguration config = parse("""
                sellwands:
                  huge:
                    material: STICK
                    max-uses: 2000000000
                    multiplier: 99999
                    cooldown-seconds: 999999
                  tiny:
                    material: STICK
                    max-uses: 0
                    multiplier: -4
                    cooldown-seconds: -1
                """);
        final SellWandType huge = config.type("huge").orElseThrow();
        assertEquals(SellWandConfiguration.MAX_USES_LIMIT, huge.maxUses());
        assertEquals(SellWandConfiguration.MAX_MULTIPLIER, huge.multiplier());
        assertEquals(3_600_000L, huge.cooldownMillis());
        final SellWandType tiny = config.type("tiny").orElseThrow();
        assertEquals(1, tiny.maxUses());
        assertEquals(SellWandConfiguration.MIN_MULTIPLIER, tiny.multiplier());
        assertEquals(0L, tiny.cooldownMillis());
    }

    @Test
    void skipsInvalidTypesAndUsesDefaultContainers() throws Exception {
        final SellWandConfiguration config = parse("""
                sellwands:
                  "bad id":
                    material: STICK
                  nomat:
                    material: NOT_A_MATERIAL
                  ok:
                    material: STICK
                """);
        assertEquals(1, config.types().size());
        assertTrue(config.type("ok").isPresent());
        assertTrue(config.isAllowedContainer(Material.CHEST));
        assertTrue(config.isAllowedContainer(Material.BARREL));
        assertFalse(config.isAllowedContainer(Material.STONE));
    }

    @Test
    void nullSectionIsDisabled() {
        assertFalse(SellWandConfiguration.from(null, Logger.getAnonymousLogger()).isEnabled());
    }
}
