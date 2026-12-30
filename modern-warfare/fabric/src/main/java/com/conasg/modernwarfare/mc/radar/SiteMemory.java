package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Where guns, batteries and jammers stand, so that a base with nobody near it can still defend itself. {@link RadarMemory} has the radars. */
public final class SiteMemory extends SavedData {

    private static final int EVERY = 40;
    private static final Codec<SiteMemory> CODEC = Codec.unboundedMap(Codec.STRING.xmap(Long::parseLong, String::valueOf), Codec.DOUBLE)
            .xmap(SiteMemory::new, m -> Map.copyOf(m.sites));
    private static final SavedDataType<SiteMemory> TYPE = new SavedDataType<>(
            ModernWarfare.id("defence_sites"), SiteMemory::new, CODEC, DataFixTypes.LEVEL);

    private final Map<Long, Double> sites = new HashMap<>();

    /** @param reach how far it can touch something by itself, or 0 if it needs a radar for that */
    public record Site(BlockPos pos, double reach) {
    }

    private SiteMemory() {
    }

    private SiteMemory(Map<Long, Double> saved) {
        sites.putAll(saved);
    }

    public static SiteMemory get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Call every tick from whatever stands there. */
    public static void note(ServerLevel level, BlockPos pos, double reach) {
        if (level.getGameTime() % EVERY == 0) {
            SiteMemory memory = get(level);
            Double before = memory.sites.put(pos.asLong(), reach);
            if (before == null || before != reach) {
                memory.setDirty();
            }
        }
    }

    /** All of them, without those that have been taken away. */
    public List<Site> all(ServerLevel level) {
        if (sites.keySet().removeIf(packed -> isGone(level, BlockPos.of(packed)))) {
            setDirty();
        }
        return sites.entrySet().stream().map(one -> new Site(BlockPos.of(one.getKey()), one.getValue())).toList();
    }

    private static boolean isGone(ServerLevel level, BlockPos pos) {
        if (level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4) == null) {
            return false;
        }
        BlockEntity there = level.getBlockEntity(pos);
        return !(there instanceof BatteryBlockEntity || there instanceof CiwsBlockEntity || there instanceof LaserTurretBlockEntity || there instanceof JammerBlockEntity);
    }
}
