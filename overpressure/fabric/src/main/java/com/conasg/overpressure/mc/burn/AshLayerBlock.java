package com.conasg.overpressure.mc.burn;

import com.conasg.overpressure.mc.world.LoadedLand;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Thin stackable (1–8 layers, 2px each) non-radioactive wood ash.
 *
 * <p>Not tagged {@code #minecraft:snow}, so it never turns grass snowy or melts from light. When the
 * block beneath it disappears (e.g. the leaves or planks it rested on burn away), it falls
 * and merges into any ash below instead of vanishing. Layers weather away slowly via random ticks
 * (~18 min/layer dry, ~5.5 min/layer in rain).
 */
public class AshLayerBlock extends SnowLayerBlock {

    private static final int DRY_WEATHER_ODDS = 16;
    private static final int RAIN_WEATHER_ODDS = 5;

    public AshLayerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess ticks,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random) {
        if (!state.canSurvive(level, pos)) {
            ticks.scheduleTick(pos, this, 2); // fall next tick instead of popping out of existence
            return state;
        }
        return super.updateShape(state, level, ticks, pos, direction, neighborPos, neighborState, random);
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (state.canSurvive(level, pos)) {
            return;
        }
        int layers = state.getValue(LAYERS);
        LoadedLand.clear(level, pos);
        BlockPos landed = AshSettling.settle(level, pos, this, layers, random);
        onSettled(level, pos, landed);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean raining = level.isRainingAt(pos.above());
        if (random.nextInt(raining ? RAIN_WEATHER_ODDS : DRY_WEATHER_ODDS) != 0) {
            return;
        }
        int layers = state.getValue(LAYERS);
        if (layers > 1) {
            level.setBlock(pos, state.setValue(LAYERS, layers - 1), Block.UPDATE_CLIENTS);
        } else {
            LoadedLand.clear(level, pos);
            onFullyWeathered(level, pos);
        }
    }

    /** Hook: ash fell from {@code from} and landed at {@code to} ({@code null} if lost). */
    protected void onSettled(ServerLevel level, BlockPos from, BlockPos to) {}

    /** Hook for radioactive fallout ash subclasses to clear persisted surface radiation. */
    protected void onFullyWeathered(ServerLevel level, BlockPos pos) {}
}
