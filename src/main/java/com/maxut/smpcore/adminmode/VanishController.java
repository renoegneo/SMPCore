package com.maxut.smpcore.adminmode;

import org.bukkit.entity.Player;

public interface VanishController {
    boolean isVanished(Player player);
    void setVanished(Player player, boolean vanished);
}
