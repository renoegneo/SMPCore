package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.Bukkit;

public final class BuyerModule {
    private final SmpCorePlugin plugin;
    private final BuyerConfig config;
    private final LimitStore limits;
    private final ShopkeeperStore shopkeepers;
    private final BuyerMenuListener menus;
    private final ShopkeeperNpcListener npcs;
    private final ShopkeeperCommand command;

    public BuyerModule(SmpCorePlugin plugin) {
        this.plugin = plugin;
        this.config = new BuyerConfig(plugin);
        this.limits = new LimitStore(plugin);
        this.shopkeepers = new ShopkeeperStore(plugin);
        this.limits.load();
        this.shopkeepers.load();

        BuyerMenuListener menuListener = new BuyerMenuListener(plugin, config, limits,
                new SaleService(plugin, config, limits, plugin.getHourlyIncomeModule().getEconomy()),
                plugin.getHourlyIncomeModule().getEconomy(), plugin.getMessageService());
        this.menus = menuListener;
        this.npcs = new ShopkeeperNpcListener(plugin, config, shopkeepers, menus);
        this.command = new ShopkeeperCommand(plugin, config, shopkeepers, npcs, menus);
    }

    public void enable() {
        Bukkit.getPluginManager().registerEvents(menus, plugin);
        Bukkit.getPluginManager().registerEvents(npcs, plugin);
        npcs.scanLoadedEntities();
    }

    public void reload() {
        menus.closeAll();
        config.reload();
    }

    public void disable() {
        menus.closeAll();
    }

    public ShopkeeperCommand command() { return command; }
}
