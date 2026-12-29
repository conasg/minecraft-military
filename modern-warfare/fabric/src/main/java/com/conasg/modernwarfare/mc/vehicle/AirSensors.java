package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.sensing.Emission;
import com.conasg.modernwarfare.core.sensing.NoseRadar;
import com.conasg.modernwarfare.core.sensing.Radar;
import com.conasg.modernwarfare.core.sensing.RadarEars;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.core.sensing.TrackStore;
import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.core.vehicle.RadarMast;
import com.conasg.modernwarfare.mc.BallisticFlightManager;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.radar.Emitters;
import com.conasg.modernwarfare.mc.radar.Iff;
import com.conasg.modernwarfare.mc.radar.KnownLandSight;
import com.conasg.modernwarfare.mc.radar.RadarWorldContacts;
import com.conasg.modernwarfare.mc.radar.TargetCategory;
import com.conasg.modernwarfare.mc.team.TeamManager;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * What a plane finds out for itself: the radar in its nose, which the pilot switches on and off, and the set that hears
 * other radars, which always listens. While the radar is on, others hear it as well. An anti-aircraft gun has the same, but
 * its radar is on an arm that has to go up first.
 */
public final class AirSensors {

    private static final int SWEEPS = 5;
    private static final int LISTENS = 10;
    private static final double SECONDS = 0.05;
    private static final Set<AirSensors> ON = new HashSet<>();

    private final VehicleEntity vehicle;
    private final NoseRadar nose;
    private final Radar radar;
    private final RadarEars ears = new RadarEars();
    private List<Emitters.Emitter> audible = List.of();
    private final Set<Long> friends = new HashSet<>();
    private final Set<Long> flying = new HashSet<>();
    private final RadarMast mast = new RadarMast();
    private boolean on;

    AirSensors(VehicleEntity vehicle, NoseRadar.Spec spec) {
        this.vehicle = vehicle;
        this.nose = new NoseRadar(spec);
        this.radar = new Radar(nose, new TrackStore(2.0, 0.4));
    }

