package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.flight.Onlooker;
import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.conasg.modernwarfare.mc.radar.RadarMemory;
import com.conasg.modernwarfare.mc.radar.SiteMemory;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Cruise missiles and attack drones on their way over land where nobody is. They are taken out of the world and only worked
 * out, so no land has to be loaded for them. Before one comes near an {@link Onlooker} its land is loaded, and it is put back.
 */
public final class QuietFlights extends SavedData {

    /** Seconds before it matters to somebody at which its land is asked for, at which it comes back, and by which it must be back. */
    private static final double PREPARES = 9;
    private static final double RETURNS = 5;
    private static final double LATEST = 4;
    private static final int LAND = 4;
    /** How much of its way must be loaded before it comes back, in blocks. */
    private static final double SEES = 128;
    private static final int LOOKS_EVERY = 5;
    /** What can be seen a little beyond the last land that a player gets. */
    private static final double MARGIN = 32;
    /** How far from its target it is certainly there, on top of where it begins its attack. */
    private static final double BEFORE_ATTACK = 64;
    /** A radar wakes the guns and batteries this near to it. */
    private static final double SITE = 128;
    private static final int SITE_LAND = 3;

    private static final Codec<QuietFlights> CODEC = CompoundTag.CODEC.listOf().xmap(QuietFlights::new, QuietFlights::save);
    private static final SavedDataType<QuietFlights> TYPE = new SavedDataType<>(
            ModernWarfare.id("quiet_flights"), QuietFlights::new, CODEC, DataFixTypes.LEVEL);

    private final List<CruiseMissileEntity> away = new ArrayList<>();
    private List<CompoundTag> saved = List.of();

    private record Seen(long time, List<Onlooker> all) {
    }

    private static final Map<ServerLevel, Seen> ONLOOKERS = new HashMap<>();

    private QuietFlights() {
    }

    private QuietFlights(List<CompoundTag> saved) {
        this.saved = List.copyOf(saved);
    }

