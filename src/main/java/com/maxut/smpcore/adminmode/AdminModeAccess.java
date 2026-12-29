package com.maxut.smpcore.adminmode;

import java.util.Collection;

public final class AdminModeAccess {
    private AdminModeAccess() {}

    public static boolean canEnter(boolean enabled, boolean hasPermission, String playerName,
                                   Collection<String> allowedPlayers) {
        if (!enabled || !hasPermission || playerName == null || allowedPlayers == null) {
            return false;
        }
        return allowedPlayers.stream()
                .anyMatch(allowed -> allowed != null && allowed.equalsIgnoreCase(playerName));
    }
}
