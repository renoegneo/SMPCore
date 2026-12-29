package com.maxut.smpcore;

import com.maxut.smpcore.afk.AfkProvider;
import com.maxut.smpcore.afk.EssentialsAfkProvider;
import com.maxut.smpcore.afk.NoAfkProvider;
import com.maxut.smpcore.config.MessageService;
import com.maxut.smpcore.module.HourlyIncomeModule;
import com.maxut.smpcore.storage.PlayerDataStore;
import com.maxut.smpcore.storage.YamlPlayerDataStore;
import com.maxut.smpcore.command.SmpCoreCommand;
import com.maxut.smpcore.fund.CasinoHook;
import com.maxut.smpcore.fund.FundService;
import com.maxut.smpcore.fund.LossAlertService;
import io.papermc.paper.threadedregions.scheduler.ScheduledTask;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

public final class SmpCorePlugin extends JavaPlugin {

    private PlayerDataStore dataStore;
    private MessageService messageService;
    private HourlyIncomeModule hourlyIncomeModule;
    private FundService fundService;
    private LossAlertService lossAlertService;
    private ScheduledTask autosaveTask;

    @Override
    public void onEnable() {
        // 1. Конфиги
        saveDefaultConfig();
        this.messageService = new MessageService(this);

        // 2. Хранилище
        this.dataStore = new YamlPlayerDataStore(this);
        this.dataStore.loadAll();

        // 2.5 Фонд казино
        this.fundService = new FundService(this);
        this.fundService.load();
        this.fundService.validateConfig();
        this.lossAlertService = new LossAlertService(this);
        this.lossAlertService.validateConfig();

        // 3. AFK Провайдер
        String afkMode = getConfig().getString("afk.mode", "none");
        AfkProvider afkProvider;
        if ("essentials".equalsIgnoreCase(afkMode)) {
            afkProvider = new EssentialsAfkProvider();
        } else {
            afkProvider = new NoAfkProvider();
        }





        // 4. Модуль выплат
        this.hourlyIncomeModule = new HourlyIncomeModule(this, dataStore, afkProvider);
        this.hourlyIncomeModule.enable();

        if (getServer().getPluginManager().isPluginEnabled("CasinoLiric")) {
            CasinoHook.register(this, fundService, lossAlertService);
        } else {
            getLogger().info("CasinoLiric not found; casino fund will stay empty.");
        }

        startAutosave();

        // 5. Команды
        org.bukkit.command.PluginCommand command = getCommand("smpcore");
        if (command != null) {
            SmpCoreCommand executor = new SmpCoreCommand(this);
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }

        getLogger().info("SmpCore has been successfully enabled!");
    }

    @Override
    public void onDisable() {
        stopAutosave();
        if (hourlyIncomeModule != null) {
            hourlyIncomeModule.disable();
        }
        if (fundService != null) {
            fundService.save();
        }
        if (dataStore != null) {
            dataStore.saveAll();
        }

        getLogger().info("SmpCore has been disabled.");
    }

    public PlayerDataStore getDataStore() {
        return dataStore;
    }

    public MessageService getMessageService() {
        return messageService;
    }

    public HourlyIncomeModule getHourlyIncomeModule() {
        return hourlyIncomeModule;
    }

    public FundService getFundService() {
        return fundService;
    }

    public LossAlertService getLossAlertService() {
        return lossAlertService;
    }

    public void startAutosave() {
        stopAutosave();
        long minutes = Math.max(1L, getConfig().getLong("timer.autosave-minutes", 5L));
        long periodTicks = minutes * 60L * 20L;
        autosaveTask = Bukkit.getGlobalRegionScheduler().runAtFixedRate(this,
                scheduledTask -> {
                    if (dataStore != null) dataStore.saveAll();
                    if (fundService != null) fundService.saveIfDirty();
                }, periodTicks, periodTicks);
    }

    public void stopAutosave() {
        if (autosaveTask != null) {
            autosaveTask.cancel();
            autosaveTask = null;
        }
    }
}