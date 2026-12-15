package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.burn.AshLayerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Thin stackable (1–8 layers) radioactive fallout ash.
 *
 * <p>Inherits non-snowy layering, falling/stacking, and weathering from {@link AshLayerBlock}.
 * Its persisted surface radiation moves with it when it falls, and is cleared once it weathers away.
 */
public class FalloutAshLayerBlock extends AshLayerBlock {

    public FalloutAshLayerBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void onSettled(ServerLevel level, BlockPos from, BlockPos to) {
        RadiationSavedData data = RadiationSavedData.get(level);
        RadiationSavedData.Entry entry = data.getBlock(from);
        data.clearBlock(from);
        if (entry != null && to != null) {
            RadiationSavedData.Entry existing = data.getBlock(to);
            float rate = existing == null ? entry.rateUSvPerHour() : Math.max(existing.rateUSvPerHour(), entry.rateUSvPerHour());
            data.setBlock(to, rate, entry.halfLifeSeconds());
        }
    }

    @Override
    protected void onFullyWeathered(ServerLevel level, BlockPos pos) {
        RadiationSavedData.get(level).clearBlock(pos);
    }
}
