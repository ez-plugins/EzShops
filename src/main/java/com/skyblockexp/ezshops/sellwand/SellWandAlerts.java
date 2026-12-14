package com.skyblockexp.ezshops.sellwand;

/** Receives {@link SellWandAlert}s raised by {@link SellWandService}. */
@FunctionalInterface
public interface SellWandAlerts {

    /** An alert sink that ignores everything. */
    SellWandAlerts NONE = alert -> { };

    void raise(SellWandAlert alert);
}
