package com.maxut.smpcore.fund;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Map;
import java.util.TreeMap;

public final class FundLedger {
    public static final class GameStats {
        private long rounds;
        private double turnover;
        private double payouts;

        public synchronized long rounds() { return rounds; }
        public synchronized double turnover() { return turnover; }
        public synchronized double payouts() { return payouts; }
    }

    public static final class Snapshot {
        public final double balance;
        public final double earned;
        public final double drainedByWins;
        public final double forgiven;
        public final double bonusPaid;
        public final long bonusPayouts;
        public final long rounds;
        public final double turnover;
        public final double payouts;
        public final Map<String, GameStatsSnapshot> games;

        public Snapshot(double balance, double earned, double drainedByWins, double forgiven,
                        double bonusPaid, long bonusPayouts, long rounds, double turnover,
                        double payouts, Map<String, GameStatsSnapshot> games) {
            this.balance = balance;
            this.earned = earned;
            this.drainedByWins = drainedByWins;
            this.forgiven = forgiven;
            this.bonusPaid = bonusPaid;
            this.bonusPayouts = bonusPayouts;
            this.rounds = rounds;
            this.turnover = turnover;
            this.payouts = payouts;
            this.games = games;
        }
    }

    public static final class GameStatsSnapshot {
        public final long rounds;
        public final double turnover;
        public final double payouts;
        public GameStatsSnapshot(long rounds, double turnover, double payouts) {
            this.rounds = rounds;
            this.turnover = turnover;
            this.payouts = payouts;
        }
    }

    private double balance;
    private double earned;
    private double drainedByWins;
    private double forgiven;
    private double bonusPaid;
    private long bonusPayouts;
    private long rounds;
    private double turnover;
    private double payouts;
    private final Map<String, GameStats> games = new TreeMap<>();

    public synchronized void recordRound(String game, double bet, double payout, double shareOfNet) {
        if (!Double.isFinite(bet) || bet <= 0.0 || !Double.isFinite(payout) || payout < 0.0
                || !Double.isFinite(shareOfNet)) {
            return;
        }
        String gameName = game == null || game.isBlank() ? "test" : game;
        double net = bet - payout;
        double delta = shareOfNet * net;
        if (delta > 0.0) {
            balance += delta;
            earned += delta;
        } else if (delta < 0.0) {
            double drain = Math.min(balance, -delta);
            balance -= drain;
            drainedByWins += drain;
            forgiven += (-delta - drain);
        }
        rounds++;
        turnover += bet;
        payouts += payout;

        GameStats stats = games.computeIfAbsent(gameName, ignored -> new GameStats());
        stats.rounds++;
        stats.turnover += bet;
        stats.payouts += payout;
        normalizeBalance();
    }

    public synchronized double takeBonus(int eligiblePlayers, double drainPayouts, int minSplit, double minBonus) {
        if (eligiblePlayers < 1 || !Double.isFinite(drainPayouts) || drainPayouts < 1.0
                || minSplit < 1 || !Double.isFinite(minBonus) || minBonus < 0.01
                || !Double.isFinite(balance) || balance <= 0.0) {
            return 0.0;
        }
        double share = bonusShare(eligiblePlayers, minSplit, drainPayouts);
        double bonus = floor2(balance * share);
        if (bonus < minBonus) {
            return 0.0;
        }
        if (bonus > balance) {
            bonus = floor2(balance);
        }
        if (bonus <= 0.0) {
            return 0.0;
        }
        balance -= bonus;
        bonusPaid += bonus;
        bonusPayouts++;
        normalizeBalance();
        return bonus;
    }

    public synchronized void giveBack(double amount) {
        if (!Double.isFinite(amount) || amount <= 0.0) {
            return;
        }
        balance += amount;
        bonusPaid -= amount;
        if (bonusPaid < 0.0) {
            bonusPaid = 0.0;
        }
        if (bonusPayouts > 0) {
            bonusPayouts--;
        }
    }

