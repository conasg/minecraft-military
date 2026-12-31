package com.conasg.modernwarfare.mc.airfield;

import com.conasg.modernengineering.mc.LightFixtureBlock;
import com.conasg.modernwarfare.core.sensing.GroundLight;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/**
 * Every lamp of a dimension that shows from afar, and whether it shone when its land was last loaded. A pilot coming home finds
 * the runway by it long before anybody loads that land.
 */
public final class GroundLights extends SavedData {

    /** So much light from the sky reaches a lamp that is not inside a building. */
    private static final int OUTDOORS = 4;

    private record Lamp(GroundLight kind, boolean shines) {
    }

    private record Saved(BlockPos pos, int kind, boolean shines) {
        private static final Codec<Saved> CODEC = RecordCodecBuilder.create(in -> in.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Saved::pos),
                Codec.INT.fieldOf("kind").forGetter(Saved::kind),
                Codec.BOOL.fieldOf("shines").forGetter(Saved::shines)
        ).apply(in, Saved::new));
    }

    private static final SavedDataType<GroundLights> TYPE = new SavedDataType<>(ModernWarfare.id("ground_lights"), GroundLights::new,
            Saved.CODEC.listOf().xmap(GroundLights::new, lights -> lights.lamps.entrySet().stream()
                    .map(e -> new Saved(e.getKey(), e.getValue().kind.ordinal(), e.getValue().shines)).toList()), DataFixTypes.LEVEL);

    private final Map<BlockPos, Lamp> lamps = new HashMap<>();

    private GroundLights() {
    }

    private GroundLights(List<Saved> saved) {
        GroundLight[] kinds = GroundLight.values();
        for (Saved one : saved) {
            if (one.kind >= 0 && one.kind < kinds.length) {
                lamps.put(one.pos, new Lamp(kinds[one.kind], one.shines));
            }
        }
    }

    public static GroundLights get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** A lamp was placed, or its land has loaded. */
    public void add(BlockPos pos, BlockState state) {
        GroundLight kind = kind(state);
        if (kind != null && !lamps.containsKey(pos)) {
            lamps.put(pos.immutable(), new Lamp(kind, false)); // the next look finds out
            setDirty();
        }
    }

    /** Looks at those whose land is loaded: switched, painted another colour, or gone. */
    public void refresh(ServerLevel level) {
        Map<BlockPos, Lamp> changed = new HashMap<>();
        lamps.forEach((pos, lamp) -> {
            LevelChunk chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk != null) {
                BlockState state = chunk.getBlockState(pos);
                GroundLight kind = kind(state);
                Lamp now = kind == null ? null : new Lamp(kind, isLit(state) && (kind.isRunway() || level.getBrightness(LightLayer.SKY, pos) >= OUTDOORS));
                if (!lamp.equals(now)) {
                    changed.put(pos, now);
                }
            }
        });
        if (!changed.isEmpty()) {
            changed.forEach((pos, lamp) -> {
                if (lamp == null) {
                    lamps.remove(pos);
                } else {
                    lamps.put(pos, lamp);
                }
            });
            setDirty();
        }
    }

    public void forEachShining(BiConsumer<BlockPos, GroundLight> what) {
        lamps.forEach((pos, lamp) -> {
            if (lamp.shines) {
                what.accept(pos, lamp.kind);
            }
        });
    }

    private static boolean isLit(BlockState state) {
        return state.getValue(state.getBlock() instanceof RunwayLightBlock ? RunwayLightBlock.LIT : LightFixtureBlock.LIT);
    }

    @Nullable
    private static GroundLight kind(BlockState state) {
        if (state.getBlock() instanceof RunwayLightBlock) {
            return state.getValue(RunwayLightBlock.COLOUR).light();
        }
        return state.getBlock() instanceof LightFixtureBlock fixture ? switch (fixture.kind()) {
            case PANEL -> GroundLight.PANEL;
            case BULB -> GroundLight.BULB;
            case EMERGENCY -> GroundLight.EMERGENCY;
        } : null;
    }
}
