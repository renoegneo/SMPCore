package com.maxut.smpcore.adminmode;

import com.earth2me.essentials.Essentials;
import com.earth2me.essentials.User;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class EssentialsVanishHook {
    private EssentialsVanishHook() {}

    public static VanishController create() {
        Essentials essentials = (Essentials) Bukkit.getPluginManager().getPlugin("Essentials");
        if (essentials == null) return null;
        return new VanishController() {
            @Override
            public boolean isVanished(Player player) {
                User user = essentials.getUser(player);
                return user.isVanished();
            }

            @Override
            public void setVanished(Player player, boolean vanished) {
                User user = essentials.getUser(player);
                user.setVanished(vanished);
            }
        };
    }
}
