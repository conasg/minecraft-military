package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.intercept.InterceptSolver;
import com.conasg.modernwarfare.mc.airdefense.AbmTargeting;
import com.conasg.modernwarfare.mc.airdefense.FireDoctrine;
import com.conasg.modernwarfare.mc.airdefense.InterceptorLaunches;
import com.conasg.modernwarfare.mc.airdefense.LayerMode;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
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
    private static final MissileConfig ABM_CONFIG = MissileConfig.builder()
            .gravity(20).maxThrustAccel(120).dragCoeff(0.007)  // terminal speed ~131 blocks/s
            .aeroTurnCoeff(0.5).maxLateralG(18)
            .hitRadius(4.0).maxFlightTime(60).minWorldY(-64)
            .build();

    public AbmBatteryBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.ABM_BATTERY_BE, pos, state);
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
                level, radars, networkEngagedThreats(), muzzle, cfg, manager);
        if (selected.isEmpty()) {
            return;
        }
        AbmTargeting.Engagement engagement = selected.get();
        if (!drawLaunchPower(engagement.radar())) {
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
        Optional<InterceptSolver.Solution> sol = InterceptSolver.solve(
                Conv.core(muzzlePosition()), cfg.terminalSpeed(), threatPos, threatVel,
                manager.accelerationOf(trackId));
        if (sol.isEmpty() || sol.get().time() > cfg.maxFlightTime()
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
        Optional<InterceptSolver.Solution> sol = InterceptSolver.solve(
                Conv.core(muzzle), cfg.terminalSpeed(), threatPos, threatVel,
                manager.accelerationOf(trackId));
        if (sol.isEmpty() || sol.get().time() > cfg.maxFlightTime()
                || sol.get().point().y() <= level.getMinY()
                || !drawLaunchPower(powerRadar)) {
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
        Vec3 boost = boostTowards(muzzle, Conv.mc(sol.point()));
        CruiseMissileEntity interceptor = InterceptorLaunches.againstMission(
                level, muzzle, missionId, manager, boost, cfg, interceptorTerrain(level), iffCode);
        recordLaunch(level, interceptor);

        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 32, 0.25, 0.25, 0.25, 0.08);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 24, 0.25, 0.25, 0.25, 0.03);
        level.playSound(null, getBlockPos(), ModernWarfareSounds.INTERCEPTOR_LAUNCH, SoundSource.BLOCKS,
                ModernWarfareSounds.LAUNCH_VOLUME, ModernWarfareSounds.INTERCEPTOR_LAUNCH_PITCH * 0.8f);
        Broadcasts.nearby(level, Component.translatable("message.modern_warfare.broadcast.abm_launch",
                missionId, String.format("%.1f", sol.time())), muzzle);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.abm_battery");
    }
}
