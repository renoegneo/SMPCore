package com.maxut.smpcore.buyer;

import java.math.BigDecimal;
import java.math.RoundingMode;

public final class SaleCalculator {
    public enum Click {
        BATCH,
        SINGLE
    }

    public enum Status {
        READY,
        NO_ITEMS,
        NOT_ENOUGH_ITEMS,
        LIMIT_REACHED,
        PRICE_TOO_LOW
    }

    public record Quote(Status status, int itemCount, int required, int available,
                        int remainingLimit, BigDecimal payment) {
        public int availableAfterSale() {
            return available - itemCount;
        }

        public boolean canSell() {
            return status == Status.READY;
        }
    }

    private SaleCalculator() {}

    public static Quote calculate(Offer offer, int available, int remainingLimit, Click click) {
        int quantity = click == Click.BATCH ? offer.amount() : 1;
        int safeAvailable = Math.max(0, available);
        int safeLimit = Math.max(0, remainingLimit);

        if (safeAvailable < quantity) {
            return quote(Status.NOT_ENOUGH_ITEMS, 0, quantity, safeAvailable, safeLimit, BigDecimal.ZERO);
        }
        if (safeLimit < quantity) {
            return quote(Status.LIMIT_REACHED, 0, quantity, safeAvailable, safeLimit, BigDecimal.ZERO);
        }

        BigDecimal payment = click == Click.BATCH
                ? offer.price().setScale(2, RoundingMode.DOWN)
                : offer.price().divide(BigDecimal.valueOf(offer.amount()), 2, RoundingMode.DOWN);
        if (payment.signum() <= 0) {
            return quote(Status.PRICE_TOO_LOW, 0, quantity, safeAvailable, safeLimit, BigDecimal.ZERO);
        }
        return quote(Status.READY, quantity, quantity, safeAvailable, safeLimit, payment);
    }

    public static int defaultLimit(int maxStackSize) {
        if (maxStackSize <= 0) return 0;
        return Math.multiplyExact(27, maxStackSize);
    }

    private static Quote quote(Status status, int itemCount, int required, int available,
                               int remainingLimit, BigDecimal payment) {
        return new Quote(status, itemCount, required, available, remainingLimit, payment);
    }
}
