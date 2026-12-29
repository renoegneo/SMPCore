package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

public final class BuyerConfig {
    private final SmpCorePlugin plugin;
    private boolean enabled;
    private long limitWindowMillis;
    private int funHits;
    private Map<String, BuyerProfile> profiles = Map.of();

    public BuyerConfig(SmpCorePlugin plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        enabled = plugin.getConfig().getBoolean("modules.buyer.enabled", true);
        long minutes = plugin.getConfig().getLong("modules.buyer.limit-window-minutes", 60L);
        if (minutes <= 0 || minutes > Long.MAX_VALUE / 60_000L) {
            plugin.getLogger().warning("Invalid modules.buyer.limit-window-minutes; using default 60.");
            minutes = 60L;
        }
        limitWindowMillis = minutes * 60_000L;

        funHits = plugin.getConfig().getInt("modules.buyer.fun-hits", 3);
        if (funHits < 1) {
            plugin.getLogger().warning("Invalid modules.buyer.fun-hits; using default 3.");
            funHits = 3;
        }

        Map<String, BuyerProfile> loaded = new LinkedHashMap<>();
        ConfigurationSection section = plugin.getConfig().getConfigurationSection("modules.buyer.profiles");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                BuyerProfile profile = readProfile(id, section.getConfigurationSection(id));
                if (profile != null) loaded.put(profile.id(), profile);
            }
        }
        profiles = Collections.unmodifiableMap(new LinkedHashMap<>(loaded));
    }

    public boolean enabled() { return enabled; }
    public long limitWindowMillis() { return limitWindowMillis; }
    public int funHits() { return funHits; }
    public Map<String, BuyerProfile> profiles() { return profiles; }
    public BuyerProfile profile(String id) { return id == null ? null : profiles.get(id.toLowerCase(java.util.Locale.ROOT)); }

    public int limit(Offer offer) {
        if (offer.limit() != null) return offer.limit();
        Material material = Material.valueOf(offer.material());
        return SaleCalculator.defaultLimit(material.getMaxStackSize());
    }

    private BuyerProfile readProfile(String id, ConfigurationSection section) {
        if (section == null) {
            plugin.getLogger().warning("Skipping buyer profile " + id + ": profile section is missing.");
            return null;
        }
        String title = section.getString("title");
        if (title == null || title.isBlank()) {
            plugin.getLogger().warning("Skipping buyer profile " + id + ": title is missing.");
            return null;
        }
        List<?> configuredOffers = section.getList("offers", List.of());
        List<Offer> offers = new ArrayList<>();
        Set<String> materials = new HashSet<>();
        for (int i = 0; i < configuredOffers.size(); i++) {
            if (offers.size() == 9) {
                plugin.getLogger().warning("Skipping buyer profile " + id + " offer " + (i + 1)
                        + ": profiles may have at most 9 valid offers.");
                continue;
            }
            Object configuredOffer = configuredOffers.get(i);
            if (!(configuredOffer instanceof Map<?, ?> offerValues)) {
                plugin.getLogger().warning("Skipping invalid buyer offer " + (i + 1)
                        + " in profile " + id + ": offer must be a mapping.");
                continue;
            }
            Offer offer = readOffer(id, i + 1, offerValues);
            if (offer == null) continue;
            if (!materials.add(offer.material())) {
                plugin.getLogger().warning("Skipping duplicate buyer material " + offer.material()
                        + " in profile " + id + ".");
                continue;
            }
            offers.add(offer);
        }
        if (offers.isEmpty()) {
            plugin.getLogger().warning("Skipping buyer profile " + id + ": it has no valid offers.");
            return null;
        }
        return new BuyerProfile(id.toLowerCase(java.util.Locale.ROOT), title, offers);
    }

    private Offer readOffer(String profile, int index, Map<?, ?> values) {
        try {
            Object rawMaterial = values.get("material");
            if (!(rawMaterial instanceof String materialName)) throw new IllegalArgumentException("material is missing");
            Material material = Material.matchMaterial(materialName);
            if (material == null || !material.isItem()) throw new IllegalArgumentException("material is not an item");
            int amount = exactPositiveInt(values.get("amount"), "amount");
            if (amount > 127) throw new IllegalArgumentException("amount exceeds the supported item stack size");
            BigDecimal price = positiveDecimal(values.get("price"), "price");
            Integer limit = values.containsKey("limit")
                    ? exactPositiveInt(values.get("limit"), "limit")
                    : null;
            return new Offer(material.name(), amount, price, limit);
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING,
                    "Skipping invalid buyer offer " + index + " in profile " + profile + ": " + e.getMessage());
            return null;
        }
    }

    private static int exactPositiveInt(Object value, String field) {
        if (!(value instanceof Number number)) throw new IllegalArgumentException(field + " must be an integer");
        try {
            int result = new BigDecimal(number.toString()).intValueExact();
            if (result <= 0) throw new IllegalArgumentException(field + " must be positive");
            return result;
        } catch (NumberFormatException | ArithmeticException e) {
            throw new IllegalArgumentException(field + " must be a positive integer");
        }
    }

    private static BigDecimal positiveDecimal(Object value, String field) {
        if (!(value instanceof Number number)) throw new IllegalArgumentException(field + " must be a number");
        try {
            BigDecimal result = new BigDecimal(number.toString());
            if (result.signum() <= 0 || !Double.isFinite(result.doubleValue())) {
                throw new IllegalArgumentException(field + " must be a positive finite number");
            }
            return result;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a finite number");
        }
    }
}
