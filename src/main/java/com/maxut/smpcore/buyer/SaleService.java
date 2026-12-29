package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import com.maxut.smpcore.adminmode.AdminModeService;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.math.BigDecimal;
import java.util.logging.Level;

public final class SaleService {
    public enum Code {
        SOLD,
        BUYER_DISABLED,
        ADMIN_MODE,
        CREATIVE_MODE,
        STORAGE_ERROR,
        ECONOMY_UNAVAILABLE,
        ITEMS_OR_LIMIT,
        PRICE_TOO_LOW,
        DEPOSIT_FAILED,
        ROLLBACK_FAILED
    }

    public record Result(Code code, SaleCalculator.Quote quote, BigDecimal payment, int itemCount,
                         String material) {}

    private final SmpCorePlugin plugin;
    private final BuyerConfig config;
    private final LimitStore limits;
    private final Economy economy;

    public SaleService(SmpCorePlugin plugin, BuyerConfig config, LimitStore limits, Economy economy) {
        this.plugin = plugin;
        this.config = config;
        this.limits = limits;
        this.economy = economy;
    }

    public Result sell(Player player, BuyerProfile profile, Offer offer, SaleCalculator.Click click) {
        if (!config.enabled()) return result(Code.BUYER_DISABLED, null, BigDecimal.ZERO, 0, offer);
        AdminModeService adminMode = plugin.getAdminModeService();
        if (adminMode != null && adminMode.isInAdminMode(player.getUniqueId())) {
            return result(Code.ADMIN_MODE, null, BigDecimal.ZERO, 0, offer);
        }
        if (player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            return result(Code.CREATIVE_MODE, null, BigDecimal.ZERO, 0, offer);
        }
        if (limits.isBroken()) return result(Code.STORAGE_ERROR, null, BigDecimal.ZERO, 0, offer);
        if (economy == null) return result(Code.ECONOMY_UNAVAILABLE, null, BigDecimal.ZERO, 0, offer);

        Material material = Material.valueOf(offer.material());
        int available = countCleanItems(player, material);
        int limit = config.limit(offer);
        long now = System.currentTimeMillis();
        LimitTracker.Key key = new LimitTracker.Key(player.getUniqueId(), profile.id(), offer.material());
        LimitTracker.Status status = limits.status(key, limit, now, config.limitWindowMillis());
        SaleCalculator.Quote quote = SaleCalculator.calculate(offer, available, status.remaining(), click);
        if (quote.status() == SaleCalculator.Status.NOT_ENOUGH_ITEMS
                || quote.status() == SaleCalculator.Status.LIMIT_REACHED) {
            return new Result(Code.ITEMS_OR_LIMIT, quote, BigDecimal.ZERO, 0, offer.material());
        }
        if (quote.status() == SaleCalculator.Status.PRICE_TOO_LOW) {
            return new Result(Code.PRICE_TOO_LOW, quote, BigDecimal.ZERO, 0, offer.material());
        }

        LimitStore.ReserveResult reservationResult = limits.reserve(key, quote.itemCount(), limit,
                now, config.limitWindowMillis());
        if (reservationResult.status() == LimitStore.ReserveStatus.STORAGE_ERROR) {
            return result(Code.STORAGE_ERROR, quote, BigDecimal.ZERO, 0, offer);
        }
        if (reservationResult.status() == LimitStore.ReserveStatus.LIMIT_REACHED) {
            LimitTracker.Status updatedStatus = limits.status(key, limit, now, config.limitWindowMillis());
            SaleCalculator.Quote updatedQuote = SaleCalculator.calculate(offer, available,
                    updatedStatus.remaining(), click);
            return new Result(Code.ITEMS_OR_LIMIT, updatedQuote, BigDecimal.ZERO, 0, offer.material());
        }

        ItemStack[] originalStorage = cloneItems(player.getInventory().getStorageContents());
        try {
            if (!removeCleanItems(player, material, quote.itemCount())) {
                boolean rolledBack = rollback(player, originalStorage, reservationResult.reservation());
                return result(rolledBack ? Code.STORAGE_ERROR : Code.ROLLBACK_FAILED, quote,
                        BigDecimal.ZERO, 0, offer);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not remove buyer items for " + player.getName(), e);
            boolean rolledBack = rollback(player, originalStorage, reservationResult.reservation());
            return result(rolledBack ? Code.STORAGE_ERROR : Code.ROLLBACK_FAILED,
                    quote, BigDecimal.ZERO, 0, offer);
        }

        try {
            EconomyResponse response = economy.depositPlayer(player, quote.payment().doubleValue());
            if (response == null || !response.transactionSuccess()) {
                boolean rolledBack = rollback(player, originalStorage, reservationResult.reservation());
                if (!rolledBack) {
                    plugin.getLogger().severe("Could not fully roll back failed buyer sale for " + player.getName());
                    return result(Code.ROLLBACK_FAILED, quote, BigDecimal.ZERO, 0, offer);
                }
                return result(Code.DEPOSIT_FAILED, quote, BigDecimal.ZERO, 0, offer);
            }
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.SEVERE, "Economy provider failed during buyer sale for "
                    + player.getName(), e);
            boolean rolledBack = rollback(player, originalStorage, reservationResult.reservation());
            return result(rolledBack ? Code.DEPOSIT_FAILED : Code.ROLLBACK_FAILED,
                    quote, BigDecimal.ZERO, 0, offer);
        }
        return result(Code.SOLD, quote, quote.payment(), quote.itemCount(), offer);
    }

    private boolean rollback(Player player, ItemStack[] originalStorage, LimitTracker.Reservation reservation) {
        boolean inventoryRestored = true;
        try {
            player.getInventory().setStorageContents(originalStorage);
        } catch (RuntimeException e) {
            inventoryRestored = false;
            plugin.getLogger().log(Level.SEVERE, "Could not restore items after failed buyer sale for "
                    + player.getName(), e);
        }
        boolean limitRestored = limits.rollback(reservation);
        return inventoryRestored && limitRestored;
    }

    private static int countCleanItems(Player player, Material material) {
        ItemStack clean = new ItemStack(material);
        int count = 0;
        for (ItemStack item : player.getInventory().getStorageContents()) {
            if (item != null && item.isSimilar(clean)) count += item.getAmount();
        }
        return count;
    }

    private static boolean removeCleanItems(Player player, Material material, int amount) {
        ItemStack clean = new ItemStack(material);
        ItemStack[] contents = player.getInventory().getStorageContents();
        int remaining = amount;
        for (int i = 0; i < contents.length && remaining > 0; i++) {
            ItemStack item = contents[i];
            if (item == null || !item.isSimilar(clean)) continue;
            int removed = Math.min(item.getAmount(), remaining);
            remaining -= removed;
            if (removed == item.getAmount()) {
                contents[i] = null;
            } else {
                item.setAmount(item.getAmount() - removed);
            }
        }
        if (remaining > 0) return false;
        player.getInventory().setStorageContents(contents);
        return true;
    }

    private static ItemStack[] cloneItems(ItemStack[] contents) {
        ItemStack[] result = new ItemStack[contents.length];
        for (int i = 0; i < contents.length; i++) {
            result[i] = contents[i] == null ? null : contents[i].clone();
        }
        return result;
    }

    private static Result result(Code code, SaleCalculator.Quote quote, BigDecimal payment,
                                 int count, Offer offer) {
        return new Result(code, quote, payment, count, offer.material());
    }
}
