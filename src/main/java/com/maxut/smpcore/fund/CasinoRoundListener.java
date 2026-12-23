package com.maxut.smpcore.fund;

import liric.casino.api.CasinoRoundEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

public final class CasinoRoundListener implements Listener {
    private final FundService fund;

    public CasinoRoundListener(FundService fund) {
        this.fund = fund;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRound(CasinoRoundEvent event) {
        fund.recordRound(event.getGame(), event.getPlayerId(), event.getBet(), event.getPayout());
    }
}
