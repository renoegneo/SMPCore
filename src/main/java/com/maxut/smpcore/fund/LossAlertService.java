package com.maxut.smpcore.fund;

import com.maxut.smpcore.SmpCorePlugin;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class LossAlertService {
    private final SmpCorePlugin plugin;
    private final Set<String> warnedKeys = new HashSet<>();

    public LossAlertService(SmpCorePlugin plugin) {
        this.plugin = plugin;
    }

    public void alertIfLargeLoss(String playerName, double bet, double payout) {
        boolean enabled = plugin.getConfig().getBoolean("modules.loss-alert.enabled", true);
        double minLoss = getMinLoss();
        if (!Double.isFinite(minLoss) || minLoss <= 0.0) return;
        if (!CasinoLossAlertPolicy.shouldAlert(enabled, minLoss, bet, payout)) return;

        String amount = String.format(Locale.ROOT, "%.2f", bet - payout);
        Bukkit.broadcast(plugin.getMessageService().getWithPrefixKey("casino.loss-alert", "casino-prefix",
                Placeholder.unparsed("player", playerName),
                Placeholder.unparsed("amount", amount)));
    }

    public void validateConfig() {
        getMinLoss();
    }

    public void clearConfigWarnings() {
        warnedKeys.clear();
    }

    private double getMinLoss() {
        String path = "modules.loss-alert.min-loss";
        if (!plugin.getConfig().contains(path)) return 1000.0;
        Object raw = plugin.getConfig().get(path);
        double minLoss = raw instanceof Number number ? number.doubleValue() : Double.NaN;
        if (!Double.isFinite(minLoss) || minLoss <= 0.0) {
            if (warnedKeys.add(path)) {
                plugin.getLogger().warning("Invalid modules.loss-alert.min-loss; casino loss alerts are disabled.");
            }
        }
        return minLoss;
    }
}
