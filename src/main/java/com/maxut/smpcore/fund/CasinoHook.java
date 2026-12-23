package com.maxut.smpcore.fund;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.Bukkit;

public final class CasinoHook {
    private CasinoHook() {}

    public static void register(SmpCorePlugin plugin, FundService fund) {
        Bukkit.getPluginManager().registerEvents(new CasinoRoundListener(fund), plugin);
        plugin.getLogger().info("CasinoLiric detected; casino fund listener registered.");
    }
}
