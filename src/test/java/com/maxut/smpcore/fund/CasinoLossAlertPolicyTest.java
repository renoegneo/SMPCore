package com.maxut.smpcore.fund;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CasinoLossAlertPolicyTest {
    @Test
    void onlyAlertsForEnabledLossesAtOrAboveThreshold() {
        assertFalse(CasinoLossAlertPolicy.shouldAlert(true, 1000.0, 999.99, 0.0));
        assertTrue(CasinoLossAlertPolicy.shouldAlert(true, 1000.0, 1000.0, 0.0));
        assertFalse(CasinoLossAlertPolicy.shouldAlert(true, 1000.0, 0.0, 1000.0));
        assertFalse(CasinoLossAlertPolicy.shouldAlert(false, 1000.0, 1000.0, 0.0));
    }

    @Test
    void invalidThresholdNeverAlerts() {
        assertFalse(CasinoLossAlertPolicy.shouldAlert(true, 0.0, 1000.0, 0.0));
        assertFalse(CasinoLossAlertPolicy.shouldAlert(true, Double.NaN, 1000.0, 0.0));
        assertFalse(CasinoLossAlertPolicy.shouldAlert(true, Double.POSITIVE_INFINITY, 1000.0, 0.0));
    }
}
