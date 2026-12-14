package com.conasg.overpressure.mc.radiation;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Thin stackable (1–8 layers, 2px each) nuclear fallout ash blanket.
 *
 * <p>Intentionally NOT tagged in {@code #minecraft:snow} so resting on grass, podzol, or mycelium
 * never turns the underlying block into a white snowy grass block, and never melts from torches
 * or block light. Instead, layers weather away VERY slowly via random ticks (~18 min per layer in
 * dry weather, ~5–6 min per layer in rain), clearing dynamic surface radiation once the final
 * layer dissipates.
 */
public class FalloutAshLayerBlock extends SnowLayerBlock {

    /** Dry weathering: 1/16 random ticks (~18 min/layer at default randomTickSpeed = 3). */
    private static final int DRY_WEATHER_ODDS = 16;
    /** Rain washout: 1/5 random ticks (~5.5 min/layer when exposed to rain). */
    private static final int RAIN_WEATHER_ODDS = 5;

    public FalloutAshLayerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        boolean raining = level.isRainingAt(pos.above());
        int odds = raining ? RAIN_WEATHER_ODDS : DRY_WEATHER_ODDS;
        if (random.nextInt(odds) != 0) {
            return;
        }
        int layers = state.getValue(LAYERS);
        if (layers > 1) {
            level.setBlock(pos, state.setValue(LAYERS, layers - 1), Block.UPDATE_CLIENTS);
        } else {
            level.removeBlock(pos, false);
            RadiationSavedData.get(level).clearBlock(pos);
        }
    }
}
