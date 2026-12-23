package com.maxut.smpcore.fund;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;

public final class FundService {
    private final SmpCorePlugin plugin;
    private final FundLedger ledger = new FundLedger();
    private final Path file;
    private volatile boolean dirty;
    private final Set<String> warnedKeys = new HashSet<>();

    public FundService(SmpCorePlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("fund.yml");
    }

    public void recordRound(String game, UUID player, double bet, double payout) {
        if (!plugin.getConfig().getBoolean("modules.fund.enabled", true)) return;
        ledger.recordRound(game, bet, payout, getShareOfNet());
        dirty = true;
    }

    public double takeBonus(int eligiblePlayers) {
        if (!plugin.getConfig().getBoolean("modules.fund.enabled", true)) return 0.0;
        double bonus = ledger.takeBonus(eligiblePlayers, getDrainPayouts(), getMinSplit(), getMinBonus());
        if (bonus > 0.0) dirty = true;
        return bonus;
    }

    public void giveBack(double amount) {
        if (!plugin.getConfig().getBoolean("modules.fund.enabled", true) || amount <= 0.0) return;
        ledger.giveBack(amount);
        dirty = true;
    }

    public FundLedger ledger() { return ledger; }

    public void reset() {
        ledger.reset();
        dirty = true;
        save();
    }

    public void load() {
        if (!Files.exists(file)) {
            ledger.reset();
            dirty = false;
            return;
        }
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(file.toFile());
            if (yaml.getInt("version", 1) != 1) {
                throw new IOException("Unsupported fund.yml version");
            }
            double balance = yaml.getDouble("balance", 0.0);
            if (!Double.isFinite(balance) || balance < 0.0) balance = 0.0;
            double earned = finiteAtLeastZero(yaml.getDouble("totals.earned", 0.0));
            double drained = finiteAtLeastZero(yaml.getDouble("totals.drained-by-wins", 0.0));
            double forgiven = finiteAtLeastZero(yaml.getDouble("totals.forgiven", 0.0));
            double bonusPaid = finiteAtLeastZero(yaml.getDouble("totals.bonus-paid", 0.0));
            long bonusPayouts = finiteNonNegativeLong(yaml.getLong("totals.bonus-payouts", 0L));
            long rounds = finiteNonNegativeLong(yaml.getLong("totals.rounds", 0L));
            double turnover = finiteAtLeastZero(yaml.getDouble("totals.turnover", 0.0));
            double payouts = finiteAtLeastZero(yaml.getDouble("totals.payouts", 0.0));

            java.util.Map<String, FundLedger.GameStatsSnapshot> games = new java.util.LinkedHashMap<>();
            if (yaml.isConfigurationSection("games")) {
                for (String game : yaml.getConfigurationSection("games").getKeys(false)) {
                    long gameRounds = finiteNonNegativeLong(yaml.getLong("games." + game + ".rounds", 0L));
                    double gameTurnover = finiteAtLeastZero(yaml.getDouble("games." + game + ".turnover", 0.0));
                    double gamePayouts = finiteAtLeastZero(yaml.getDouble("games." + game + ".payouts", 0.0));
                    games.put(game, new FundLedger.GameStatsSnapshot(gameRounds, gameTurnover, gamePayouts));
                }
            }
            ledger.restore(balance, earned, drained, forgiven, bonusPaid, bonusPayouts,
                    rounds, turnover, payouts, games);
            dirty = false;
        } catch (Exception e) {
            Path broken = file.resolveSibling("fund.yml.broken");
            try {
                Files.move(file, broken, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                plugin.getLogger().log(Level.WARNING, "Could not rename damaged fund.yml", moveError);
            }
            ledger.reset();
            dirty = false;
            plugin.getLogger().log(Level.WARNING, "Damaged fund.yml; starting with an empty fund", e);
        }
    }

    public void save() {
        try {
            Files.createDirectories(plugin.getDataFolder().toPath());
            FundLedger.Snapshot snapshot = ledger.snapshot();
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("version", 1);
            yaml.set("balance", snapshot.balance);
            yaml.set("totals.rounds", snapshot.rounds);
            yaml.set("totals.turnover", snapshot.turnover);
            yaml.set("totals.payouts", snapshot.payouts);
            yaml.set("totals.earned", snapshot.earned);
            yaml.set("totals.drained-by-wins", snapshot.drainedByWins);
            yaml.set("totals.forgiven", snapshot.forgiven);
            yaml.set("totals.bonus-paid", snapshot.bonusPaid);
            yaml.set("totals.bonus-payouts", snapshot.bonusPayouts);
            for (Map.Entry<String, FundLedger.GameStatsSnapshot> entry : snapshot.games.entrySet()) {
                String base = "games." + entry.getKey();
                yaml.set(base + ".rounds", entry.getValue().rounds);
                yaml.set(base + ".turnover", entry.getValue().turnover);
                yaml.set(base + ".payouts", entry.getValue().payouts);
            }

            Path tmp = file.resolveSibling("fund.yml.tmp");
            yaml.save(tmp.toFile());
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
            dirty = false;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save fund.yml", e);
        }
    }

    public void saveIfDirty() {
        if (dirty) save();
    }

    public void clearConfigWarnings() {
        warnedKeys.clear();
    }

    public void validateConfig() {
        getShareOfNet();
        getDrainPayouts();
        getMinSplit();
        getMinBonus();
    }

    private double getShareOfNet() {
        double value = plugin.getConfig().getDouble("modules.fund.share-of-net", 0.20);
        if (!Double.isFinite(value) || value < 0.0 || value > 1.0) {
            warnOnce("modules.fund.share-of-net", "Invalid modules.fund.share-of-net; using default 0.20.");
            return 0.20;
        }
        return value;
    }

    private double getDrainPayouts() {
        double value = plugin.getConfig().getDouble("modules.fund.drain-payouts", 2.0);
        if (!Double.isFinite(value) || value < 1.0) {
            warnOnce("modules.fund.drain-payouts", "Invalid modules.fund.drain-payouts; using default 2.");
            return 2.0;
        }
        return value;
    }

    private int getMinSplit() {
        int value = plugin.getConfig().getInt("modules.fund.min-split", 3);
        if (value < 1) {
            warnOnce("modules.fund.min-split", "Invalid modules.fund.min-split; using default 3.");
            return 3;
        }
        return value;
    }

    private double getMinBonus() {
        double value = plugin.getConfig().getDouble("modules.fund.min-bonus", 0.01);
        if (!Double.isFinite(value) || value < 0.01) {
            warnOnce("modules.fund.min-bonus", "Invalid modules.fund.min-bonus; using default 0.01.");
            return 0.01;
        }
        return value;
    }

    private static double finiteAtLeastZero(double value) {
        return Double.isFinite(value) && value >= 0.0 ? value : 0.0;
    }
    private static long finiteNonNegativeLong(long value) {
        return value >= 0L ? value : 0L;
    }
    private void warnOnce(String key, String message) {
        if (warnedKeys.add(key)) {
            plugin.getLogger().warning(message);
        }
    }
}
