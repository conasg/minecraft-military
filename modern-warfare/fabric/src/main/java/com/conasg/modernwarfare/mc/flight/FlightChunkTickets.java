package com.conasg.modernwarfare.mc.flight;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.warhead.BunkerBusterWarhead;
import com.conasg.modernwarfare.core.warhead.ClusterWarhead;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.NapalmWarhead;
import com.conasg.modernwarfare.core.warhead.NuclearSubtype;
import com.conasg.modernwarfare.core.warhead.NuclearWarhead;
import com.conasg.modernwarfare.core.warhead.ThermobaricWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.overpressure.mc.engine.BlastChunkTickets;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.stream.Stream;

/** Shared self-expiring chunk-ticket policy for long-range flying entities and ballistic reentry. */
public final class FlightChunkTickets {

    private static final int LIVE_FLAGS =
            TicketType.FLAG_LOADING | TicketType.FLAG_SIMULATION | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED;

    public static final TicketType MISSILE = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("missile"), new TicketType(40L, LIVE_FLAGS));
    public static final TicketType DRONE = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("drone"), new TicketType(40L, LIVE_FLAGS));
    public static final TicketType REENTRY = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("reentry"), new TicketType(40L, LIVE_FLAGS));

    /** Land in front of a plane with somebody in it. They bring their own land along, so this only has to be ready sooner. */
    public static final TicketType PLANE = Registry.register(
            BuiltInRegistries.TICKET_TYPE, ModernWarfare.id("plane"), new TicketType(40L, TicketType.FLAG_LOADING | TicketType.FLAG_CAN_EXPIRE_IF_UNLOADED));
    /** In chunks: half the width of the lane, how far apart its pieces lie and where the last one is. */
    private static final int LANE = 3;
    private static final int LANE_STEP = 3;
    private static final int LANE_ENDS = 12;

    private FlightChunkTickets() {
    }

    /** Missiles in the air, and how much land each keeps around it. */
    private static final Map<Entity, Integer> FLYING = new WeakHashMap<>();
    /** Drones with somebody at the controls, who sees what they see. */
    private static final Set<Entity> DRONES = Collections.newSetFromMap(new WeakHashMap<>());

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(server -> waitForLand());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            FLYING.clear();
            DRONES.clear();
        });
    }

    /**
     * A missile asks for land as it flies. If it gets to the edge before that land is ready it stops, and could not ask
     * again. Its ticket would run out and it would hang there for good, so we ask for it.
     */
    private static void waitForLand() {
        FLYING.keySet().removeIf(Entity::isRemoved);
        FLYING.forEach((missile, radius) -> {
            if (missile.level() instanceof ServerLevel level && !level.isPositionEntityTicking(missile.blockPosition())) {
                keepLoaded(missile, MISSILE, radius);
            }
        });
    }

    public static void keepMissileLoaded(Entity entity, int radius) {
        keepLoaded(entity, MISSILE, radius);
        FLYING.put(entity, radius);
    }

    /** Everything flying about that sees or shoots, and is not itself a missile. */
    public static List<Entity> dronesIn(ServerLevel level) {
        return Stream.concat(DRONES.stream(), FLYING.keySet().stream().filter(VehicleEntity.class::isInstance))
                .filter(one -> one.level() == level && !one.isRemoved()).distinct().toList();
    }

    /** Whether a rocket is after this missile. */
    public static boolean isHunted(Entity missile) {
        return FLYING.keySet().stream().anyMatch(one -> one instanceof CruiseMissileEntity rocket && !rocket.isRemoved() && rocket.isAfter(missile));
    }

    public static void keepDroneLoaded(Entity entity, int radius) {
        keepLoaded(entity, DRONE, radius);
        DRONES.add(entity);
    }

    /**
     * The game makes new land equally fast on every side of a player. Somebody in a jet needs what lies ahead first, or
     * they fly off the edge of it.
     */
    public static void prepareLane(ServerLevel level, Vec3 from, Vec3 velocity) {
        double speed = velocity.horizontalLength();
        int far = Math.min(LANE_ENDS, level.getServer().getPlayerList().getViewDistance());
        for (int ahead = LANE_STEP; speed > 0 && ahead <= far; ahead += LANE_STEP) {
            Vec3 at = from.add(velocity.scale(ahead * 16 / speed));
            level.getChunkSource().addTicketWithRadius(PLANE, ChunkPos.containing(BlockPos.containing(at.x(), 0, at.z())), LANE);
        }
    }

    public static void prewarmReentry(ServerLevel level, ChunkPos chunk, int radius) {
        level.getChunkSource().addTicketWithRadius(REENTRY, chunk, radius);
    }

    /**
     * Estimates the Overpressure blast radius (blocks) that should be asynchronously pre-warmed
     * ahead of impact for {@code warhead}, or {@code 0} when the missile's normal flight ticket
     * already covers the detonation footprint (or the warhead is a high-altitude EMP burst).
     */
    public static double expectedBlastRadiusBlocks(@Nullable Warhead warhead) {
        if (warhead == null) {
            return 0.0;
        }
        if (warhead instanceof NuclearWarhead nw) {
            return nw.subtype() == NuclearSubtype.EMP ? 0.0 : 180.0;
        }
        if (warhead instanceof HighExplosiveWarhead he) {
            double p = he.power();
            if (p >= 7.0) {
                return 90.0;
            }
            if (p >= 5.5) {
                return 72.0;
            }
            return 56.0;
        }
        if (warhead instanceof BunkerBusterWarhead
                || warhead instanceof ClusterWarhead
                || warhead instanceof NapalmWarhead
                || warhead instanceof ThermobaricWarhead) {
            return 64.0;
        }
        return 0.0;
    }

    /**
     * Asynchronously pre-warms the full blast footprint around {@code target} via Overpressure's
     * self-expiring {@link BlastChunkTickets#BLAST} ticket so distant nuclear and heavy-HE strikes
     * arrive to already-loaded chunks with zero {@code t = 0} main-thread stall.
     */
    public static void prewarmTargetForWarhead(ServerLevel level, Vec3 target, @Nullable Warhead warhead) {
        double blastRadius = expectedBlastRadiusBlocks(warhead);
        if (blastRadius > 48.0) {
            BlastChunkTickets.prewarm(
                    level,
                    BlockPos.containing(target.x(), target.y(), target.z()),
                    blastRadius);
        }
    }

    /**
     * Pre-loads and marks a remote launch chunk (and its surrounding simulation bubble) as
     * entity-ticking before spawning a missile there — otherwise an entity spawned outside every
     * player's simulation distance never receives its first {@code tick()} and sits frozen.
     */
    public static void prewarmMissileLaunch(ServerLevel level, ChunkPos chunk, int radius) {
        level.getChunkSource().addTicketWithRadius(MISSILE, chunk, radius);
        level.getChunk(chunk.x(), chunk.z());
    }

    private static void keepLoaded(Entity entity, TicketType ticket, int radius) {
        if (entity.level() instanceof ServerLevel server) {
            ChunkPos chunk = ChunkPos.containing(entity.blockPosition());
            server.getChunkSource().addTicketWithRadius(ticket, chunk, radius);
        }
    }
}
