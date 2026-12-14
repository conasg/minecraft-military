package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.DelayedEffects;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Stages the penetration bore and delayed main charge for bunker-buster impacts. */
public final class BunkerBusterEffects {

    private static final int TICKS_PER_LAYER = 2;
    private static final float DIG_THUMP = 0.8f;

    private BunkerBusterEffects() {
    }

    public static void apply(ServerLevel level, ImpactReport report) {
        double x = report.center().x();
        double y = report.center().y();
        double z = report.center().z();
        BlastEffects.impactSound(level, x, y, z, ModernWarfareSounds.IMPACT_BUNKER,
                ModernWarfareSounds.IMPACT_BUNKER_VOLUME, ModernWarfareSounds.IMPACT_BUNKER_PITCH);
        int depth = Math.max(1, (int) Math.round(report.penetrationDepth()));
        boolean duPenetrator = depth >= 12;
        BlockPos impactBlock = BlockPos.containing(x, y, z);
        BlockPos heightmapSurface = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, impactBlock).below();
        BlockPos surface = !level.getBlockState(impactBlock).isAir() ? impactBlock : heightmapSurface;
        int actualDepth = 0;
        for (int i = 0; i < depth; i++) {
            BlockPos layer = surface.below(i);
            BlockState centerState = level.getBlockState(layer);
            float centerHardness = centerState.getDestroySpeed(level, layer);
            // Standard penetrator stops at Obsidian / Reinforced Concrete (>= 40.0 hardness); DU punches straight through!
            if (!centerState.isAir() && (centerHardness < 0 || (!duPenetrator && centerHardness >= 40.0f))) {
                break;
            }
            actualDepth = i + 1;
            DelayedEffects.schedule(i * TICKS_PER_LAYER, () -> digLayer(level, layer, duPenetrator));
        }
        final int finalDepth = Math.max(1, actualDepth);
        BlockPos chamber = surface.below(finalDepth);
        DelayedEffects.schedule(finalDepth * TICKS_PER_LAYER + 4, () ->
                OverpressureBridge.detonateBunkerBusterChamber(level, chamber, finalDepth, report.power()));
    }

    private static void digLayer(ServerLevel level, BlockPos center, boolean duPenetrator) {
        for (BlockPos pos : new BlockPos[]{center, center.north(), center.south(), center.east(), center.west()}) {
            BlockState state = level.getBlockState(pos);
            float hardness = state.getDestroySpeed(level, pos);
            if (!state.isAir() && hardness >= 0 && (duPenetrator || hardness < 40.0f)) {
                level.destroyBlock(pos, false);
            }
        }
        level.explode(null, center.getX() + 0.5, center.getY() + 0.5, center.getZ() + 0.5,
                DIG_THUMP, Level.ExplosionInteraction.NONE);
    }
}
