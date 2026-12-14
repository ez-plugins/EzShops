package com.skyblockexp.ezshops.sellwand;

import com.skyblockexp.ezshops.shop.ContainerSaleResult;

/**
 * Outcome of using a sell wand on a container.
 *
 * @param status              what happened
 * @param sale                the container sale (only meaningful for {@link Status#SOLD} and {@link Status#SALE_FAILED})
 * @param usesLeft            uses left after this use, {@link SellWandType#UNLIMITED} for unlimited wands
 * @param cooldownRemainingMs remaining cooldown for {@link Status#COOLDOWN}, otherwise 0
 */
public record SellWandUseResult(Status status, ContainerSaleResult sale, int usesLeft, long cooldownRemainingMs) {

    /** Possible outcomes of a sell wand use. */
    public enum Status {
        SOLD,
        NOT_A_WAND,
        INVALID_WAND,
        UNKNOWN_TYPE,
        DISABLED,
        COOLDOWN,
        SALE_FAILED
    }

    public static SellWandUseResult of(Status status) {
        return new SellWandUseResult(status, null, 0, 0L);
    }

    /** True when the sale succeeded and the wand has no uses left, so the caller must remove the item. */
    public boolean wandBroke() {
        return status == Status.SOLD && usesLeft == 0;
    }
}