    public static void register() {
        ServerTickEvents.END_LEVEL_TICK.register(level -> {
            QuietFlights flights = level.getDataStorage().get(TYPE);
            if (flights != null) {
                flights.tick(level);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ONLOOKERS.clear());
    }

    private static QuietFlights get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    /** Whether the missile with this number is on its way out of sight. */
    public static boolean isAway(ServerLevel level, int id) {
        QuietFlights flights = level.getDataStorage().get(TYPE);
        return flights != null && flights.away.stream().anyMatch(one -> one.getId() == id);
    }

    /** Those on their way out of sight. */
    public static List<CruiseMissileEntity> away(ServerLevel level) {
        QuietFlights flights = level.getDataStorage().get(TYPE);
        return flights == null ? List.of() : List.copyOf(flights.away);
    }

    /** Seconds until this missile may matter to somebody. */
    private static double soonest(ServerLevel level, CruiseMissileEntity missile) {
        return missile.cruise().map(flight -> {
            Onlooker target = new Onlooker(flight.target(), 0, flight.config().terminalRange() + BEFORE_ATTACK);
            // Its target does not watch it coming, so for that it need not be back so early
            return Math.min(Onlooker.soonest(flight::whereabouts, onlookers(level)), Onlooker.soonest(flight::whereabouts, List.of(target)) + LATEST);
        }).orElse(0.0);
    }

    /** A missile in the world asks whether it may leave it. */
    static boolean take(ServerLevel level, CruiseMissileEntity missile) {
        if (missile.tickCount % LOOKS_EVERY != 0 || soonest(level, missile) <= Onlooker.LOOKS_AHEAD || FlightChunkTickets.isHunted(missile)) {
            return false;
        }
        QuietFlights flights = get(level);
        missile.setUnseen(true);
        missile.discard();
        flights.away.add(missile);
        flights.setDirty();
        return true;
    }

    /** As if the world had been closed and opened again. For tests. */
    public static void reopen(ServerLevel level) {
        QuietFlights flights = get(level);
        List<CompoundTag> all = flights.save();
        flights.away.clear();
        flights.saved = all;
    }

    /** How many there are. For tests. */
    public static int count(ServerLevel level) {
        return get(level).away.size() + get(level).saved.size();
    }

    private void tick(ServerLevel level) {
        if (!saved.isEmpty()) {
            for (CompoundTag tag : saved) {
                if (EntityType.loadEntityRecursive(tag, level, new EntitySpawnRequest(EntitySpawnReason.LOAD, false), EntityProcessor.NOP)
                        instanceof CruiseMissileEntity missile && missile.cruise().isPresent()) {
                    missile.setUnseen(true);
                    missile.discard(); // it is not in the world
                    away.add(missile);
                }
            }
            saved = List.of();
        }
        if (away.isEmpty()) {
            return;
        }
        if (DimensionInterference.isScrambled(level)) {
            away.clear();
        }
        away.removeIf(missile -> {
            double soonest = soonest(level, missile);
            if (soonest <= PREPARES) {
                double returns = Math.max(0, soonest - RETURNS);
                ask(level, missile, returns, LAND);
                for (int further = 1; further <= 3; further++) {
                    ask(level, missile, returns + further, LAND - 1);
                }
                if (wakeSites(level, missile) && soonest <= RETURNS && missile.comeBack(level, SEES)) {
                    return true;
                }
                if (soonest <= LATEST) {
                    return false; // it waits for its land, which nobody can see
                }
            }
            return missile.flyUnseen(level);
        });
        setDirty();
    }

    /** Asks for the land where it will be after so many seconds. */
    private static void ask(ServerLevel level, CruiseMissileEntity missile, double seconds, int radius) {
        missile.cruise().ifPresent(flight -> {
            var there = flight.whereabouts(seconds);
            level.getChunkSource().addTicketWithRadius(FlightChunkTickets.MISSILE, ChunkPos.containing(BlockPos.containing(there.x(), 0, there.z())), radius);
        });
    }

    private List<CompoundTag> save() {
        List<CompoundTag> all = new ArrayList<>(saved);
        for (CruiseMissileEntity missile : away) {
            TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, missile.registryAccess());
            missile.saveWithoutId(out);
            CompoundTag tag = out.buildResult();
            tag.putString("id", BuiltInRegistries.ENTITY_TYPE.getKey(missile.getType()).toString());
            all.add(tag);
        }
        return all;
    }

    // --- Who there is --------------------------------------------------------------------------

    private static List<Onlooker> onlookers(ServerLevel level) {
        long now = level.getGameTime();
        Seen last = ONLOOKERS.get(level);
        if (last == null || now - last.time >= LOOKS_EVERY || now < last.time) {
            last = new Seen(now, find(level));
            ONLOOKERS.put(level, last);
        }
        return last.all;
    }

    private static List<Onlooker> find(ServerLevel level) {
        List<Onlooker> all = new ArrayList<>();
        double view = level.getServer().getPlayerList().getViewDistance() * 16 + MARGIN;
        for (ServerPlayer player : level.players()) {
            double speed = player.getRootVehicle() instanceof VehicleEntity vehicle ? vehicle.state().velocity().length() : player.getKnownMovement().length() * 20;
            all.add(new Onlooker(Conv.core(player.position()), speed, view));
            FeedSessions.camerasOf(player).forEach(camera -> all.add(new Onlooker(Conv.core(camera), 0, view)));
        }
        for (Entity drone : FlightChunkTickets.dronesIn(level)) {
            all.add(new Onlooker(Conv.core(drone.position()), drone.getDeltaMovement().length() * 20, view));
        }
        for (AirSensors sensors : AirSensors.switchedOn(level)) {
            all.add(new Onlooker(sensors.emission().position(), sensors.vehicle().state().velocity().length(), sensors.emission().range()));
        }
        for (RadarBlockEntity radar : ActiveRadars.allIn(level)) {
            all.add(new Onlooker(radar.emission().position(), 0, radar.emission().range()));
        }
        // Loaded or not: one whose land is just being loaded is not among the active ones yet
        RadarMemory.get(level).all().forEach(radar -> all.add(new Onlooker(radar.dish(), 0, radar.range())));
        for (SiteMemory.Site site : SiteMemory.get(level).all(level)) {
            if (site.reach() > 0) {
                all.add(new Onlooker(Conv.core(Vec3.atCenterOf(site.pos())), 0, site.reach()));
            }
        }
        return all;
    }

    /**
     * A missile wakes the air defences that it will come in reach of, so that a base with nobody at home can still shoot at it.
     * They need some time to find it, so this is well before it gets there.
     *
     * @return whether all of them are awake
     */
    static boolean wakeSites(ServerLevel level, CruiseMissileEntity missile) {
        var at = Conv.core(missile.position());
        double sooner = missile.getDeltaMovement().length() * 20 * PREPARES;
        List<SiteMemory.Site> sites = SiteMemory.get(level).all(level);
        List<BlockPos> wanted = new ArrayList<>();
        for (RadarMemory.Known radar : RadarMemory.get(level).within(at, sooner)) {
            if (!radar.code().isEmpty() && radar.code().equals(missile.iffCode())) {
                continue;
            }
            wanted.add(radar.pos());
            sites.stream().map(SiteMemory.Site::pos).filter(pos -> pos.closerThan(radar.pos(), SITE)).forEach(wanted::add);
        }
        for (SiteMemory.Site site : sites) {
            if (site.reach() > 0 && Conv.core(Vec3.atCenterOf(site.pos())).horizontalDistance(at) < site.reach() + sooner) {
                wanted.add(site.pos());
            }
        }
        for (BlockPos site : wanted) {
            level.getChunkSource().addTicketWithRadius(FlightChunkTickets.MISSILE, ChunkPos.containing(site), SITE_LAND);
        }
        return wanted.stream().allMatch(level::isPositionEntityTicking);
    }
}
