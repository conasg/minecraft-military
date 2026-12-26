package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.core.FlightStatus;
import com.conasg.modernwarfare.core.flight.Flight;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.network.InterceptDebrisPayload;
import com.conasg.modernwarfare.mc.vehicle.RocketTracks;
import com.conasg.modernwarfare.core.warhead.ImpactReport;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.Locale;

/** Applies terminal flight effects and reports missile outcomes to consoles, players, and the log. */
public final class MissileOutcomeReporter {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final double FOOLED_SHORT = 18.0;

    private MissileOutcomeReporter() {
    }

    /** Complete a visible missile flight, including its world effect and every reporting channel. */
    static void completeEntity(ServerLevel server, CruiseMissileEntity missile, Flight flight,
                               FlightStatus status, @Nullable Vec3 recordedImpact) {
        if (missile.isInterceptor() && status == FlightStatus.HIT) {
            // The interceptor's airburst IS its effect — don't also fire its placeholder warhead.
            intercept(server, missile, flight, missile.interceptMissionId(),
                    missile.interceptionThreat(), recordedImpact, missile.launchOrigin());
        } else if (missile.isInterceptor() && status == FlightStatus.EXPIRED) {
            InterceptDebrisPayload.send(server, missile.position(), missile.getDeltaMovement().scale(20.0), 0.35f);
            com.conasg.modernwarfare.mc.effects.OverpressureBridge.selfDestruct(
                    server, missile.getX(), missile.getY(), missile.getZ());
        } else {
            applyImpact(server, flight, missile);
            Vec3 at = recordedImpact != null ? recordedImpact : missile.position();
            if (!RocketTracks.landed(server, missile.reportId(), BlockPos.containing(at)) && missile.originConsole() == null) {
                announce(server, missile, flight, status, recordedImpact, missile.launchOrigin());
            }
        }
        reportConsole(server, missile.originConsole(), missile.reportId(), status);
    }

    /** Complete a virtual ballistic flight, which has no entity from which to broadcast an impact. */
    static void completeVirtual(ServerLevel server, Flight flight, int missionId,
                                @Nullable BlockPos originConsole) {
        applyImpact(server, flight, null);
        RocketTracks.landed(server, missionId, BlockPos.containing(Conv.mc(flight.state().position())));
        reportConsole(server, originConsole, missionId, flight.status());
        LOGGER.info("Ballistic mission {} ended virtually: {}", missionId, flight.status());
    }

    private static void intercept(ServerLevel server, CruiseMissileEntity interceptor, Flight flight,
                                  int missionId, @Nullable Entity threat, @Nullable Vec3 recordedImpact,
                                  @Nullable Vec3 launchOrigin) {
        if (missionId != 0) {
            Vec3 burst = recordedImpact != null ? recordedImpact : interceptor.position();
            airburst(server, burst);
            BallisticFlightManager manager = BallisticFlightManager.get(server);
            // MaRV terminal evasive jinks give descending ballistic RVs a 45% chance to evade terminal ABM lock
            if (manager.isMarv(missionId) && manager.isDescending(missionId)
                    && server.getRandom().nextDouble() < 0.45) {
                server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                        burst.x, burst.y, burst.z, 14, 1.2, 1.2, 1.2, 0.15);
                Broadcasts.nearby(server, Component.literal("ABM miss: ballistic RV evaded with MaRV maneuver!"),
                        burst, launchOrigin != null ? launchOrigin : burst);
                return;
            }
            var threatVelocity = manager.velocityOf(missionId);
            InterceptDebrisPayload.send(server, burst, threatVelocity != null
                    ? Conv.mc(threatVelocity) : interceptor.getDeltaMovement().scale(20.0), 1.4f);
            manager.intercepted(server, missionId);
            LOGGER.info("ABM interception: ballistic threat down at {}, {}, {}  ({}s)",
                    (int) burst.x, (int) burst.y, (int) burst.z, oneDecimal(flight.totalTime()));
            Broadcasts.nearby(server, Component.translatable(
                            "message.modern_warfare.broadcast.abm_intercept",
                            (int) burst.x, (int) burst.y, (int) burst.z, oneDecimal(flight.totalTime())),
                    burst, launchOrigin != null ? launchOrigin : burst);
            return;
        }

