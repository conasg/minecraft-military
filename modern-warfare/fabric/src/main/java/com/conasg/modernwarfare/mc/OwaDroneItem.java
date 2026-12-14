package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.warhead.Warhead;
import net.minecraft.server.level.ServerLevel;

import java.util.function.Supplier;

/**
 * The long-range strike drone round: loads into the standard cruise tube, flies the OWA airframe.
 * Deliberately cheap relative to a cruise round — the trade is exposure: at ~20 blocks/s it
 * spends minutes inside radar coverage that a cruise missile dashes through.
 */
public class OwaDroneItem extends CruiseMissileItem {
    private static final MissileConfig AIRFRAME_CONFIG = MissileConfig.builder()
            .maxThrustAccel(4.4).dragCoeff(0.011)
            .ejectSpeed(26).clearanceHeight(8).tipOverTime(1.0)
            .acquisitionExitSpeed(14)
            .cruiseClearance(22).lookAhead(40)
            .maxClimbAngleRad(Math.toRadians(12))
            .maxDescentAngleRad(Math.toRadians(20))
            .terminalRange(95).popUpHeight(32).commitRange(34)
            .hitRadius(2.5).maxFlightTime(360)
            .build();

    public OwaDroneItem(Properties properties, Supplier<Warhead> warheadFactory) {
        super(properties, warheadFactory);
    }

    /**
     * The Shahed profile, validated in the core harness ({@code OwaProfileTest}): weak motor
     * (cruise equilibrium ~20 blocks/s), rocket-assisted takeoff (hot eject — the little motor
     * can't survive the standard cold-launch recovery), high lazy route, shallow pop-up, and a
     * terminal dive that arrives half again as fast as it cruised.
     */
    @Override
    public MissileConfig airframeConfig() {
        return AIRFRAME_CONFIG;
    }

    @Override
    public CruiseMissileEntity spawnAirframe(ServerLevel level) {
        return new OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
    }
}
