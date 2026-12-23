package com.maxut.smpcore.fund;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class FundLedgerTest {
    private static final double EPSILON = 1e-6;

    @Test
    void tableProgression() {
        FundLedger ledger = new FundLedger();
        ledger.recordRound("slots", 1000.0, 0.0, 0.2);
        assertEquals(200.0, ledger.balance(), EPSILON);
        ledger.recordRound("roulette", 500.0, 900.0, 0.2);
        assertEquals(120.0, ledger.balance(), EPSILON);
        ledger.recordRound("scratch", 100.0, 1800.0, 0.2);
        assertEquals(0.0, ledger.balance(), EPSILON);
        assertEquals(200.0, ledger.earned(), EPSILON);
        assertEquals(200.0, ledger.drainedByWins(), EPSILON);
        assertEquals(220.0, ledger.forgiven(), EPSILON);
    }

    @Test
    void invariantAfterRandomRounds() {
        Random random = new Random(123456789L);
        FundLedger ledger = new FundLedger();
        for (int i = 0; i < 10000; i++) {
            ledger.recordRound("game-" + random.nextInt(5),
                    1.0 + random.nextDouble() * 10000.0,
                    random.nextDouble() * 12000.0,
                    0.2);
            assertEquals(ledger.earned() - ledger.drainedByWins() - ledger.bonusPaid(),
                    ledger.balance(), EPSILON);
        }
    }

    @Test
    void bonusTable() {
        double[] expected = {166.66, 166.66, 166.66, 100.00, 50.00};
        int[] players = {1, 2, 3, 5, 10};
        for (int i = 0; i < players.length; i++) {
            FundLedger ledger = new FundLedger();
            ledger.restore(1000.0, 1000.0, 0.0, 0.0, 0.0, 0, 0, 1000.0, 0.0, null);
            double bonus = ledger.takeBonus(players[i], 2.0, 3, 0.01);
            assertEquals(expected[i], bonus, EPSILON);
            assertEquals(1000.0 - expected[i], ledger.balance(), EPSILON);
        }
    }

    @Test
    void fivePlayerBonusCircle() {
        FundLedger ledger = new FundLedger();
        ledger.restore(1000.0, 1000.0, 0.0, 0.0, 0.0, 0, 0, 1000.0, 0.0, null);
        double[] expected = {100.00, 90.00, 81.00, 72.90, 65.61};
        for (double value : expected) {
            assertEquals(value, ledger.takeBonus(5, 2.0, 3, 0.01), EPSILON);
        }
        assertEquals(590.49, ledger.balance(), EPSILON);
    }

    @Test
    void floorTwo() {
        assertEquals(29.0, FundLedger.floor2(28.999999999999996), EPSILON);
        assertEquals(166.66, FundLedger.floor2(166.66666666666666), EPSILON);
        assertEquals(2.67, FundLedger.floor2(2.675), EPSILON);
        assertEquals(0.0, FundLedger.floor2(0.009999), EPSILON);
        assertEquals(0.29, FundLedger.floor2(0.29), EPSILON);
        assertEquals(100.0, FundLedger.floor2(100.0), EPSILON);
    }

    @Test
    void noEligibleAndGiveBack() {
        FundLedger ledger = new FundLedger();
        ledger.restore(1000.0, 1000.0, 0.0, 0.0, 0.0, 0, 0, 1000.0, 0.0, null);
        assertEquals(0.0, ledger.takeBonus(0, 2.0, 3, 0.01), EPSILON);

        ledger.reset();
        ledger.restore(0.009, 0.009, 0.0, 0.0, 0.0, 0, 0, 0.0, 0.0, null);
        assertEquals(0.0, ledger.takeBonus(1, 2.0, 3, 0.01), EPSILON);
        assertEquals(0.009, ledger.balance(), EPSILON);

        ledger.restore(100.0, 100.0, 0.0, 0.0, 0.0, 0, 0, 100.0, 0.0, null);
        double before = ledger.balance();
        double bonus = ledger.takeBonus(5, 2.0, 3, 0.01);
        ledger.giveBack(bonus);
        assertEquals(before, ledger.balance(), EPSILON);
        assertEquals(0.0, ledger.bonusPaid(), EPSILON);
        assertEquals(0, ledger.bonusPayouts());
    }

    @Test
    void invalidRoundInputsIgnored() {
        FundLedger ledger = new FundLedger();
        ledger.recordRound("bad", Double.NaN, 100.0, 0.2);
        ledger.recordRound("bad", Double.POSITIVE_INFINITY, 100.0, 0.2);
        ledger.recordRound("bad", 0.0, 100.0, 0.2);
        ledger.recordRound("bad", -1.0, 100.0, 0.2);
        ledger.recordRound("bad", 100.0, -1.0, 0.2);
        ledger.recordRound("bad", 100.0, 10.0, Double.NaN);
        assertEquals(0.0, ledger.balance(), EPSILON);
        assertEquals(0, ledger.rounds());
    }

    @Test
    void balanceNeverNegative() {
        FundLedger ledger = new FundLedger();
        ledger.recordRound("slots", 100.0, 10000.0, 1.0);
        assertTrue(ledger.balance() >= 0.0);
    }
}
