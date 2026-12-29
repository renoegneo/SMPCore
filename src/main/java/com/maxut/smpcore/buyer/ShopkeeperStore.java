package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.logging.Level;

public final class ShopkeeperStore {
    private final SmpCorePlugin plugin;
    private final Path file;
    private final Map<String, ShopkeeperData> shopkeepers = new LinkedHashMap<>();
    private boolean broken;

    public ShopkeeperStore(SmpCorePlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("shopkeepers.yml");
    }

    public synchronized void load() {
        if (!Files.exists(file)) return;
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(file.toFile());
            if (yaml.getInt("version", 1) != 1) throw new IOException("Unsupported shopkeepers.yml version");
            Map<String, ShopkeeperData> loaded = new LinkedHashMap<>();
            for (Map<?, ?> row : yaml.getMapList("shopkeepers")) {
                ShopkeeperData value = read(row);
                String key = key(value.id());
                if (loaded.putIfAbsent(key, value) != null) {
                    throw new IOException("Duplicate shopkeeper id: " + value.id());
                }
            }
            shopkeepers.putAll(loaded);
        } catch (Exception e) {
            broken = true;
            Path backup = file.resolveSibling("shopkeepers.yml.broken");
            try {
                Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                plugin.getLogger().log(Level.SEVERE, "Could not rename damaged shopkeepers.yml", moveError);
            }
            plugin.getLogger().log(Level.SEVERE, "Damaged shopkeepers.yml; shopkeeper changes are disabled", e);
        }
    }

    public synchronized ShopkeeperData get(String id) {
        return id == null ? null : shopkeepers.get(key(id));
    }

    public synchronized List<ShopkeeperData> all() {
        return List.copyOf(shopkeepers.values());
    }

    public synchronized boolean isBroken() { return broken; }

    public synchronized boolean add(ShopkeeperData data) {
        if (broken || shopkeepers.containsKey(key(data.id()))) return false;
        Map<String, ShopkeeperData> updated = new LinkedHashMap<>(shopkeepers);
        updated.put(key(data.id()), data);
        if (!save(updated)) return false;
        shopkeepers.put(key(data.id()), data);
        return true;
    }

    public synchronized boolean update(String id, UnaryOperator<ShopkeeperData> update) {
        if (broken) return false;
        String key = key(id);
        ShopkeeperData current = shopkeepers.get(key);
        if (current == null) return false;
        ShopkeeperData changed = update.apply(current);
        Map<String, ShopkeeperData> updated = new LinkedHashMap<>(shopkeepers);
        updated.put(key, changed);
        if (!save(updated)) return false;
        shopkeepers.put(key, changed);
        return true;
    }

    public synchronized boolean remove(String id) {
        if (broken) return false;
        String key = key(id);
        if (!shopkeepers.containsKey(key)) return false;
        Map<String, ShopkeeperData> updated = new LinkedHashMap<>(shopkeepers);
        updated.remove(key);
        if (!save(updated)) return false;
        shopkeepers.remove(key);
        return true;
    }

    private boolean save(Map<String, ShopkeeperData> values) {
        Path temporary = file.resolveSibling("shopkeepers.yml.tmp");
        try {
            Files.createDirectories(file.getParent());
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("version", 1);
            List<Map<String, Object>> rows = new ArrayList<>();
            for (ShopkeeperData data : values.values()) rows.add(write(data));
            yaml.set("shopkeepers", rows);
            yaml.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not atomically save shopkeepers.yml", e);
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupError) {
                plugin.getLogger().log(Level.WARNING, "Could not remove temporary shopkeepers.yml", cleanupError);
            }
            return false;
        }
    }

    private static Map<String, Object> write(ShopkeeperData data) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", data.id());
        row.put("profile", data.profileId());
        row.put("entity-id", data.entityId().toString());
        row.put("world-id", data.worldId().toString());
        row.put("world-name", data.worldName());
        row.put("x", data.x());
        row.put("y", data.y());
        row.put("z", data.z());
        row.put("yaw", data.yaw());
        row.put("pitch", data.pitch());
        row.put("name", data.name());
        row.put("fun", data.fun());
        row.put("dead", data.dead());
        row.put("hits", data.hits());
        return row;
    }

    private static ShopkeeperData read(Map<?, ?> row) {
        String id = stringValue(row, "id");
        if (!id.matches("[A-Za-z0-9_-]+") || isReservedId(id)) {
            throw new IllegalArgumentException("Invalid shopkeeper id: " + id);
        }
        String profile = stringValue(row, "profile").toLowerCase(Locale.ROOT);
        double x = doubleValue(row, "x");
        double y = doubleValue(row, "y");
        double z = doubleValue(row, "z");
        float yaw = (float) doubleValue(row, "yaw");
        float pitch = (float) doubleValue(row, "pitch");
        int hits = Math.toIntExact(longValue(row, "hits"));
        if (hits < 0) throw new IllegalArgumentException("Negative shopkeeper hit count");
        return new ShopkeeperData(id, profile, UUID.fromString(stringValue(row, "entity-id")),
                UUID.fromString(stringValue(row, "world-id")), stringValue(row, "world-name"),
                x, y, z, yaw, pitch, stringValue(row, "name"),
                booleanValue(row, "fun"), booleanValue(row, "dead"), hits);
    }

    private static String key(String id) {
        return id.toLowerCase(Locale.ROOT);
    }

    public static boolean validId(String id) {
        return id != null && id.matches("[A-Za-z0-9_-]+") && !isReservedId(id);
    }

    private static boolean isReservedId(String id) {
        return id.equalsIgnoreCase("create") || id.equalsIgnoreCase("remove") || id.equalsIgnoreCase("list");
    }

    private static String stringValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("Missing " + key + " in shopkeepers.yml");
        }
        return text;
    }

    private static long longValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Invalid " + key);
        return new java.math.BigDecimal(number.toString()).longValueExact();
    }

    private static double doubleValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Invalid " + key);
        double result = number.doubleValue();
        if (!Double.isFinite(result)) throw new IllegalArgumentException("Non-finite " + key);
        return result;
    }

    private static boolean booleanValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof Boolean result)) throw new IllegalArgumentException("Invalid " + key);
        return result;
    }
}
