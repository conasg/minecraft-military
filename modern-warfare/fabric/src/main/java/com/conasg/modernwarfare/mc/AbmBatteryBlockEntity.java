package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.ColdLaunch;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.mc.airdefense.AbmTargeting;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.InterceptorLaunches;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.Optional;

/**
 * The anti-ballistic-missile tier: a battery that engages <b>mission tracks</b> — the negative-id
 * contacts a radar holds on a ballistic arc, including the virtual midcourse where no entity
 * exists at all. Its interceptor is twice as fast as the SAM tier's, and its lead solve feeds the
 * target's gravity into {@link InterceptSolver} so it meets the accelerating arc. Division of
 * labour: SAM batteries kill the air-breathing threats (cruise missiles, drones, aircraft); this
 * kills the arcs. Fires only its own (expensive) ABM rounds.
 */
public class AbmBatteryBlockEntity extends BatteryBlockEntity {
    /**
     * A falling warhead crosses a radar's whole view in seconds, so this rocket hangs only briefly after
     * the pop and then accelerates far harder than an ordinary interceptor.
     */
    private static final MissileConfig ABM_CONFIG = MissileConfig.builder()
            .gravity(20).maxThrustAccel(450).dragCoeff(0.0125)  // terminal speed ~190 blocks/s
            .aeroTurnCoeff(0.5).maxLateralG(40)
            .ejectSpeed(12).ignitionDelay(3).clearanceHeight(100).tipOverTime(1.0)
            .hitRadius(4.0).maxFlightTime(60).minWorldY(-64)
            .build();

    /** A warhead stopped any lower still showers the base with debris. */
    private static final double MINIMUM_RANGE = 90.0;

    public AbmBatteryBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.ABM_BATTERY_BE, pos, state);
    }

    @Override
    protected double engagementMinimum() {
        return MINIMUM_RANGE;
    }

    @Override
    protected boolean acceptsRocket(ItemStack stack) {
        return stack.is(ModernWarfareRegistries.ABM_ROCKET_ITEM);
    }

    @Override
    public String networkDeviceType() {
        return "ABM BATTERY";
    }

    /** The exo-interceptor: twice the SAM tier's speed, built to climb to a midcourse window. */
    public static MissileConfig abmConfig() {
        return ABM_CONFIG;
    }

    public static void serverTickAbm(Level level, BlockPos pos, BlockState state, AbmBatteryBlockEntity be) {
        if (level instanceof ServerLevel server) {
            be.tickTube(server);
            be.tickAbm(server);
        }
    }

    @Override
    protected boolean allowsAutoFire(List<RadarBlockEntity> radars) {
        if (siteMode() != LayerMode.AUTO || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        return primary.doctrine() == FireDoctrine.FREE && primary.abmMode() == LayerMode.AUTO;
    }

    @Override
    protected boolean allowsManualFire(List<RadarBlockEntity> radars, boolean explicitSingleSite) {
        if (siteMode() == LayerMode.OFF || radars.isEmpty()) {
            return false;
        }
        RadarBlockEntity primary = radars.getFirst();
        if (primary.doctrine() == FireDoctrine.HOLD) {
            return false;
        }
        return explicitSingleSite || primary.abmMode() != LayerMode.OFF;
    }

    private void tickAbm(ServerLevel level) {
        if (DimensionInterference.isScrambled(level)) {
            return;
        }
        var radars = beginEngagementTick(level);
        if (radars.isEmpty() || !allowsAutoFire(radars)) {
            return;
        }

        MissileConfig cfg = abmConfig();
        Vec3 muzzle = muzzlePosition();
        BallisticFlightManager manager = BallisticFlightManager.get(level);

        Optional<AbmTargeting.Engagement> selected = AbmTargeting.select(
                level, radars, networkEngagedThreats(), muzzle, cfg, minimumRange(), manager);
        if (selected.isEmpty()) {
            return;
        }
        AbmTargeting.Engagement engagement = selected.get();
        if (!isClearToFire(level) || !drawLaunchPower(engagement.radar())) {
            return;
        }
        fireAbm(level, muzzle, engagement.missionId(), manager, engagement.solution(),
                cfg, engagement.radar().iffCode());
        startReload();
    }

    @Override
    public double manualInterceptTime(ServerLevel level, List<RadarBlockEntity> radars,
                                      int trackId, boolean explicitSingleSite) {
        if (trackId >= 0 || !hasManualChannel() || !allowsManualFire(radars, explicitSingleSite)) {
            return Double.POSITIVE_INFINITY;
        }
        BallisticFlightManager manager = BallisticFlightManager.get(level);
        if (!manager.isLive(trackId)) {
            return Double.POSITIVE_INFINITY;
        }
        com.conasg.modernwarfare.core.math.Vec3 threatPos = manager.positionOf(trackId);
        com.conasg.modernwarfare.core.math.Vec3 threatVel = manager.velocityOf(trackId);
        if (threatPos == null || threatVel == null) {
            return Double.POSITIVE_INFINITY;
        }
        MissileConfig cfg = abmConfig();
        Optional<InterceptSolver.Solution> sol = ColdLaunch.solve(
                Conv.core(muzzlePosition()), cfg, minimumRange(), threatPos, threatVel,
                manager.accelerationOf(trackId));
        if (sol.isEmpty()
                || sol.get().point().y() <= level.getMinY()) {
            return Double.POSITIVE_INFINITY;
        }
        return sol.get().time();
    }

    @Override
    public boolean engageTrackManually(ServerLevel level, List<RadarBlockEntity> radars,
                                       int trackId, boolean explicitSingleSite) {
        if (DimensionInterference.isScrambled(level) || trackId >= 0 || !hasManualChannel() || !allowsManualFire(radars, explicitSingleSite)) {
            return false;
        }
        BallisticFlightManager manager = BallisticFlightManager.get(level);
        if (!manager.isLive(trackId)) {
            return false;
        }
        com.conasg.modernwarfare.core.math.Vec3 threatPos = manager.positionOf(trackId);
        com.conasg.modernwarfare.core.math.Vec3 threatVel = manager.velocityOf(trackId);
        if (threatPos == null || threatVel == null) {
            return false;
        }
        RadarBlockEntity powerRadar = radars.getFirst();
        MissileConfig cfg = abmConfig();
        Vec3 muzzle = muzzlePosition();
        Optional<InterceptSolver.Solution> sol = ColdLaunch.solve(
                Conv.core(muzzle), cfg, minimumRange(), threatPos, threatVel,
                manager.accelerationOf(trackId));
        if (sol.isEmpty()
                || sol.get().point().y() <= level.getMinY()) {
            return false;
        }
        if (!isClearToFire(level)) {
            return fireWhenOpen(trackId, explicitSingleSite);
        }
        if (!drawLaunchPower(powerRadar)) {
            return false;
        }
        fireAbm(level, muzzle, trackId, manager, sol.get(), cfg, powerRadar.iffCode());
        startReload();
        return true;
    }

    private void fireAbm(ServerLevel level, Vec3 muzzle, int missionId,
                         BallisticFlightManager manager, InterceptSolver.Solution sol,
                         MissileConfig cfg, String iffCode) {
        if (!consumeOneRocket()) {
            return;
        }
        CruiseMissileEntity interceptor = InterceptorLaunches.againstMission(
                level, muzzle, missionId, manager, cfg, interceptorTerrain(level), newFuze(), iffCode);
        recordLaunch(level, interceptor);

        Broadcasts.nearby(level, Component.translatable("message.modern_warfare.broadcast.abm_launch",
                missionId, String.format("%.1f", sol.time())), muzzle);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.abm_battery");
    }
}
