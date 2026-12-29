package com.maxut.smpcore.buyer;

import com.maxut.smpcore.SmpCorePlugin;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.entity.Villager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class ShopkeeperCommand {
    private final SmpCorePlugin plugin;
    private final BuyerConfig config;
    private final ShopkeeperStore store;
    private final ShopkeeperNpcListener npcs;
    private final BuyerMenuListener menus;

    public ShopkeeperCommand(SmpCorePlugin plugin, BuyerConfig config, ShopkeeperStore store,
                             ShopkeeperNpcListener npcs, BuyerMenuListener menus) {
        this.plugin = plugin;
        this.config = config;
        this.store = store;
        this.npcs = npcs;
        this.menus = menus;
    }

    public boolean execute(CommandSender sender, String[] args) {
        if (args.length == 0) return usage(sender);
        if (store.isBroken()) {
            send(sender, "buyer.shopkeeper-storage-error");
            return true;
        }
        if (args[0].equalsIgnoreCase("create")) return create(sender, args);
        if (args[0].equalsIgnoreCase("remove")) return remove(sender, args);
        if (args[0].equalsIgnoreCase("list")) return list(sender, args);
        if (args.length >= 2 && args[1].equalsIgnoreCase("revive")) return revive(sender, args);
        return edit(sender, args);
    }

    public List<String> complete(String[] args) {
        List<String> result = new ArrayList<>();
        if (args.length == 1) {
            addMatches(result, args[0], "create", "remove", "list");
            for (ShopkeeperData data : store.all()) addMatch(result, args[0], data.id());
        } else if (args.length == 2 && args[0].equalsIgnoreCase("remove")) {
            for (ShopkeeperData data : store.all()) addMatch(result, args[1], data.id());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("create")) {
            for (String id : config.profiles().keySet()) addMatch(result, args[2], id);
        } else if (args.length == 2 && store.get(args[0]) != null) {
            addMatches(result, args[1], "name", "profile", "fun", "revive");
        } else if (args.length == 3 && args[1].equalsIgnoreCase("profile")
                && store.get(args[0]) != null) {
            for (String id : config.profiles().keySet()) addMatch(result, args[2], id);
        } else if (args.length == 3 && args[1].equalsIgnoreCase("fun")
                && store.get(args[0]) != null) {
            addMatches(result, args[2], "true", "false");
        }
        return result;
    }

    private boolean create(CommandSender sender, String[] args) {
        if (args.length != 3 || !(sender instanceof Player player)) {
            send(sender, args.length == 3 ? "buyer.player-only" : "buyer.shopkeeper-usage");
            return true;
        }
        String id = args[1];
        if (!ShopkeeperStore.validId(id)) {
            send(sender, "buyer.invalid-shopkeeper-id",
                    Placeholder.unparsed("id", id));
            return true;
        }
        if (store.get(id) != null) {
            send(sender, "buyer.shopkeeper-exists", Placeholder.unparsed("id", id));
            return true;
        }
        BuyerProfile profile = config.profile(args[2]);
        if (profile == null) {
            send(sender, "buyer.profile-not-found", Placeholder.unparsed("profile", args[2]));
            return true;
        }

        Villager entity = npcs.spawn(id, profile.title(), player.getLocation());
        if (entity == null) {
            send(sender, "buyer.shopkeeper-spawn-error");
            return true;
        }
        Location location = entity.getLocation();
        ShopkeeperData data = new ShopkeeperData(id, profile.id(), entity.getUniqueId(),
                location.getWorld().getUID(), location.getWorld().getName(), location.getX(),
                location.getY(), location.getZ(), location.getYaw(), location.getPitch(),
                profile.title(), false, false, 0);
        if (!store.add(data)) {
            entity.remove();
            send(sender, "buyer.shopkeeper-save-error");
            return true;
        }
        npcs.track(id, entity);
        send(sender, "buyer.shopkeeper-created", Placeholder.unparsed("id", id));
        return true;
    }

    private boolean remove(CommandSender sender, String[] args) {
        if (args.length != 2) return usage(sender);
        ShopkeeperData data = store.get(args[1]);
        if (data == null) {
            send(sender, "buyer.shopkeeper-not-found", Placeholder.unparsed("id", args[1]));
            return true;
        }
        if (!store.remove(data.id())) {
            send(sender, "buyer.shopkeeper-save-error");
            return true;
        }
        menus.closeForShopkeeper(data.id());
        npcs.removeEntity(data);
        send(sender, "buyer.shopkeeper-removed", Placeholder.unparsed("id", data.id()));
        return true;
    }

    private boolean list(CommandSender sender, String[] args) {
        if (args.length != 1) return usage(sender);
        send(sender, "buyer.shopkeeper-list-header");
        for (ShopkeeperData data : store.all().stream()
                .sorted(Comparator.comparing(ShopkeeperData::id, String.CASE_INSENSITIVE_ORDER)).toList()) {
            String statusKey = data.dead() || !npcs.isAlive(data)
                    ? "buyer.shopkeeper-list-entry-dead" : "buyer.shopkeeper-list-entry-alive";
            send(sender, statusKey,
                    Placeholder.unparsed("id", data.id()),
                    Placeholder.unparsed("profile", data.profileId()),
                    Placeholder.unparsed("fun", String.valueOf(data.fun())),
                    Placeholder.unparsed("x", decimal(data.x())),
                    Placeholder.unparsed("y", decimal(data.y())),
                    Placeholder.unparsed("z", decimal(data.z())));
        }
        return true;
    }

    private boolean revive(CommandSender sender, String[] args) {
        if (args.length != 2) return usage(sender);
        ShopkeeperData data = store.get(args[0]);
        if (data == null) {
            send(sender, "buyer.shopkeeper-not-found", Placeholder.unparsed("id", args[0]));
            return true;
        }
        if (!data.dead()) {
            send(sender, "buyer.shopkeeper-not-dead", Placeholder.unparsed("id", data.id()));
            return true;
        }
        World world = Bukkit.getWorld(data.worldId());
        if (world == null) world = Bukkit.getWorld(data.worldName());
        if (world == null) {
            send(sender, "buyer.shopkeeper-world-missing");
            return true;
        }
        npcs.removeEntity(data);
        Villager entity = npcs.spawn(data.id(), data.name(),
                new Location(world, data.x(), data.y(), data.z(), data.yaw(), data.pitch()));
        if (entity == null) {
            send(sender, "buyer.shopkeeper-spawn-error");
            return true;
        }
        if (!store.update(data.id(), current -> current.revived(entity.getUniqueId()))) {
            entity.remove();
            send(sender, "buyer.shopkeeper-save-error");
            return true;
        }
        npcs.track(data.id(), entity);
        send(sender, "buyer.shopkeeper-revived", Placeholder.unparsed("id", data.id()));
        return true;
    }

    private boolean edit(CommandSender sender, String[] args) {
        if (args.length < 3) return usage(sender);
        ShopkeeperData data = store.get(args[0]);
        if (data == null) {
            send(sender, "buyer.shopkeeper-not-found", Placeholder.unparsed("id", args[0]));
            return true;
        }
        String property = args[1].toLowerCase(Locale.ROOT);
        if (property.equals("name")) {
            String name = String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim();
            if (name.isBlank()) return usage(sender);
            if (!store.update(data.id(), current -> current.withName(name))) {
                send(sender, "buyer.shopkeeper-save-error");
                return true;
            }
            npcs.updateName(store.get(data.id()));
            send(sender, "buyer.shopkeeper-name-updated", Placeholder.unparsed("id", data.id()));
            return true;
        }
        if (args.length != 3) return usage(sender);
        if (property.equals("profile")) {
            BuyerProfile profile = config.profile(args[2]);
            if (profile == null) {
                send(sender, "buyer.profile-not-found", Placeholder.unparsed("profile", args[2]));
                return true;
            }
            if (!store.update(data.id(), current -> current.withProfile(profile.id()))) {
                send(sender, "buyer.shopkeeper-save-error");
                return true;
            }
            menus.closeForShopkeeper(data.id());
            send(sender, "buyer.shopkeeper-profile-updated", Placeholder.unparsed("id", data.id()));
            return true;
        }
        if (property.equals("fun")) {
            if (!args[2].equalsIgnoreCase("true") && !args[2].equalsIgnoreCase("false")) return usage(sender);
            boolean fun = Boolean.parseBoolean(args[2]);
            if (!store.update(data.id(), current -> current.withFun(fun))) {
                send(sender, "buyer.shopkeeper-save-error");
                return true;
            }
            send(sender, "buyer.shopkeeper-fun-updated",
                    Placeholder.unparsed("id", data.id()),
                    Placeholder.unparsed("fun", String.valueOf(fun)));
            return true;
        }
        return usage(sender);
    }

    private boolean usage(CommandSender sender) {
        send(sender, "buyer.shopkeeper-usage");
        return true;
    }

    private void send(CommandSender sender, String key, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... placeholders) {
        plugin.getMessageService().sendWithPrefixKey(sender, key, "buyer-prefix", placeholders);
    }

    private static String decimal(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static void addMatches(List<String> result, String prefix, String... values) {
        for (String value : values) addMatch(result, prefix, value);
    }

    private static void addMatch(List<String> result, String prefix, String value) {
        if (value.toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) result.add(value);
    }
}
