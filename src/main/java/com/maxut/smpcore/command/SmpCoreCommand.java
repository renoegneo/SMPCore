package com.maxut.smpcore.command;

import com.maxut.smpcore.SmpCorePlugin;
import com.maxut.smpcore.fund.FundLedger;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class SmpCoreCommand implements CommandExecutor, TabCompleter {

    private final SmpCorePlugin plugin;

    public SmpCoreCommand(SmpCorePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        // Проверка права smpcore.admin
        if (!sender.hasPermission("smpcore.admin")) {
            plugin.getMessageService().send(sender, "errors.no-permission");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            plugin.getMessageService().reload();
            plugin.getHourlyIncomeModule().reload();
            if (plugin.getFundService() != null) {
                plugin.getFundService().clearConfigWarnings();
                plugin.getFundService().validateConfig();
            }
            if (plugin.getLossAlertService() != null) {
                plugin.getLossAlertService().clearConfigWarnings();
                plugin.getLossAlertService().validateConfig();
            }
            if (plugin.getBuyerModule() != null) plugin.getBuyerModule().reload();
            plugin.startAutosave();

            plugin.getMessageService().send(sender, "admin.reloaded");
            return true;
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("fund")) {
            if (args.length == 1 || args[1].equalsIgnoreCase("status")) {
                showStatus(sender);
                return true;
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("round")) {
                return recordRound(sender, args);
            }
            if (args.length >= 2 && args[1].equalsIgnoreCase("reset")) {
                if (args.length >= 3 && args[2].equalsIgnoreCase("confirm")) {
                    plugin.getFundService().reset();
                    plugin.getMessageService().send(sender, "fund.reset-done");
                } else {
                    plugin.getMessageService().send(sender, "fund.reset-confirm");
                }
                return true;
            }
        }

        if (args.length > 0 && args[0].equalsIgnoreCase("shopkeeper")) {
            return plugin.getBuyerModule().command().execute(sender, Arrays.copyOfRange(args, 1, args.length));
        }

        plugin.getMessageService().send(sender, "admin.usage");
        return true;
    }

    private void showStatus(CommandSender sender) {
        FundLedger.Snapshot snapshot = plugin.getFundService().ledger().snapshot();
        plugin.getMessageService().send(sender, "fund.status-header");
        plugin.getMessageService().send(sender, "fund.status-balance",
                Placeholder.parsed("balance", format(snapshot.balance)),
                Placeholder.parsed("earned", format(snapshot.earned)),
                Placeholder.parsed("drained", format(snapshot.drainedByWins)),
                Placeholder.parsed("forgiven", format(snapshot.forgiven)));
        plugin.getMessageService().send(sender, "fund.status-bonuses",
                Placeholder.parsed("paid", format(snapshot.bonusPaid)),
                Placeholder.parsed("count", String.valueOf(snapshot.bonusPayouts)));
        plugin.getMessageService().send(sender, "fund.status-totals",
                Placeholder.parsed("rounds", String.valueOf(snapshot.rounds)),
                Placeholder.parsed("turnover", format(snapshot.turnover)),
                Placeholder.parsed("payouts", format(snapshot.payouts)),
                Placeholder.parsed("rtp", rtp(snapshot.turnover, snapshot.payouts)));
        for (Map.Entry<String, FundLedger.GameStatsSnapshot> entry : snapshot.games.entrySet()) {
            FundLedger.GameStatsSnapshot stats = entry.getValue();
            plugin.getMessageService().send(sender, "fund.status-game",
                    Placeholder.parsed("game", entry.getKey()),
                    Placeholder.parsed("rounds", String.valueOf(stats.rounds)),
                    Placeholder.parsed("turnover", format(stats.turnover)),
                    Placeholder.parsed("payouts", format(stats.payouts)),
                    Placeholder.parsed("rtp", rtp(stats.turnover, stats.payouts)));
        }
    }

    private boolean recordRound(CommandSender sender, String[] args) {
        if (args.length < 4) {
            plugin.getMessageService().send(sender, "admin.usage");
            return true;
        }
        try {
            double bet = Double.parseDouble(args[2]);
            double payout = Double.parseDouble(args[3]);
            if (!Double.isFinite(bet) || bet <= 0.0 || !Double.isFinite(payout) || payout < 0.0) {
                invalidNumber(sender, args[2] + " " + args[3]);
                return true;
            }
            String game = args.length >= 5 ? args[4] : "test";
            plugin.getFundService().recordRound(game, null, bet, payout);
            plugin.getLossAlertService().alertIfLargeLoss(sender.getName(), bet, payout);
            plugin.getMessageService().send(sender, "fund.round-recorded",
                    Placeholder.parsed("balance", format(plugin.getFundService().ledger().balance())));
        } catch (NumberFormatException e) {
            invalidNumber(sender, args[2] + " " + args[3]);
        }
        return true;
    }

    private void invalidNumber(CommandSender sender, String value) {
        plugin.getMessageService().send(sender, "errors.invalid-number",
                Placeholder.parsed("value", value));
    }

    private static String format(double value) {
        return String.format(Locale.ROOT, "%.2f", value);
    }

    private static String rtp(double turnover, double payouts) {
        if (turnover <= 0.0 || !Double.isFinite(turnover) || !Double.isFinite(payouts)) return "n/a";
        return format(payouts / turnover * 100.0);
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command,
                                      @NotNull String alias, @NotNull String[] args) {
        List<String> result = new ArrayList<>();
        if (!sender.hasPermission("smpcore.admin")) return result;
        if (args.length == 1) {
            addStarts(result, args[0], "reload", "fund", "shopkeeper");
        } else if (args.length == 2 && args[0].equalsIgnoreCase("fund")) {
            addStarts(result, args[1], "status", "round", "reset");
        } else if (args.length == 3 && args[0].equalsIgnoreCase("fund")
                && args[1].equalsIgnoreCase("reset")) {
            addStarts(result, args[2], "confirm");
        } else if (args.length >= 2 && args[0].equalsIgnoreCase("shopkeeper")) {
            return plugin.getBuyerModule().command().complete(Arrays.copyOfRange(args, 1, args.length));
        }
        return result;
    }

    private static void addStarts(List<String> result, String prefix, String... options) {
        for (String option : options) {
            if (option.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                result.add(option);
            }
        }
    }
}