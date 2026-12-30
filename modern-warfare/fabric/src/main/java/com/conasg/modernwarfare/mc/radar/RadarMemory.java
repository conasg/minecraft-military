package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.Emission;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Radars that were on when their land was last loaded, so that a base can be heard from afar with nobody near it. */
public final class RadarMemory extends SavedData {

    /**
     * @param dish      where its beam comes from
     * @param facing    which way it looks, as an angle from south toward east, in radians
     * @param halfWidth π for one that turns
     */
    public record Known(BlockPos pos, Vec3 dish, double range, double facing, double halfWidth, String code) {

        private static final Codec<Known> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Known::pos),
                Codec.DOUBLE.fieldOf("range").forGetter(Known::range),
                Codec.DOUBLE.fieldOf("facing").forGetter(Known::facing),
                Codec.DOUBLE.fieldOf("half_width").forGetter(Known::halfWidth),
                Codec.STRING.optionalFieldOf("team", "").forGetter(Known::code)
        ).apply(in, Known::at));

        static Known at(BlockPos pos, double range, double facing, double halfWidth, String code) {
            return new Known(pos, RadarMemory.dish(pos), range, facing, halfWidth, code);
        }

        Emission emission() {
            return new Emission(dish, range, new Vec3(Math.sin(facing), 0, Math.cos(facing)), halfWidth);
        }
    }

    private static final Codec<RadarMemory> CODEC = Known.CODEC.listOf().xmap(RadarMemory::new, m -> List.copyOf(m.radars.values()));
    private static final SavedDataType<RadarMemory> TYPE = new SavedDataType<>(
            ModernWarfare.id("radars"), RadarMemory::new, CODEC, DataFixTypes.LEVEL);

    private final Map<BlockPos, Known> radars = new HashMap<>();

    private RadarMemory() {
    }

    private RadarMemory(List<Known> saved) {
        saved.forEach(one -> radars.put(one.pos, one));
    }

    public static RadarMemory get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Where a radar looks out: above its block. */
    public static Vec3 dish(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.5, pos.getZ() + 0.5);
    }

    public void put(BlockPos pos, double range, double facing, double halfWidth, String code) {
        Known now = Known.at(pos.immutable(), range, facing, halfWidth, code);
        if (!now.equals(radars.put(now.pos, now))) {
            setDirty();
        }
    }

    public void remove(BlockPos pos) {
        if (radars.remove(pos) != null) {
            setDirty();
        }
    }

    public List<Known> all() {
        return List.copyOf(radars.values());
    }

    /** Those that could see something here or not much further on, if it is not behind a hill. */
    public List<Known> within(Vec3 place, double margin) {
        return radars.values().stream().filter(one -> one.dish.horizontalDistance(place) <= one.range + margin).toList();
    }

    /** Those whose land is not loaded; the loaded ones speak for themselves. */
    List<Emitters.Emitter> unloaded(ServerLevel level) {
        return radars.values().stream().filter(one -> !level.isLoaded(one.pos))
                .map(one -> new Emitters.Emitter(Emitters.idOf(one.pos), one.emission(), one.pos, null, one.code)).toList();
    }

    public static boolean isOn(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) ? level.getBlockEntity(pos) instanceof com.conasg.modernwarfare.mc.RadarBlockEntity one && one.isEmitting()
                : get(level).radars.containsKey(pos);
    }
}