    public synchronized void reset() {
        balance = 0.0;
        earned = 0.0;
        drainedByWins = 0.0;
        forgiven = 0.0;
        bonusPaid = 0.0;
        bonusPayouts = 0;
        rounds = 0;
        turnover = 0.0;
        payouts = 0.0;
        games.clear();
    }

    public synchronized Snapshot snapshot() {
        Map<String, GameStatsSnapshot> result = new TreeMap<>();
        for (Map.Entry<String, GameStats> entry : games.entrySet()) {
            GameStats stats = entry.getValue();
            result.put(entry.getKey(), new GameStatsSnapshot(stats.rounds, stats.turnover, stats.payouts));
        }
        return new Snapshot(balance, earned, drainedByWins, forgiven, bonusPaid, bonusPayouts,
                rounds, turnover, payouts, result);
    }

    public synchronized void restore(double balance, double earned, double drainedByWins, double forgiven,
                                     double bonusPaid, long bonusPayouts, long rounds,
                                     double turnover, double payouts,
                                     Map<String, GameStatsSnapshot> gameStats) {
        this.balance = valid(balance) && balance >= 0.0 ? balance : 0.0;
        this.earned = valid(earned) && earned >= 0.0 ? earned : 0.0;
        this.drainedByWins = valid(drainedByWins) && drainedByWins >= 0.0 ? drainedByWins : 0.0;
        this.forgiven = valid(forgiven) && forgiven >= 0.0 ? forgiven : 0.0;
        this.bonusPaid = valid(bonusPaid) && bonusPaid >= 0.0 ? bonusPaid : 0.0;
        this.bonusPayouts = Math.max(0L, bonusPayouts);
        this.rounds = Math.max(0L, rounds);
        this.turnover = valid(turnover) && turnover >= 0.0 ? turnover : 0.0;
        this.payouts = valid(payouts) && payouts >= 0.0 ? payouts : 0.0;
        this.games.clear();
        if (gameStats != null) {
            for (Map.Entry<String, GameStatsSnapshot> entry : gameStats.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                GameStats stats = new GameStats();
                stats.rounds = Math.max(0L, entry.getValue().rounds);
                stats.turnover = valid(entry.getValue().turnover) && entry.getValue().turnover >= 0.0
                        ? entry.getValue().turnover : 0.0;
                stats.payouts = valid(entry.getValue().payouts) && entry.getValue().payouts >= 0.0
                        ? entry.getValue().payouts : 0.0;
                this.games.put(entry.getKey(), stats);
            }
        }
        normalizeBalance();
    }

    public synchronized double balance() { return balance; }
    public synchronized double earned() { return earned; }
    public synchronized double drainedByWins() { return drainedByWins; }
    public synchronized double forgiven() { return forgiven; }
    public synchronized double bonusPaid() { return bonusPaid; }
    public synchronized long bonusPayouts() { return bonusPayouts; }
    public synchronized long rounds() { return rounds; }
    public synchronized double turnover() { return turnover; }
    public synchronized double payouts() { return payouts; }
    public synchronized Map<String, GameStats> games() {
        Map<String, GameStats> result = new TreeMap<>();
        for (Map.Entry<String, GameStats> entry : games.entrySet()) {
            result.put(entry.getKey(), entry.getValue());
        }
        return result;
    }

    static double bonusShare(int n, int minSplit, double drainPayouts) {
        if (n < 1) return 0.0;
        int effective = Math.max(n, minSplit);
        if (effective < 1 || !Double.isFinite(drainPayouts) || drainPayouts < 1.0) return 0.0;
        return 1.0 / (effective * drainPayouts);
    }

    static double floor2(double value) {
        if (!Double.isFinite(value)) return 0.0;
        return new BigDecimal(Double.toString(value))
                .setScale(6, RoundingMode.HALF_UP)
                .setScale(2, RoundingMode.DOWN)
                .doubleValue();
    }

    private void normalizeBalance() {
        if (!Double.isFinite(balance) || balance < 0.0) {
            balance = 0.0;
        }
    }
    private static boolean valid(double value) { return Double.isFinite(value); }
}
