package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.RadarBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;

import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Coordinates the shared vanilla glow flag across all radars in a level. */
public final class RadarGlowRegistry {

    private static final Map<ServerLevel, Map<Integer, Claim>> CLAIMS = new WeakHashMap<>();

    private static final class Claim {
        final Set<RadarBlockEntity> owners = Collections.newSetFromMap(new IdentityHashMap<>());
        final boolean previouslyGlowing;

        Claim(boolean previouslyGlowing) {
            this.previouslyGlowing = previouslyGlowing;
        }
    }

    private RadarGlowRegistry() {
    }

    public static void claim(ServerLevel level, int entityId, RadarBlockEntity owner) {
        Entity entity = level.getEntity(entityId);
        if (entity == null) {
            return;
        }
        Map<Integer, Claim> levelClaims = CLAIMS.computeIfAbsent(level, ignored -> new HashMap<>());
        Claim claim = levelClaims.computeIfAbsent(entityId, ignored -> new Claim(entity.isCurrentlyGlowing()));
        claim.owners.add(owner);
        entity.setGlowingTag(true);
    }

    public static void release(ServerLevel level, int entityId, RadarBlockEntity owner) {
        Map<Integer, Claim> levelClaims = CLAIMS.get(level);
        if (levelClaims == null) {
            return;
        }
        Claim claim = levelClaims.get(entityId);
        if (claim == null || !claim.owners.remove(owner) || !claim.owners.isEmpty()) {
            return;
        }
        levelClaims.remove(entityId);
        if (levelClaims.isEmpty()) {
            CLAIMS.remove(level);
        }
        Entity entity = level.getEntity(entityId);
        if (entity != null) {
            entity.setGlowingTag(claim.previouslyGlowing);
        }
    }
}
