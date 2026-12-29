package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import com.maxut.smpcore.config.MessageService;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.milkbowl.vault.economy.Economy;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

public final class BuyerMenuListener implements Listener {
    private final SmpCorePlugin plugin;
    private final BuyerConfig config;
    private final LimitStore limits;
    private final SaleService sales;
    private final Economy economy;
    private final MessageService messages;

    public BuyerMenuListener(SmpCorePlugin plugin, BuyerConfig config, LimitStore limits, SaleService sales,
                             Economy economy, MessageService messages) {
        this.plugin = plugin;
        this.config = config;
        this.limits = limits;
        this.sales = sales;
        this.economy = economy;
        this.messages = messages;
    }

    public void open(Player player, String shopkeeperId, BuyerProfile profile) {
        BuyerMenu menu = new BuyerMenu(player, shopkeeperId, profile, config, limits, economy, messages);
        player.openInventory(menu.getInventory());
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof BuyerMenu menu)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)
                || event.getClickedInventory() != event.getView().getTopInventory()) return;

        SaleCalculator.Click click;
        if (event.getClick() == ClickType.LEFT) {
            click = SaleCalculator.Click.BATCH;
        } else if (event.getClick() == ClickType.RIGHT) {
            click = SaleCalculator.Click.SINGLE;
        } else {
            return;
        }

        if (event.getRawSlot() == 26) {
            player.getScheduler().run(plugin, task -> player.closeInventory(), null);
            return;
        }
        Offer offer = menu.offerAt(event.getRawSlot());
        if (offer == null) return;
        SaleService.Result result = sales.sell(player, menu.profile(), offer, click);
        sendResult(player, result);
        menu.refresh(player, config, limits, economy, messages);
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof BuyerMenu) event.setCancelled(true);
    }

    public void closeAll() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof BuyerMenu) {
                player.closeInventory();
            }
        }
    }

    public void closeForShopkeeper(String shopkeeperId) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.getOpenInventory().getTopInventory().getHolder() instanceof BuyerMenu menu
                    && menu.shopkeeperId().equalsIgnoreCase(shopkeeperId)) {
                player.closeInventory();
            }
        }
    }

    private void sendResult(Player player, SaleService.Result result) {
        switch (result.code()) {
            case SOLD -> messages.sendWithPrefixKey(player, "buyer.sale-success", "buyer-prefix",
                    Placeholder.unparsed("amount", String.valueOf(result.itemCount())),
                    Placeholder.component("material", Component.translatable(
                            Material.valueOf(result.material()).getItemTranslationKey())),
                    Placeholder.unparsed("price", result.payment().toPlainString()));
            case BUYER_DISABLED -> messages.sendWithPrefixKey(player, "buyer.disabled", "buyer-prefix");
            case ADMIN_MODE -> messages.sendWithPrefixKey(player, "buyer.adminmode", "buyer-prefix");
            case CREATIVE_MODE -> messages.sendWithPrefixKey(player, "buyer.creative", "buyer-prefix");
            case STORAGE_ERROR -> messages.sendWithPrefixKey(player, "buyer.storage-error", "buyer-prefix");
            case ECONOMY_UNAVAILABLE -> messages.sendWithPrefixKey(player, "buyer.economy-unavailable", "buyer-prefix");
            case ITEMS_OR_LIMIT -> {
                SaleCalculator.Quote quote = result.quote();
                messages.sendWithPrefixKey(player, "buyer.not-enough", "buyer-prefix",
                        Placeholder.unparsed("available", String.valueOf(quote.available())),
                        Placeholder.unparsed("remaining", String.valueOf(quote.remainingLimit())),
                        Placeholder.unparsed("required", String.valueOf(quote.required())));
            }
            case PRICE_TOO_LOW -> messages.sendWithPrefixKey(player, "buyer.price-too-low", "buyer-prefix");
            case DEPOSIT_FAILED -> messages.sendWithPrefixKey(player, "buyer.deposit-failed", "buyer-prefix");
            case ROLLBACK_FAILED -> messages.sendWithPrefixKey(player, "buyer.rollback-failed", "buyer-prefix");
        }
    }
}
