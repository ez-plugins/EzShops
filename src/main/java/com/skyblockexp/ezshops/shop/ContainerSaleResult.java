package com.skyblockexp.ezshops.shop;

/**
 * Outcome of selling the contents of a container (for example with a sell wand).
 *
 * @param status    machine-readable outcome
 * @param total     money deposited to the seller (0 when nothing was sold)
 * @param itemsSold number of individual items removed from the container
 * @param summary   localized summary of the sold items (only set for {@link Status#SOLD})
 * @param message   localized failure message (only set for failures)
 */
public record ContainerSaleResult(Status status, double total, int itemsSold, String summary, String message) {

    /** Possible outcomes of a container sale. */
    public enum Status {
        SOLD,
        NOTHING_SELLABLE,
        NO_ECONOMY,
        NO_PERMISSION,
        DAILY_LIMIT,
        TRANSACTION_FAILED
    }

    public static ContainerSaleResult sold(double total, int itemsSold, String summary) {
        return new ContainerSaleResult(Status.SOLD, total, itemsSold, summary, "");
    }

    public static ContainerSaleResult failure(Status status, String message) {
        return new ContainerSaleResult(status, 0.0D, 0, "", message == null ? "" : message);
    }

    public boolean isSold() {
        return status == Status.SOLD;
    }
}
