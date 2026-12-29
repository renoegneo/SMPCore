package com.maxut.smpcore.fund;

public final class CasinoLossAlertPolicy {
    private CasinoLossAlertPolicy() {}

    public static boolean shouldAlert(boolean enabled, double minLoss, double bet, double payout) {
        if (!enabled || !Double.isFinite(minLoss) || minLoss <= 0.0
                || !Double.isFinite(bet) || !Double.isFinite(payout)) {
            return false;
        }
        double loss = bet - payout;
        return Double.isFinite(loss) && loss >= minLoss;
    }
}
