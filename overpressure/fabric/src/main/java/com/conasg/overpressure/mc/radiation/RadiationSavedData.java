package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.mc.Overpressure;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * World-persistent per-dimension storage for arbitrary radioactive blocks (no BlockEntities required).
 *
 * <p>Each entry stores a packed {@link BlockPos}, its current radiation emission rate in
 * {@code µSv/h}, and its half-life in seconds ({@code <= 0} = non-decaying Chernobyl-style source).
 */
public final class RadiationSavedData extends SavedData {

    public static final int SCHEMA_VERSION = 1;
    public static final float PRUNE_THRESHOLD_USV_H = 5.0f;
    public static final float MAX_BLOCK_RATE_USV_H = 2_000_000.0f; // 2 Sv/h cap per single block

    public record Entry(long posLong, float rateUSvPerHour, float halfLifeSeconds) {
        public static final Codec<Entry> CODEC = RecordCodecBuilder.create(inst -> inst.group(
                Codec.LONG.fieldOf("p").forGetter(Entry::posLong),
                Codec.FLOAT.fieldOf("r").forGetter(Entry::rateUSvPerHour),
                Codec.FLOAT.fieldOf("h").forGetter(Entry::halfLifeSeconds)
        ).apply(inst, Entry::new));
    }

    public static final Codec<RadiationSavedData> CODEC = RecordCodecBuilder.create(inst -> inst.group(
            Codec.INT.optionalFieldOf("schemaVersion", SCHEMA_VERSION).forGetter(d -> SCHEMA_VERSION),
            Entry.CODEC.listOf().optionalFieldOf("blocks", List.of()).forGetter(RadiationSavedData::serializeEntries)
    ).apply(inst, RadiationSavedData::fromSaved));

    public static final SavedDataType<RadiationSavedData> TYPE = new SavedDataType<>(
            Overpressure.id("radioactive_blocks"),
            RadiationSavedData::new,
            CODEC,
            DataFixTypes.LEVEL
    );

    /** Packed BlockPos -> Entry (rate in µSv/h, halfLifeSeconds <= 0 means permanent until cleaned). */
    private final Map<Long, Entry> blocks = new ConcurrentHashMap<>();

    public RadiationSavedData() {}

    private static RadiationSavedData fromSaved(int schemaVersion, List<Entry> list) {
        if (schemaVersion > SCHEMA_VERSION) {
            Overpressure.LOGGER.warn("Loading RadiationSavedData schema v{} with v{} reader; attempting forward-compatible load",
                    schemaVersion, SCHEMA_VERSION);
        }
        RadiationSavedData data = new RadiationSavedData();
        for (Entry e : list) {
            if (e.rateUSvPerHour() >= PRUNE_THRESHOLD_USV_H) {
                data.blocks.put(e.posLong(), e);
            }
        }
        return data;
    }

    private List<Entry> serializeEntries() {
        return new ArrayList<>(blocks.values());
    }

    public static RadiationSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Returns existing radiation data without allocating/creating an empty SavedData file on clean dimensions. */
    @Nullable
    public static RadiationSavedData getIfPresent(ServerLevel level) {
        return level.getDataStorage().get(TYPE);
    }

    public void setBlock(BlockPos pos, float rateUSvPerHour, float halfLifeSeconds) {
        if (rateUSvPerHour < PRUNE_THRESHOLD_USV_H) {
            clearBlock(pos);
            return;
        }
        long key = pos.asLong();
        blocks.compute(key, (k, existing) -> {
            if (existing == null) {
                return new Entry(k, Math.min(MAX_BLOCK_RATE_USV_H, rateUSvPerHour), halfLifeSeconds);
            }
            float mergedRate = Math.min(MAX_BLOCK_RATE_USV_H, Math.max(existing.rateUSvPerHour(), rateUSvPerHour));
            // If either source is non-decaying (<= 0), keep it non-decaying; otherwise keep longer half-life
            float mergedHalf = (existing.halfLifeSeconds() <= 0.0f || halfLifeSeconds <= 0.0f)
                    ? 0.0f
                    : Math.max(existing.halfLifeSeconds(), halfLifeSeconds);
            return new Entry(k, mergedRate, mergedHalf);
        });
        setDirty();
    }

    public boolean clearBlock(BlockPos pos) {
        if (blocks.remove(pos.asLong()) != null) {
            setDirty();
            return true;
        }
        return false;
    }

    public int clearAll() {
        int count = blocks.size();
        if (count > 0) {
            blocks.clear();
            setDirty();
        }
        return count;
    }

    public Entry getBlock(BlockPos pos) {
        return blocks.get(pos.asLong());
    }

    public Entry getBlock(long posLong) {
        return blocks.get(posLong);
    }

    public int size() {
        return blocks.size();
    }

    public Map<Long, Entry> entries() {
        return blocks;
    }

    /**
     * Applies per-block exponential radioactive decay and prunes blocks that were mined/replaced with air.
     */
    public void tickDecay(ServerLevel level, float dtSeconds) {
        if (blocks.isEmpty()) {
            return;
        }
        boolean changed = false;
        Iterator<Map.Entry<Long, Entry>> it = blocks.entrySet().iterator();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

        while (it.hasNext()) {
            Map.Entry<Long, Entry> me = it.next();
            Entry e = me.getValue();
            cursor.set(e.posLong());

            // Auto-clean if the block was destroyed by an explosion, piston, fire, or player
            if (LoadedLand.has(level, cursor.getX() >> 4, cursor.getZ() >> 4) && level.isEmptyBlock(cursor)) {
                it.remove();
                changed = true;
                continue;
            }

            if (e.halfLifeSeconds() > 0.0f) {
                float decay = (float) Math.pow(0.5, dtSeconds / e.halfLifeSeconds());
                float nextRate = e.rateUSvPerHour() * decay;
                if (nextRate < PRUNE_THRESHOLD_USV_H) {
                    it.remove();
                } else {
                    me.setValue(new Entry(e.posLong(), nextRate, e.halfLifeSeconds()));
                }
                changed = true;
            }
        }
        if (changed) {
            setDirty();
        }
    }
}
