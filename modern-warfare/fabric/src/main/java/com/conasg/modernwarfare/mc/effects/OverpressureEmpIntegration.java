package com.conasg.modernwarfare.mc.effects;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.cctv.CameraRegistry;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.conasg.modernwarfare.mc.comms.BaseStationBlockEntity;
import com.conasg.modernwarfare.mc.comms.RadioRegistry;
import com.conasg.modernwarfare.mc.wiring.WallScreenBlockEntity;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.conasg.overpressure.mc.api.EmpPulse;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Listens to Overpressure's {@link OverpressureEvents#EMP_PULSE} event and temporarily knocks
 * ModernWarfare's electronic air-defence systems (radars, CIWS, HEL laser turrets, EW jammers)
 * offline while disrupting airborne drones and non-ballistic cruise missiles in range.
 */
public final class OverpressureEmpIntegration {

    private OverpressureEmpIntegration() {}

    public static void register() {
        OverpressureEvents.EMP_PULSE.register(OverpressureEmpIntegration::handleEmpPulse);
    }

    private static void handleEmpPulse(EmpPulse pulse) {
        ServerLevel level = pulse.level();
        double ox = pulse.origin().x();
        double oy = pulse.origin().y();
        double oz = pulse.origin().z();
        double radius = pulse.radiusBlocks();
        if (radius <= 0.0) {
            return;
        }

        // 1. Radars: temporarily blind + drain power buffer proportional to EMP intensity
        for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
            BlockPos pos = radar.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0) {
                double intensity = pulse.intensityAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
                int drain = (int) Math.round(45_000.0 * Math.min(1.0, intensity));
                radar.applyEmpDisable(disableTicks, drain);
                sparkBurst(level, pos);
            }
        }

        // 2. CIWS point-defence turrets
        for (CiwsBlockEntity ciws : CiwsBlockEntity.activeCiws()) {
            if (ciws.isRemoved() || ciws.getLevel() != level) {
                continue;
            }
            BlockPos pos = ciws.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0) {
                ciws.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        // 3. High-Energy Laser turrets
        for (LaserTurretBlockEntity laser : LaserTurretBlockEntity.activeLasers()) {
            if (laser.isRemoved() || laser.getLevel() != level) {
                continue;
            }
            BlockPos pos = laser.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0) {
                laser.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        // 4. EW Jammers
        for (JammerBlockEntity jammer : JammerBlockEntity.activeJammers()) {
            if (jammer.isRemoved() || jammer.getLevel() != level) {
                continue;
            }
            BlockPos pos = jammer.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0) {
                jammer.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        // 4b. Modern Warfare Tactical Wall Monitors (blackout & glitch static)
        for (PanelBlockEntity panel : PanelBlockEntity.activePanels()) {
            if (panel.isRemoved() || panel.getLevel() != level || !panel.isMaster()) {
                continue;
            }
            BlockPos pos = panel.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0) {
                panel.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        for (WallScreenBlockEntity screen : WallScreenBlockEntity.activeScreens()) {
            BlockPos pos = screen.getBlockPos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (screen.getLevel() == level && disableTicks > 0) {
                screen.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        // Security cameras. Those in unloaded land are not running, so there is nothing to knock out.
        for (CameraRegistry.Entry entry : List.copyOf(CameraRegistry.get(level).all())) {
            BlockPos pos = entry.pos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0 && level.isLoaded(pos)
                    && level.getBlockEntity(pos) instanceof SecurityCameraBlockEntity camera) {
                camera.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        for (RadioRegistry.Base base : RadioRegistry.get(level).bases(level)) {
            BlockPos pos = base.pos();
            int disableTicks = pulse.disableTicksAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (disableTicks > 0 && level.isLoaded(pos) && level.getBlockEntity(pos) instanceof BaseStationBlockEntity station) {
                station.applyEmpDisable(disableTicks);
                sparkBurst(level, pos);
            }
        }

        // 4c. Modern Engineering Grid (jams radios, blacks out monitors, malfunctions generators/solars,
        // drains Battery Banks to 0, and trips all Breaker Panels OFF)
        int gridDisableTicks = Math.max(200, pulse.disableTicksAt(ox, oy, oz));
        EngineeringNetworkApi.applyEmpPulse(level, BlockPos.containing(ox, oy, oz), radius, gridDisableTicks);

        // 5. Airborne FPV drones & non-ballistic cruise missiles within EMP radius
        double entityRange = Math.min(256.0, radius);
        AABB box = new AABB(ox - entityRange, oy - entityRange, oz - entityRange,
                ox + entityRange, oy + entityRange, oz + entityRange);

        for (DroneEntity drone : level.getEntitiesOfClass(DroneEntity.class, box,
                d -> d.isAlive() && !d.isRemoved() && d.isFlying() && !d.hasLostLink())) {
            double intensity = pulse.intensityAt(drone.getX(), drone.getY(), drone.getZ());
            if (intensity <= 0.08) {
                continue;
            }
            drone.applyJamInterference((float) Math.min(1.0, intensity));
            if (!drone.isEccmHardened() || intensity >= 0.75) {
                drone.cutPower();
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        drone.getX(), drone.getY() + 0.2, drone.getZ(), 12, 0.35, 0.3, 0.35, 0.12);
            }
        }

        for (CruiseMissileEntity missile : level.getEntitiesOfClass(CruiseMissileEntity.class, box,
                m -> m.isAlive() && !m.isRemoved() && !(m instanceof BallisticMissileEntity) && !m.isCrippled())) {
            double intensity = pulse.intensityAt(missile.getX(), missile.getY(), missile.getZ());
            if (intensity <= 0.15) {
                continue;
            }
            if (!missile.isEccmHardened() || intensity >= 0.85) {
                missile.applyJamDisruption(level, intensity >= 0.65);
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                        missile.getX(), missile.getY(), missile.getZ(), 14, 0.4, 0.4, 0.4, 0.12);
            }
        }
    }

    private static void sparkBurst(ServerLevel level, BlockPos pos) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                14, 0.45, 0.35, 0.45, 0.12);
    }
}
