package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.LandChanges;
import com.conasg.overpressure.mc.Overpressure;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Where explosions have changed a dimension, and which players know. Somebody who was away when a base was destroyed must not
 * find it standing on the horizon.
 */
final class ScarredLand extends SavedData {

    /** The oldest are forgotten first. Whoever goes there sees the real thing anyway. */
    private static final int MOST = 4096;

    /** @param number counts up with every change, so later ones have a higher one */
    record Scar(ChunkPos chunk, int lowest, int highest, int number, Set<UUID> told) {
        private static final Codec<Scar> CODEC = RecordCodecBuilder.create(in -> in.group(
                Codec.LONG.fieldOf("chunk").forGetter(s -> s.chunk.pack()),
                Codec.INT.fieldOf("lowest").forGetter(Scar::lowest),
                Codec.INT.fieldOf("highest").forGetter(Scar::highest),
                Codec.INT.fieldOf("number").forGetter(Scar::number),
                UUIDUtil.CODEC.listOf().optionalFieldOf("told", List.of()).forGetter(s -> List.copyOf(s.told))
        ).apply(in, (chunk, lowest, highest, number, told) -> new Scar(ChunkPos.unpack(chunk), lowest, highest, number, new HashSet<>(told))));
    }

    private record Newcomer(UUID player, int from) {
        private static final Codec<Newcomer> CODEC = RecordCodecBuilder.create(in -> in.group(
                UUIDUtil.CODEC.fieldOf("player").forGetter(Newcomer::player),
                Codec.INT.fieldOf("from").forGetter(Newcomer::from)
        ).apply(in, Newcomer::new));
    }

    private static final Codec<ScarredLand> CODEC = RecordCodecBuilder.create(in -> in.group(
            Codec.INT.fieldOf("next").forGetter(land -> land.next),
            Scar.CODEC.listOf().fieldOf("scars").forGetter(land -> List.copyOf(land.scars.values())),
            Newcomer.CODEC.listOf().fieldOf("players").forGetter(land -> land.since.entrySet().stream().map(e -> new Newcomer(e.getKey(), e.getValue())).toList())
    ).apply(in, ScarredLand::new));

    private static final SavedDataType<ScarredLand> TYPE = new SavedDataType<>(Overpressure.id("scarred_land"), ScarredLand::new, CODEC, DataFixTypes.LEVEL);

    private final Map<ChunkPos, Scar> scars = new LinkedHashMap<>();
    /** The number of the first change after each player came here. Their game has never seen the land as it was before that. */
    private final Map<UUID, Integer> since = new HashMap<>();
    private int next;

    private ScarredLand() {
    }

    private ScarredLand(int next, List<Scar> saved, List<Newcomer> players) {
        this.next = next;
        saved.forEach(scar -> scars.put(scar.chunk, scar));
        players.forEach(one -> since.put(one.player, one.from));
    }

    static ScarredLand get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    void add(LandChanges.Patch patch) {
        ChunkPos chunk = new ChunkPos(patch.chunkX(), patch.chunkZ());
        Scar old = scars.remove(chunk);
        scars.put(chunk, new Scar(chunk, old == null ? patch.lowest() : Math.min(old.lowest, patch.lowest()),
                old == null ? patch.highest() : Math.max(old.highest, patch.highest()), next++, new HashSet<>()));
        if (scars.size() > MOST) {
            scars.remove(scars.keySet().iterator().next());
        }
        setDirty();
    }

    void welcome(UUID player) {
        if (since.putIfAbsent(player, next) == null) {
            setDirty();
        }
    }

    boolean isNewsFor(Scar scar, UUID player) {
        return scar.number >= since.getOrDefault(player, 0) && !scar.told.contains(player);
    }

    void tell(Scar scar, UUID player) {
        if (scar.told.add(player)) {
            setDirty();
        }
    }

    Collection<Scar> scars() {
        return Collections.unmodifiableCollection(scars.values());
    }
}
