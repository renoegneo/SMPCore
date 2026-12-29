package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityTransformEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.persistence.PersistentDataType;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public final class ShopkeeperNpcListener implements Listener {
    private final SmpCorePlugin plugin;
    private final BuyerConfig config;
    private final ShopkeeperStore store;
    private final BuyerMenuListener menus;
    private final NamespacedKey idKey;
    private final Map<String, Villager> loaded = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastHitAt = new ConcurrentHashMap<>();

    public ShopkeeperNpcListener(SmpCorePlugin plugin, BuyerConfig config,
                                 ShopkeeperStore store, BuyerMenuListener menus) {
        this.plugin = plugin;
        this.config = config;
        this.store = store;
        this.menus = menus;
        this.idKey = new NamespacedKey(plugin, "shopkeeper_id");
    }

    public Villager spawn(String id, String name, Location location) {
        if (location.getWorld() == null) return null;
        try {
            Villager villager = location.getWorld().spawn(location, Villager.class, entity -> {
                entity.getPersistentDataContainer().set(idKey, PersistentDataType.STRING, id);
                configure(entity, name);
            });
            if (villager == null || !villager.isValid() || villager.isDead()) {
                if (villager != null) villager.remove();
                return null;
            }
            return villager;
        } catch (RuntimeException e) {
            plugin.getLogger().log(Level.WARNING, "Could not spawn shopkeeper " + id, e);
            return null;
        }
    }

    public void track(String id, Villager villager) {
        loaded.put(key(id), villager);
    }

    public void removeEntity(ShopkeeperData data) {
        Villager entity = loaded.remove(key(data.id()));
        if (entity == null || !entity.isValid()) {
            Entity found = Bukkit.getEntity(data.entityId());
            if (found instanceof Villager villager) entity = villager;
        }
        if (entity != null && entity.isValid()) entity.remove();
    }

    public boolean isAlive(ShopkeeperData data) {
        if (data.dead()) return false;
        Entity entity = Bukkit.getEntity(data.entityId());
        if (entity instanceof Villager villager) return villager.isValid() && !villager.isDead();
        Villager cached = loaded.get(key(data.id()));
        return cached == null || cached.isValid() && !cached.isDead();
    }

    public void updateName(ShopkeeperData data) {
        Villager entity = loaded.get(key(data.id()));
        if (entity == null || !entity.isValid()) {
            Entity found = Bukkit.getEntity(data.entityId());
            if (found instanceof Villager villager) entity = villager;
        }
        if (entity != null && entity.isValid()) configure(entity, data.name());
    }

    public void scanLoadedEntities() {
        for (World world : Bukkit.getWorlds()) {
            for (Entity entity : world.getEntities()) validateLoaded(entity);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onInteract(PlayerInteractEntityEvent event) {
        String id = shopkeeperId(event.getRightClicked());
        if (id == null) return;
        event.setCancelled(true);
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;

        ShopkeeperData data = store.get(id);
        if (data == null || data.dead() || !data.entityId().equals(event.getRightClicked().getUniqueId())) return;
        BuyerProfile profile = config.profile(data.profileId());
        if (profile == null) {
            plugin.getLogger().warning("Shopkeeper " + data.id() + " references missing buyer profile "
                    + data.profileId() + ".");
            return;
        }
        if (!config.enabled()) return;
        menus.open(event.getPlayer(), data.id(), profile);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onDamage(EntityDamageEvent event) {
        String id = shopkeeperId(event.getEntity());
        if (id == null) return;
        event.setCancelled(true);
        if (!(event instanceof EntityDamageByEntityEvent byEntity)
                || !(byEntity.getDamager() instanceof Player attacker)) {
            return;
        }

        ShopkeeperData data = store.get(id);
        if (data == null || data.dead() || !data.fun()
                || !data.entityId().equals(event.getEntity().getUniqueId())) {
            return;
        }
        long now = System.nanoTime();
        Long previous = lastHitAt.get(attacker.getUniqueId());
        if (previous != null && now - previous < 500_000_000L) return;

        int hits = data.hits() + 1;
        if (!store.update(id, current -> hits >= config.funHits()
                ? current.killed(hits)
                : current.withHits(hits))) {
            plugin.getLogger().warning("Could not save fun hit for shopkeeper " + data.id() + ".");
            return;
        }
        lastHitAt.put(attacker.getUniqueId(), now);
        if (hits >= config.funHits()) kill(attacker, data.id(), event.getEntity());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = false)
    public void onTransform(EntityTransformEvent event) {
        if (shopkeeperId(event.getEntity()) != null) event.setCancelled(true);
    }

    @EventHandler
    public void onDeath(EntityDeathEvent event) {
        String id = shopkeeperId(event.getEntity());
        if (id == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        ShopkeeperData data = store.get(id);
        if (data != null && !data.dead()) {
            store.update(id, current -> current.killed(current.hits()));
            menus.closeForShopkeeper(id);
        }
        loaded.remove(key(id));
    }

    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity entity : event.getEntities()) validateLoaded(entity);
    }

    @EventHandler
    public void onEntitiesUnload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            String id = shopkeeperId(entity);
            if (id != null) loaded.remove(key(id), entity);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastHitAt.remove(event.getPlayer().getUniqueId());
    }

    private void validateLoaded(Entity entity) {
        if (store.isBroken()) return;
        String id = shopkeeperId(entity);
        if (id == null) return;
        ShopkeeperData data = store.get(id);
        if (!(entity instanceof Villager) || entity.isDead() || data == null || data.dead()
                || !data.entityId().equals(entity.getUniqueId())) {
            entity.remove();
            return;
        }
        Villager villager = (Villager) entity;
        configure(villager, data.name());
        loaded.put(key(data.id()), villager);
    }

    private void configure(Villager villager, String name) {
        villager.setAI(false);
        villager.setSilent(true);
        villager.setCollidable(false);
        villager.setPersistent(true);
        villager.setRemoveWhenFarAway(false);
        villager.setCustomNameVisible(true);
        villager.customName(Component.text(name));
    }

    private void kill(Player attacker, String id, Entity entity) {
        ShopkeeperData data = store.get(id);
        if (data == null) return;
        menus.closeForShopkeeper(id);
        loaded.remove(key(id));
        entity.remove();
        Bukkit.broadcast(plugin.getMessageService().getWithPrefixKey("buyer.killed", "buyer-prefix",
                Placeholder.unparsed("player", attacker.getName()),
                Placeholder.unparsed("npc", data.name())));
    }

    private String shopkeeperId(Entity entity) {
        return entity.getPersistentDataContainer().get(idKey, PersistentDataType.STRING);
    }

    private static String key(String id) {
        return id.toLowerCase(java.util.Locale.ROOT);
    }
}
