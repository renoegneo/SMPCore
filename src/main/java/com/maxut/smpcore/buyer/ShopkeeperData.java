package com.maxut.smpcore.buyer;

import java.util.UUID;

public record ShopkeeperData(String id, String profileId, UUID entityId, UUID worldId, String worldName,
                             double x, double y, double z, float yaw, float pitch,
                             String name, boolean fun, boolean dead, int hits) {
    public ShopkeeperData withProfile(String value) {
        return new ShopkeeperData(id, value, entityId, worldId, worldName, x, y, z, yaw, pitch,
                name, fun, dead, hits);
    }

    public ShopkeeperData withName(String value) {
        return new ShopkeeperData(id, profileId, entityId, worldId, worldName, x, y, z, yaw, pitch,
                value, fun, dead, hits);
    }

    public ShopkeeperData withFun(boolean value) {
        return new ShopkeeperData(id, profileId, entityId, worldId, worldName, x, y, z, yaw, pitch,
                name, value, dead, value ? hits : 0);
    }

    public ShopkeeperData withHits(int value) {
        return new ShopkeeperData(id, profileId, entityId, worldId, worldName, x, y, z, yaw, pitch,
                name, fun, dead, value);
    }

    public ShopkeeperData killed(int finalHits) {
        return new ShopkeeperData(id, profileId, entityId, worldId, worldName, x, y, z, yaw, pitch,
                name, fun, true, finalHits);
    }

    public ShopkeeperData revived(UUID newEntityId) {
        return new ShopkeeperData(id, profileId, newEntityId, worldId, worldName, x, y, z, yaw, pitch,
                name, false, false, 0);
    }
}