        Vec3 burst = threat != null && threat.isAlive()
                ? threat.position() : recordedImpact != null ? recordedImpact : interceptor.position();
        if (threat instanceof VehicleEntity vehicle) {
            burst = vehicle.besideHull(interceptor.position()); // its fuse sets it off a little way out
        }
        // Whatever dropped it, a chaff cloud beside the target can set the rocket off early
        if (threat != null && threat.isAlive()
                && com.conasg.modernwarfare.mc.munition.ChaffDecoyManager.rollDecoySpoof(server, threat.position())) {
            burst = shortOf(burst, interceptor.getDeltaMovement());
            airburst(server, burst);
            server.sendParticles(net.minecraft.core.particles.ParticleTypes.END_ROD,
                    burst.x, burst.y, burst.z, 16, 1.5, 1.0, 1.5, 0.12);
            Broadcasts.nearby(server, Component.literal("SAM decoyed by hostile chaff cloud!"),
                    burst, launchOrigin != null ? launchOrigin : burst);
            return;
        }
        airburst(server, burst);
        if (threat != null) {
            InterceptDebrisPayload.send(server, burst, threat.getDeltaMovement().scale(20.0),
                    threat instanceof DroneEntity ? 0.3f : 1.0f);
        }
        if (threat instanceof VehicleEntity vehicle) {
            vehicle.pepper(server, burst);
        } else if (threat instanceof CruiseMissileEntity missile && missile.isAlive()) {
            if (!missile.isCrippled() && server.getRandom().nextDouble() < ModernWarfareConfig.samTumbleChance()) {
                missile.cripple(server);
            } else {
                missile.cookOff(server);
            }
        } else if (threat instanceof DroneEntity drone && drone.isAlive()) {
            if (!drone.isCrippled() && !drone.onGround()
                    && server.getRandom().nextDouble() < ModernWarfareConfig.samTumbleChance()) {
                drone.cripple(server);
            } else {
                drone.hurtServer(server, server.damageSources().generic(), 100f);
            }
        }
        LOGGER.info("Interception: threat down at {}, {}, {}  ({}s)",
                (int) burst.x, (int) burst.y, (int) burst.z, oneDecimal(flight.totalTime()));
        Broadcasts.nearby(server, Component.translatable(
                        "message.modern_warfare.broadcast.intercept",
                        (int) burst.x, (int) burst.y, (int) burst.z, oneDecimal(flight.totalTime())),
                burst, launchOrigin != null ? launchOrigin : burst);
    }

    private static void announce(ServerLevel server, CruiseMissileEntity missile, Flight flight,
                                 FlightStatus status, @Nullable Vec3 recordedImpact,
                                 @Nullable Vec3 launchOrigin) {
        Vec3 at = recordedImpact != null ? recordedImpact : missile.position();
        double distance = launchOrigin != null ? launchOrigin.distanceTo(at) : 0.0;
        LOGGER.info("{}: {} at {}, {}, {}  ({} blocks, {}s)", missile.broadcastName(), status,
                (int) at.x, (int) at.y, (int) at.z, Math.round(distance), oneDecimal(flight.totalTime()));
        Broadcasts.nearby(server, Component.translatable("message.modern_warfare.broadcast.impact",
                        missile.getType().getDescription(),
                        Component.translatable("status.modern_warfare.flight."
                                + status.name().toLowerCase(Locale.ROOT)),
                        (int) at.x, (int) at.y, (int) at.z, Math.round(distance),
                        oneDecimal(flight.totalTime())),
                at, launchOrigin != null ? launchOrigin : at);
    }

    static void reportConsole(ServerLevel server, @Nullable BlockPos consolePos,
                              int shotId, FlightStatus status) {
        if (consolePos == null) {
            return;
        }
        ShotStatus outcome = status == FlightStatus.HIT ? ShotStatus.HIT : ShotStatus.LOST;
        if (server.getBlockEntity(consolePos) instanceof ConsoleBlockEntity console) {
            console.reportShot(shotId, outcome);
        } else if (server.getBlockEntity(consolePos) instanceof PanelBlockEntity panel) {
            PanelBlockEntity master = panel.master();
            if (master != null) {
                master.reportShot(shotId, outcome);
            }
        }
    }

    private static void applyImpact(ServerLevel server, Flight flight, @Nullable CruiseMissileEntity airframe) {
        ImpactReport report = flight.impactReport();
        if (report != null) {
            ImpactEffects.apply(server, report, airframe);
        }
    }

    /** Where a fooled rocket goes off: on its way in, too far from its target to hurt it. */
    public static Vec3 shortOf(Vec3 target, Vec3 flying) {
        return target.subtract(flying.normalize().scale(FOOLED_SHORT));
    }

    private static void airburst(ServerLevel server, Vec3 at) {
        // Overpressure handles the dynamic shockwave-timed airburst acoustics natively
        com.conasg.modernwarfare.mc.effects.OverpressureBridge.detonateIntercept(server, at.x, at.y, at.z);
    }

    private static String oneDecimal(double value) {
        return String.format("%.1f", value);
    }
}