    /** Something the radar sees. The speed is in blocks per second. */
    public record Contact(long id, net.minecraft.world.phys.Vec3 at, net.minecraft.world.phys.Vec3 velocity, boolean friendly) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Contact> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Contact::id, net.minecraft.world.phys.Vec3.STREAM_CODEC, Contact::at,
                net.minecraft.world.phys.Vec3.STREAM_CODEC, Contact::velocity, ByteBufCodecs.BOOL, Contact::friendly, Contact::new);
    }

    /**
     * A radar that is heard.
     *
     * @param way   which way it is, one block long
     * @param place where it is, once that is known
     * @param quiet whether it has fallen silent since
     * @param flies whether it is in a plane
     */
    public record Heard(long id, net.minecraft.world.phys.Vec3 way, Optional<net.minecraft.world.phys.Vec3> place, boolean quiet, boolean flies,
                        boolean friendly) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Heard> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_LONG, Heard::id, net.minecraft.world.phys.Vec3.STREAM_CODEC, Heard::way,
                ByteBufCodecs.optional(net.minecraft.world.phys.Vec3.STREAM_CODEC), Heard::place, ByteBufCodecs.BOOL, Heard::quiet,
                ByteBufCodecs.BOOL, Heard::flies, ByteBufCodecs.BOOL, Heard::friendly, Heard::new);
    }

    /** Server to the crew: everything the plane knows. */
    public record Picture(int vehicle, boolean on, List<Contact> contacts, List<Heard> heard) implements CustomPacketPayload {
        public static final Type<Picture> TYPE = new Type<>(ModernWarfare.id("air_picture"));
        static final StreamCodec<RegistryFriendlyByteBuf, Picture> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Picture::vehicle, ByteBufCodecs.BOOL, Picture::on, Contact.CODEC.apply(ByteBufCodecs.list()), Picture::contacts,
                Heard.CODEC.apply(ByteBufCodecs.list()), Picture::heard, Picture::new);

        @Override
        public Type<Picture> type() {
            return TYPE;
        }
    }

    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(Picture.TYPE, Picture.CODEC);
    }

    /** Every vehicle whose radar is on. */
    public static List<AirSensors> switchedOn(ServerLevel level) {
        ON.removeIf(one -> !one.on || one.vehicle.isRemoved());
        return ON.stream().filter(one -> one.vehicle.level() == level).toList();
    }

    /** Whose vehicle it is: the first player's aboard. */
    public static String teamOf(VehicleEntity one) {
        for (Entity aboard : one.getPassengers()) {
            if (aboard instanceof Player player) {
                return TeamManager.teamIdOf(player);
            }
        }
        return "";
    }

    public VehicleEntity vehicle() {
        return vehicle;
    }

    public boolean isOn() {
        return on;
    }

    /** @return whether it could be switched */
    boolean toggle() {
        if (!on && !canRun()) {
            return false;
        }
        set(!on);
        return true;
    }

    private boolean canRun() {
        VehicleTurret turret = vehicle.turret();
        // A turret has a small engine of its own for this, so nobody has to sit at the wheel
        boolean powered = turret == null ? vehicle.isRunning() : vehicle.hasPower() && !turret.isBroken();
        return powered && !vehicle.damage().isWreck() && !vehicle.getPassengers().isEmpty();
    }

    private void set(boolean now) {
        on = now;
        if (now) {
            ON.add(this);
        } else {
            ON.remove(this);
            radar.clearTracks();
        }
    }

    private Vec3 eye() {
        VehicleArms arms = vehicle.arms();
        VehicleTurret turret = vehicle.turret();
        if (turret != null) {
            return vehicle.state().toWorld(turret.spec().antennaAt(turret.turn()));
        }
        return arms == null ? vehicle.state().position() : arms.sight(1);
    }

    public Emission emission() {
        return nose.emission(eye());
    }

    /** Whether its radar sees something now. */
    public boolean sees(Entity one) {
        return on && radar.tracks().stream().anyMatch(track -> track.id() == one.getId());
    }

    /** Whether something the radar sees answers as a friend. Whoever does not is unknown, and may still be one without a radio. */
    private static boolean answers(ServerLevel level, long id, String team) {
        if (id < 0) { // a ballistic missile high up, which is not in the world
            return !team.isEmpty() && team.equals(BallisticFlightManager.get(level).squawk((int) id));
        }
        Entity one = level.getEntity((int) id);
        return one != null && Iff.isFriendly(team, one);
    }

    /** Everything it sees that is not on its own side. */
    List<FlakAim.Target> targets() {
        if (!on || !(vehicle.level() instanceof ServerLevel level)) {
            return List.of();
        }
        String team = teamOf(vehicle);
        return radar.tracks().stream().filter(track -> !answers(level, track.id(), team)).map(track -> new FlakAim.Target(track.id(), track.position(), track.velocity())).toList();
    }

    /** The radars on the ground that it hears at the moment and that are not on its own side. */
    List<Emitters.Emitter> hostileSites() {
        String team = teamOf(vehicle);
        return audible.stream().filter(one -> one.block() != null && !one.isFriendlyTo(team)).toList();
    }

    void tick(ServerLevel level) {
        if (on && !canRun()) {
            set(false);
        }
        mast.tick(on);
        boolean ready = vehicle.turret() == null || mast.isUp();
        nose.face(vehicle.state().forward());
        if (vehicle.getPassengers().isEmpty()) {
            audible = List.of();
            return;
        }
        Vec3 eye = eye();
        double now = level.getGameTime() * SECONDS;
        String team = teamOf(vehicle);
        if (on && ready && vehicle.tickCount % SWEEPS == 0) {
            var seen = RadarWorldContacts.collect(level, Conv.mc(eye), nose.spec().range(), TargetCategory.defaultMask()).stream()
                    .filter(target -> target.id() != vehicle.getId()).toList();
            radar.tick(eye, seen, new KnownLandSight(level), SWEEPS * SECONDS);
        }
        if (vehicle.tickCount % LISTENS == 0) {
            audible = Emitters.heardFrom(level, eye).stream().filter(one -> one.vehicle() != vehicle).toList();
            for (Emitters.Emitter one : audible) {
                ears.hear(one.id(), eye, one.emission().position(), one.block() != null, now);
                note(friends, one.id(), one.isFriendlyTo(team));
                note(flying, one.id(), one.vehicle() != null && one.vehicle().spec().flies());
            }
        }
        if (vehicle.tickCount % SWEEPS == 0) {
            send(level, eye, now, team);
        }
    }

    private static void note(Set<Long> all, long id, boolean is) {
        if (is) {
            all.add(id);
        } else {
            all.remove(id);
        }
    }

    /** What the crew are shown. */
    public Picture picture() {
        return vehicle.level() instanceof ServerLevel level ? picture(level, eye(), level.getGameTime() * SECONDS, teamOf(vehicle))
                : new Picture(vehicle.getId(), on, List.of(), List.of());
    }

    private Picture picture(ServerLevel level, Vec3 eye, double now, String team) {
        List<Contact> contacts = new ArrayList<>();
        if (on) {
            for (Track track : radar.tracks()) {
                contacts.add(new Contact(track.id(), Conv.mc(track.position()), Conv.mc(track.velocity()), answers(level, track.id(), team)));
            }
        }
        List<Heard> heard = ears.heard(eye, now).stream()
                .map(one -> new Heard(one.id(), Conv.mc(one.way()), one.place().map(Conv::mc), one.quiet(), flying.contains(one.id()), friends.contains(one.id())))
                .toList();
        return new Picture(vehicle.getId(), on, contacts, heard);
    }

    private void send(ServerLevel level, Vec3 eye, double now, String team) {
        Picture picture = picture(level, eye, now, team);
        for (Entity aboard : vehicle.getPassengers()) {
            if (aboard instanceof ServerPlayer player && ServerPlayNetworking.canSend(player, Picture.TYPE)) {
                ServerPlayNetworking.send(player, picture);
            }
        }
    }
}
