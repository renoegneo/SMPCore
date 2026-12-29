package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

public final class LimitStore {
    public enum ReserveStatus { RESERVED, LIMIT_REACHED, STORAGE_ERROR }

    public record ReserveResult(ReserveStatus status, LimitTracker.Reservation reservation) {}

    private final SmpCorePlugin plugin;
    private final Path file;
    private final LimitTracker tracker = new LimitTracker();
    private boolean broken;

    public LimitStore(SmpCorePlugin plugin) {
        this.plugin = plugin;
        this.file = plugin.getDataFolder().toPath().resolve("buyer-limits.yml");
    }

    public synchronized void load() {
        if (!Files.exists(file)) return;
        try {
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(file.toFile());
            if (yaml.getInt("version", 1) != 1) throw new IOException("Unsupported buyer-limits.yml version");
            Map<LimitTracker.Key, LimitTracker.Entry> loaded = new LinkedHashMap<>();
            for (Map<?, ?> row : yaml.getMapList("entries")) {
                UUID playerId = UUID.fromString(stringValue(row, "player"));
                String profile = stringValue(row, "profile");
                String material = stringValue(row, "material");
                long started = longValue(row, "window-started-at");
                int sold = Math.toIntExact(longValue(row, "sold"));
                if (sold < 0) throw new IOException("Negative limit count");
                loaded.put(new LimitTracker.Key(playerId, profile, material),
                        new LimitTracker.Entry(started, sold));
            }
            tracker.restore(loaded);
        } catch (Exception e) {
            broken = true;
            Path backup = file.resolveSibling("buyer-limits.yml.broken");
            try {
                Files.move(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moveError) {
                plugin.getLogger().log(Level.SEVERE, "Could not rename damaged buyer-limits.yml", moveError);
            }
            plugin.getLogger().log(Level.SEVERE, "Damaged buyer-limits.yml; buyer sales are disabled", e);
        }
    }

    public synchronized LimitTracker.Status status(LimitTracker.Key key, int limit, long now, long windowMillis) {
        return tracker.status(key, limit, now, windowMillis);
    }

    public synchronized ReserveResult reserve(LimitTracker.Key key, int amount, int limit,
                                               long now, long windowMillis) {
        if (broken) return new ReserveResult(ReserveStatus.STORAGE_ERROR, null);
        LimitTracker.Reservation reservation = tracker.reserve(key, amount, limit, now, windowMillis);
        if (reservation == null) return new ReserveResult(ReserveStatus.LIMIT_REACHED, null);
        if (!save()) {
            tracker.rollback(reservation);
            return new ReserveResult(ReserveStatus.STORAGE_ERROR, null);
        }
        return new ReserveResult(ReserveStatus.RESERVED, reservation);
    }

    public synchronized boolean rollback(LimitTracker.Reservation reservation) {
        if (reservation == null) return true;
        tracker.rollback(reservation);
        if (save()) return true;
        plugin.getLogger().severe("Could not persist buyer limit rollback; the sale limit may remain consumed.");
        return false;
    }

    public boolean isBroken() { return broken; }

    private boolean save() {
        Path temporary = file.resolveSibling("buyer-limits.yml.tmp");
        try {
            Files.createDirectories(file.getParent());
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.set("version", 1);
            List<Map<String, Object>> rows = new ArrayList<>();
            for (Map.Entry<LimitTracker.Key, LimitTracker.Entry> entry : tracker.snapshot().entrySet()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("player", entry.getKey().playerId().toString());
                row.put("profile", entry.getKey().profile());
                row.put("material", entry.getKey().material());
                row.put("window-started-at", entry.getValue().windowStartedAt());
                row.put("sold", entry.getValue().sold());
                rows.add(row);
            }
            yaml.set("entries", rows);
            yaml.save(temporary.toFile());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not atomically save buyer-limits.yml", e);
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupError) {
                plugin.getLogger().log(Level.WARNING, "Could not remove temporary buyer-limits.yml", cleanupError);
            }
            return false;
        }
    }

    private static String stringValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("Missing " + key + " in buyer-limits.yml");
        }
        return text;
    }

    private static long longValue(Map<?, ?> row, String key) {
        Object value = row.get(key);
        if (!(value instanceof Number number)) throw new IllegalArgumentException("Invalid " + key + " in buyer-limits.yml");
        return new java.math.BigDecimal(number.toString()).longValueExact();
    }
}
