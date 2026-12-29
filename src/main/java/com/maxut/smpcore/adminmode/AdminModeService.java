package com.maxut.smpcore.adminmode;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class AdminModeService implements Listener, CommandExecutor {
    private final SmpCorePlugin plugin;
    private final VanishController vanishController;
    private final Path file;
    private final Map<UUID, Snapshot> snapshots = new ConcurrentHashMap<>();
    private boolean storageBroken;

    public AdminModeService(SmpCorePlugin plugin, VanishController vanishController) {
        this.plugin = plugin;
        this.vanishController = vanishController;
        this.file = plugin.getDataFolder().toPath().resolve("adminmode.yml");
    }

    public void load() {
        if (!Files.exists(file)) return;
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(file.toFile());
            ConfigurationSection players = yaml.getConfigurationSection("players");
            if (players == null) return;
            Map<UUID, Snapshot> loaded = new LinkedHashMap<>();
            for (String id : players.getKeys(false)) {
                UUID uuid = UUID.fromString(id);
                loaded.put(uuid, readSnapshot(yaml, "players." + id));
            }
            snapshots.putAll(loaded);
        } catch (Exception e) {
            storageBroken = true;
            Path broken = file.resolveSibling("adminmode.yml.broken");
            try {
                Files.move(file, broken, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                plugin.getLogger().log(Level.SEVERE, "Could not rename damaged adminmode.yml", moveError);
            }
            plugin.getLogger().log(Level.SEVERE,
                    "Damaged adminmode.yml; admin mode entry is disabled for this server run", e);
        }
    }

    public boolean isInAdminMode(UUID playerId) {
        return snapshots.containsKey(playerId);
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            plugin.getMessageService().send(sender, "adminmode.player-only");
            plugin.getLogger().warning("Console was denied access to /adminmode.");
            return true;
        }

        Snapshot existing = snapshots.get(player.getUniqueId());
        if (existing != null) {
            disable(player, existing, true, "command");
            return true;
        }
        enable(player);
        return true;
    }

    private void enable(Player player) {
        boolean enabled = plugin.getConfig().getBoolean("modules.adminmode.enabled", true);
        List<String> allowedPlayers = plugin.getConfig().getStringList("modules.adminmode.allowed-players");
        boolean allowed = AdminModeAccess.canEnter(enabled,
                player.hasPermission("smpcore.adminmode"), player.getName(), allowedPlayers);
        if (!enabled) {
            refuse(player, "disabled-config", "the feature is disabled in config");
            return;
        }
        if (!allowed) {
            refuse(player, "denied", "permission or allowed-player list check failed");
            return;
        }
        if (storageBroken) {
            refuse(player, "error", "adminmode.yml is damaged; entry is disabled");
            return;
        }
        if (vanishController == null) {
            refuse(player, "essentials-missing", "Essentials is not available");
            return;
        }

        try {
            player.closeInventory();
            Snapshot snapshot = capture(player);
            if (!persistSnapshot(player.getUniqueId(), snapshot)) {
                refuse(player, "error", "could not save the admin mode snapshot");
                return;
            }

            if (snapshot.separateInventory) clearInventory(player);
            player.setOp(true);
            player.setGameMode(GameMode.CREATIVE);
            vanishController.setVanished(player, true);
            plugin.getMessageService().send(player, "adminmode.enabled");
            plugin.getLogger().info("Enabled admin mode for " + player.getName() + ".");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not enable admin mode for " + player.getName(), e);
            Snapshot snapshot = snapshots.get(player.getUniqueId());
            if (snapshot != null) {
                disable(player, snapshot, false, "enable rollback");
            }
            plugin.getMessageService().send(player, "adminmode.error");
        }
    }

    private Snapshot capture(Player player) {
        Location location = player.getLocation();
        return new Snapshot(
                player.isOp(),
                player.getGameMode(),
                location.getWorld().getUID(),
                location.getWorld().getName(),
                location.getX(),
                location.getY(),
                location.getZ(),
                location.getYaw(),
                location.getPitch(),
                player.getInventory().getStorageContents(),
                player.getInventory().getArmorContents(),
                player.getInventory().getItemInOffHand(),
                player.getItemOnCursor(),
                player.getLevel(),
                player.getExp(),
                vanishController.isVanished(player),
                plugin.getConfig().getBoolean("modules.adminmode.separate-inventory", true),
                plugin.getConfig().getBoolean("modules.adminmode.restore-location", true)
        );
    }

    private void disable(Player player, Snapshot snapshot, boolean notify, String reason) {
        try {
            restorePlayer(player, snapshot);
            if (!persistSnapshotRemoval(player.getUniqueId())) {
                plugin.getLogger().severe("Could not remove admin mode snapshot for " + player.getName()
                        + " after restoring state.");
                plugin.getMessageService().send(player, "adminmode.error");
                return;
            }
            if (notify) plugin.getMessageService().send(player, "adminmode.disabled");
            plugin.getLogger().info("Disabled admin mode for " + player.getName() + " (" + reason + ").");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not restore admin mode state for " + player.getName(), e);
            if (notify) plugin.getMessageService().send(player, "adminmode.error");
        }
    }

    private void restorePlayer(Player player, Snapshot snapshot) {
        player.closeInventory();
        // ваниш выключаем, пока игрок ещё OP: иначе Essentials не снимет невидимость
        if (vanishController != null) {
            try {
                vanishController.setVanished(player, snapshot.wasVanished);
            } catch (RuntimeException e) {
                // ошибка ваниша не должна помешать снять OP
                plugin.getLogger().log(Level.WARNING, "Could not restore vanish for " + player.getName(), e);
            }
        }
        player.setOp(false);
        if (snapshot.separateInventory) clearInventory(player);

        if (snapshot.separateInventory) {
            player.getInventory().setStorageContents(copy(snapshot.storage));
            player.getInventory().setArmorContents(copy(snapshot.armor));
            player.getInventory().setItemInOffHand(copy(snapshot.offHand));
            player.setItemOnCursor(copy(snapshot.cursor));
        }
        player.setLevel(snapshot.level);
        player.setExp(snapshot.experience);
        player.setGameMode(snapshot.gameMode);

        if (snapshot.restoreLocation) {
            World world = Bukkit.getWorld(snapshot.worldId);
            if (world == null) world = Bukkit.getWorld(snapshot.worldName);
            if (world == null || !player.teleport(new Location(world,
                    snapshot.x, snapshot.y, snapshot.z, snapshot.yaw, snapshot.pitch))) {
                plugin.getLogger().warning("Could not restore location for " + player.getName());
            }
        }
        player.setOp(snapshot.wasOp);
        player.saveData();
    }

    private void clearInventory(Player player) {
        player.setItemOnCursor(null);
        player.getInventory().clear();
        player.getInventory().setArmorContents(new ItemStack[player.getInventory().getArmorContents().length]);
        player.getInventory().setItemInOffHand(null);
    }

    private void refuse(Player player, String messageKey, String reason) {
        plugin.getMessageService().send(player, "adminmode." + messageKey);
        plugin.getLogger().warning("Denied admin mode entry for " + player.getName() + ": " + reason + ".");
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Snapshot snapshot = snapshots.get(player.getUniqueId());
        if (snapshot != null) disable(player, snapshot, false, "quit");
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Snapshot snapshot = snapshots.get(player.getUniqueId());
        if (snapshot == null) return;
        try {
            restorePlayer(player, snapshot);
            if (!persistSnapshotRemoval(player.getUniqueId())) {
                plugin.getLogger().severe("Could not remove recovered admin mode snapshot for "
                        + player.getName() + ".");
                plugin.getMessageService().send(player, "adminmode.error");
                return;
            }
            plugin.getMessageService().send(player, "adminmode.recovered");
            plugin.getLogger().info("Recovered admin mode state for " + player.getName() + " after restart.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not recover admin mode state for " + player.getName(), e);
            plugin.getMessageService().send(player, "adminmode.error");
        }
    }

    public void disableOnlineModes() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Snapshot snapshot = snapshots.get(player.getUniqueId());
            if (snapshot != null) disable(player, snapshot, false, "shutdown");
        }
    }

    private synchronized boolean persistSnapshot(UUID playerId, Snapshot snapshot) {
        Map<UUID, Snapshot> updated = new LinkedHashMap<>(snapshots);
        updated.put(playerId, snapshot);
        if (!saveSnapshots(updated)) return false;
        snapshots.put(playerId, snapshot);
        return true;
    }

    private synchronized boolean persistSnapshotRemoval(UUID playerId) {
        Map<UUID, Snapshot> updated = new LinkedHashMap<>(snapshots);
        updated.remove(playerId);
        if (!saveSnapshots(updated)) return false;
        snapshots.remove(playerId);
        return true;
    }

    private boolean saveSnapshots(Map<UUID, Snapshot> values) {
        Path temporary = file.resolveSibling("adminmode.yml.tmp");
        try {
            Files.createDirectories(file.getParent());
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("version", 1);
            for (Map.Entry<UUID, Snapshot> entry : values.entrySet()) {
                writeSnapshot(yaml, "players." + entry.getKey(), entry.getValue());
            }
            yaml.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not atomically save adminmode.yml", e);
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupError) {
                plugin.getLogger().log(Level.WARNING, "Could not remove temporary adminmode.yml file", cleanupError);
            }
            return false;
        }
    }

    private void writeSnapshot(YamlConfiguration yaml, String path, Snapshot snapshot) {
        yaml.set(path + ".was-op", snapshot.wasOp);
        yaml.set(path + ".gamemode", snapshot.gameMode.name());
        yaml.set(path + ".world-id", snapshot.worldId.toString());
        yaml.set(path + ".world-name", snapshot.worldName);
        yaml.set(path + ".location.x", snapshot.x);
        yaml.set(path + ".location.y", snapshot.y);
        yaml.set(path + ".location.z", snapshot.z);
        yaml.set(path + ".location.yaw", snapshot.yaw);
        yaml.set(path + ".location.pitch", snapshot.pitch);
        yaml.set(path + ".inventory.storage-size", snapshot.storage.length);
        for (int i = 0; i < snapshot.storage.length; i++) {
            yaml.set(path + ".inventory.storage." + i, snapshot.storage[i]);
        }
        yaml.set(path + ".inventory.armor-size", snapshot.armor.length);
        for (int i = 0; i < snapshot.armor.length; i++) {
            yaml.set(path + ".inventory.armor." + i, snapshot.armor[i]);
        }
        yaml.set(path + ".inventory.offhand", snapshot.offHand);
        yaml.set(path + ".inventory.cursor", snapshot.cursor);
        yaml.set(path + ".xp.level", snapshot.level);
        yaml.set(path + ".xp.progress", snapshot.experience);
        yaml.set(path + ".was-vanished", snapshot.wasVanished);
        yaml.set(path + ".separate-inventory", snapshot.separateInventory);
        yaml.set(path + ".restore-location", snapshot.restoreLocation);
    }

    private Snapshot readSnapshot(YamlConfiguration yaml, String path) {
        GameMode gameMode = GameMode.valueOf(yaml.getString(path + ".gamemode", "SURVIVAL"));
        UUID worldId = UUID.fromString(yaml.getString(path + ".world-id"));
        String worldName = yaml.getString(path + ".world-name");
        if (worldName == null) throw new IllegalArgumentException("Saved world name is missing");
        int storageSize = yaml.getInt(path + ".inventory.storage-size");
        int armorSize = yaml.getInt(path + ".inventory.armor-size");
        if (storageSize < 0 || storageSize > 100 || armorSize < 0 || armorSize > 20) {
            throw new IllegalArgumentException("Invalid saved inventory dimensions");
        }
        ItemStack[] storage = new ItemStack[storageSize];
        for (int i = 0; i < storageSize; i++) {
            storage[i] = yaml.getItemStack(path + ".inventory.storage." + i);
        }
        ItemStack[] armor = new ItemStack[armorSize];
        for (int i = 0; i < armorSize; i++) {
            armor[i] = yaml.getItemStack(path + ".inventory.armor." + i);
        }
        return new Snapshot(
                yaml.getBoolean(path + ".was-op"),
                gameMode,
                worldId,
                worldName,
                yaml.getDouble(path + ".location.x"),
                yaml.getDouble(path + ".location.y"),
                yaml.getDouble(path + ".location.z"),
                (float) yaml.getDouble(path + ".location.yaw"),
                (float) yaml.getDouble(path + ".location.pitch"),
                storage,
                armor,
                yaml.getItemStack(path + ".inventory.offhand"),
                yaml.getItemStack(path + ".inventory.cursor"),
                yaml.getInt(path + ".xp.level"),
                (float) yaml.getDouble(path + ".xp.progress"),
                yaml.getBoolean(path + ".was-vanished"),
                yaml.getBoolean(path + ".separate-inventory", true),
                yaml.getBoolean(path + ".restore-location", true)
        );
    }

    private static ItemStack[] copy(ItemStack[] items) {
        ItemStack[] result = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            result[i] = copy(items[i]);
        }
        return result;
    }

    private static ItemStack copy(ItemStack item) {
        return item == null ? null : item.clone();
    }

    private static final class Snapshot {
        private final boolean wasOp;
        private final GameMode gameMode;
        private final UUID worldId;
        private final String worldName;
        private final double x;
        private final double y;
        private final double z;
        private final float yaw;
        private final float pitch;
        private final ItemStack[] storage;
        private final ItemStack[] armor;
        private final ItemStack offHand;
        private final ItemStack cursor;
        private final int level;
        private final float experience;
        private final boolean wasVanished;
        private final boolean separateInventory;
        private final boolean restoreLocation;

        private Snapshot(boolean wasOp, GameMode gameMode, UUID worldId, String worldName,
                         double x, double y, double z, float yaw, float pitch,
                         ItemStack[] storage, ItemStack[] armor, ItemStack offHand, ItemStack cursor,
                         int level, float experience, boolean wasVanished,
                         boolean separateInventory, boolean restoreLocation) {
            this.wasOp = wasOp;
            this.gameMode = gameMode;
            this.worldId = worldId;
            this.worldName = worldName;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.storage = copy(storage);
            this.armor = copy(armor);
            this.offHand = copy(offHand);
            this.cursor = copy(cursor);
            this.level = level;
            this.experience = experience;
            this.wasVanished = wasVanished;
            this.separateInventory = separateInventory;
            this.restoreLocation = restoreLocation;
        }
    }
}
