package com.maxut.smpcore.buyer;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SaleCalculatorTest {
    @Test
    void roundsPaymentsDownToTwoDecimals() {
        Offer offer = new Offer("COBBLESTONE", 3, new BigDecimal("1.239"), null);
        assertEquals(new BigDecimal("1.23"),
                SaleCalculator.calculate(offer, 3, 3, SaleCalculator.Click.BATCH).payment());
    }

    @Test
    void refusesSingleItemWhenUnitPriceIsBelowOneCent() {
        Offer offer = new Offer("COBBLESTONE", 15, new BigDecimal("0.14"), null);
        SaleCalculator.Quote quote = SaleCalculator.calculate(offer, 15, 15, SaleCalculator.Click.SINGLE);
        assertEquals(SaleCalculator.Status.PRICE_TOO_LOW, quote.status());
        assertEquals(0, quote.itemCount());
    }

    @Test
    void batchSaleConsumesExactlyConfiguredAmount() {
        Offer offer = new Offer("WHEAT", 15, new BigDecimal("12.00"), null);
        SaleCalculator.Quote quote = SaleCalculator.calculate(offer, 46, 100, SaleCalculator.Click.BATCH);
        assertEquals(SaleCalculator.Status.READY, quote.status());
        assertEquals(15, quote.itemCount());
        assertEquals(31, quote.availableAfterSale());
    }

    @Test
    void rejectsBatchWhenRemainingLimitIsTooSmall() {
        Offer offer = new Offer("GOLD_INGOT", 15, new BigDecimal("100.00"), null);
        SaleCalculator.Quote quote = SaleCalculator.calculate(offer, 46, 14, SaleCalculator.Click.BATCH);
        assertEquals(SaleCalculator.Status.LIMIT_REACHED, quote.status());
        assertEquals(0, quote.itemCount());
        assertEquals(46, quote.availableAfterSale());
    }

    @Test
    void defaultLimitUsesTwentySevenStacks() {
        assertEquals(1728, SaleCalculator.defaultLimit(64));
    }
}
