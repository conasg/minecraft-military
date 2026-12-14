package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.JammingSource;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Registers Modern Warfare's EW Jammer with Modern Engineering's wireless jamming API so active
 * jammers disrupt RF bridges completely and degrade SATCOM uplinks proportionally to distance.
 */
public final class EngineeringIntegration {

    private EngineeringIntegration() {
    }

    public static void register() {
        EngineeringNetworkApi.registerJammingSource(new JammingSource() {
            @Override
            public boolean isJammed(ServerLevel level, BlockPos pos) {
                return jammingIntensity(level, pos) > 0.0;
            }

            @Override
            public double jammingIntensity(ServerLevel level, BlockPos pos) {
                double maxDistSq = JammerBlockEntity.RANGE * JammerBlockEntity.RANGE;
                double peak = 0.0;
                for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
                    if (jammer.isRemoved() || jammer.getLevel() != level || !jammer.isEmitting()) {
                        continue;
                    }
                    double dSq = jammer.getBlockPos().distSqr(pos);
                    if (dSq <= maxDistSq) {
                        double dist = Math.sqrt(dSq);
                        double intensity = Math.max(0.18, 1.0 - dist / JammerBlockEntity.RANGE);
                        if (intensity > peak) {
                            peak = intensity;
                        }
                    }
                }
                return peak;
            }
        });
    }
}
