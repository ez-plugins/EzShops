package com.skyblockexp.ezshops;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;

import org.junit.jupiter.api.Test;

/** Regression test for #79: no Vault Economy provider must disable the plugin cleanly. */
public class EzShopsMissingEconomyProviderTest extends AbstractEzShopsTest {

    @Test
    void missingEconomyProvider_disablesPluginCleanly() {
        final EzShopsPlugin[] holder = new EzShopsPlugin[1];
        assertDoesNotThrow(() -> holder[0] = loadPlugin(EzShopsPlugin.class));
        // The provider lookup is retried on the first tick before giving up.
        assertDoesNotThrow(() -> server.getScheduler().performOneTick());
        assertFalse(holder[0].isEnabled(), "EzShops must disable itself when no Economy provider exists");
    }
}
