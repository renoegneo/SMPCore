package com.maxut.smpcore.buyer;

import com.maxut.smpcore.config.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BuyerMenu implements InventoryHolder {
    private final BuyerProfile profile;
    private final String shopkeeperId;
    private final Inventory inventory;
    private final Map<Integer, Offer> offerSlots = new LinkedHashMap<>();

    public BuyerMenu(Player player, String shopkeeperId, BuyerProfile profile, BuyerConfig config,
                     LimitStore limits, Economy economy, MessageService messages) {
        this.profile = profile;
        this.shopkeeperId = shopkeeperId;
        this.inventory = Bukkit.createInventory(this, 27,
                Component.text(profile.title()).decoration(TextDecoration.ITALIC, false));
        refresh(player, config, limits, economy, messages);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }

    public String shopkeeperId() { return shopkeeperId; }

    public BuyerProfile profile() { return profile; }

    public Offer offerAt(int slot) { return offerSlots.get(slot); }

    public void refresh(Player player, BuyerConfig config, LimitStore limits,
                       Economy economy, MessageService messages) {
        inventory.clear();
        offerSlots.clear();
        ItemStack filler = namedItem(Material.GRAY_STAINED_GLASS_PANE,
                messages.getWithoutPrefix("buyer.menu.filler"));
        for (int slot = 0; slot < 9; slot++) inventory.setItem(slot, filler.clone());
        for (int slot = 18; slot < 27; slot++) inventory.setItem(slot, filler.clone());

        int firstOfferSlot = 9 + (9 - profile.offers().size()) / 2;
        for (int i = 0; i < profile.offers().size(); i++) {
            Offer offer = profile.offers().get(i);
            int slot = firstOfferSlot + i;
            inventory.setItem(slot, createOfferIcon(player, offer, config, limits, messages));
            offerSlots.put(slot, offer);
        }

        inventory.setItem(21, createPlayerHead(player, economy, messages));
        inventory.setItem(22, createLimitClock(player, config, limits, messages));
        inventory.setItem(26, namedItem(Material.BARRIER, messages.getWithoutPrefix("buyer.menu.close")));
    }

    private ItemStack createOfferIcon(Player player, Offer offer, BuyerConfig config,
                                      LimitStore limits, MessageService messages) {
        Material material = Material.valueOf(offer.material());
        ItemStack icon = new ItemStack(material, offer.amount());
        ItemMeta meta = icon.getItemMeta();
        List<Component> lore = new ArrayList<>();
        BigDecimal unitPrice = offer.price().divide(BigDecimal.valueOf(offer.amount()), 2, java.math.RoundingMode.DOWN);
        int maxLimit = config.limit(offer);
        LimitTracker.Key key = new LimitTracker.Key(player.getUniqueId(), profile.id(), offer.material());
        LimitTracker.Status status = limits.status(key, maxLimit, System.currentTimeMillis(), config.limitWindowMillis());
        int available = cleanCount(player, material);

        lore.add(message(messages, "buyer.menu.price-batch", "price",
                offer.price().setScale(2, java.math.RoundingMode.DOWN).toPlainString()));
        lore.add(message(messages, "buyer.menu.price-unit", "price", unitPrice.toPlainString()));
        lore.add(message(messages, "buyer.menu.available", "available", String.valueOf(available)));
        lore.add(message(messages, "buyer.menu.limit", "remaining", String.valueOf(status.remaining())));
        lore.add(message(messages, "buyer.menu.reset-time", "time", duration(status.millisUntilReset(System.currentTimeMillis()))));
        lore.add(messages.getWithoutPrefix("buyer.menu.left-click"));
        lore.add(messages.getWithoutPrefix("buyer.menu.right-click"));
        meta.lore(lore.stream().map(BuyerMenu::noItalic).toList());
        icon.setItemMeta(meta);
        return icon;
    }

    private ItemStack createPlayerHead(Player player, Economy economy, MessageService messages) {
        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        if (head.getItemMeta() instanceof SkullMeta meta) {
            meta.setOwningPlayer(player);
            meta.displayName(noItalic(messages.getWithoutPrefix("buyer.menu.player")));
            double balance = economy == null ? 0.0 : economy.getBalance(player);
            meta.lore(List.of(noItalic(message(messages, "buyer.menu.balance", "balance",
                    String.format(Locale.ROOT, "%.2f", balance)))));
            head.setItemMeta(meta);
        }
        return head;
    }

    private ItemStack createLimitClock(Player player, BuyerConfig config, LimitStore limits,
                                       MessageService messages) {
        ItemStack clock = new ItemStack(Material.CLOCK);
        ItemMeta meta = clock.getItemMeta();
        long nearest = Long.MAX_VALUE;
        for (Offer offer : profile.offers()) {
            LimitTracker.Key key = new LimitTracker.Key(player.getUniqueId(), profile.id(), offer.material());
            LimitTracker.Status status = limits.status(key, config.limit(offer),
                    System.currentTimeMillis(), config.limitWindowMillis());
            long remaining = status.millisUntilReset(System.currentTimeMillis());
            if (remaining > 0 && remaining < nearest) nearest = remaining;
        }
        if (nearest == Long.MAX_VALUE) {
            meta.displayName(noItalic(messages.getWithoutPrefix("buyer.menu.no-reset")));
        } else {
            meta.displayName(noItalic(message(messages, "buyer.menu.next-reset", "time", duration(nearest))));
        }
        clock.setItemMeta(meta);
        return clock;
    }

    private static int cleanCount(Player player, Material material) {
        ItemStack clean = new ItemStack(material);
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.isSimilar(clean)) count += item.getAmount();
        }
        return count;
    }

    private static ItemStack namedItem(Material material, Component name) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(noItalic(name));
        item.setItemMeta(meta);
        return item;
    }

    private static Component noItalic(Component component) {
        return component.decoration(TextDecoration.ITALIC, false);
    }

    private static Component message(MessageService messages, String key, String placeholder, String value) {
        return messages.getWithoutPrefix(key, Placeholder.unparsed(placeholder, value));
    }

    private static String duration(long millis) {
        long seconds = Math.max(0, millis / 1000L);
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60L, seconds % 60L);
    }
}
