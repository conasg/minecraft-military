package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.Hold;
import com.conasg.modernwarfare.core.vehicle.HullShape;
import com.conasg.modernwarfare.core.vehicle.RampSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * Vehicles inside vehicles, seen from both sides: what is in the hold of this one, and where this one is tied down in
 * another. {@link Hold} has the rules. Something that is tied down has no movement of its own: it is put where its place in
 * the hold is, in every game, right after the one that carries it has moved.
 */
public final class VehicleHold {

    private static final double STILL = 0.15;
    private static final int LOOKS_EVERY = 4;
    /** Still for so many looks, it is tied down. */
    private static final int CALM = 3;
    private static final double ROLLS = 0.5;
    private static final double PULLS = 0.3;
    /** How long something waits for the land that its carrier is in to load, in ticks. */
    private static final int WAITS = 400;
    private static final int TELLS_EVERY = 40;

    private final VehicleEntity me;
    private final List<VehicleEntity> inside = new ArrayList<>();
    private int calm;
    private int waited;
    private int toldAt = -TELLS_EVERY;
    @Nullable
    private UUID wanted;
    private double burden;

    VehicleHold(VehicleEntity me) {
        this.me = me;
    }

    // --- Being carried -------------------------------------------------------------------------

    public boolean isTied() {
        return !me.tied().isEmpty();
    }

    /** What carries this one, or null if nothing does or it is not there yet. */
    @Nullable
    public VehicleEntity carrier() {
        List<Integer> tied = me.tied();
        return !tied.isEmpty() && me.level().getEntity(tied.getFirst()) instanceof VehicleEntity vehicle && !vehicle.isRemoved() ? vehicle : null;
    }

    /** The one it is in, tied down or not. Null if it is outside. */
    @Nullable
    public VehicleEntity room() {
        if (isTied() || me.spec().flies()) {
            return carrier();
        }
        for (VehicleEntity other : carriers(me.level(), me.spec(), me.getBoundingBox())) {
            if (Hold.isIn(other.spec(), me.spec(), Hold.Place.of(other.state(), me.state()))) {
                return other;
            }
        }
        return null;
    }

    private Hold.Place place() {
        List<Integer> tied = me.tied();
        double[] v = new double[7];
        for (int i = 0; i < v.length; i++) {
            v[i] = Float.intBitsToFloat(tied.get(i + 1));
        }
        return new Hold.Place(new Vec3(v[0], v[1], v[2]), new Quat(v[3], v[4], v[5], v[6]).normalize());
    }

    private static List<Integer> packed(int carrier, Hold.Place place) {
        List<Integer> all = new ArrayList<>(List.of(carrier));
        for (double v : new double[] {place.at().x(), place.at().y(), place.at().z(), place.turn().x(), place.turn().y(), place.turn().z(), place.turn().w()}) {
            all.add(Float.floatToIntBits((float) v));
        }
        return List.copyOf(all);
    }

    /** Where it is part of the way through a tick, or null if nothing carries it. */
    @Nullable
    VehicleState state(float partialTick) {
        VehicleEntity carrier = carrier();
        VehicleState own = me.state();
        return carrier == null ? null : still(place().on(carrier.state(partialTick), own.steer(), own.throttle()));
    }

    /** It does not drive, however fast it is flown about. */
    private static VehicleState still(VehicleState s) {
        return new VehicleState(s.position(), s.rotation(), Vec3.ZERO, Vec3.ZERO, s.steer(), s.throttle());
    }

    /** Looks whether it has been parked in a hold. */
    void look(ServerLevel level) {
        if (me.tickCount % LOOKS_EVERY != 0 || me.spec().flies()) {
            return;
        }
        VehicleEntity around = room();
        VehicleState now = me.state();
        calm = around != null && now.velocity().length() < STILL && Math.abs(now.throttle()) < PULLS ? calm + 1 : 0;
        if (around != null && (calm >= CALM || !around.isRampDown() || around.state().velocity().length() > ROLLS)) {
            tie(level, around);
        }
    }

    private void tie(ServerLevel level, VehicleEntity carrier) {
        calm = 0;
        me.setTied(packed(carrier.getId(), Hold.Place.of(carrier.state(), me.state())));
        VehicleTurret turret = me.turret();
        if (turret != null) {
            turret.centre();
        }
        carrier.hold.refresh();
        carrier.clearSeats();
        sound(level, 0.8f);
        tell("message.modern_warfare.vehicle.tied");
    }

    void untie() {
        waited = 0;
        wanted = null;
        me.setTied(List.of());
        me.letLoose();
    }

    /** Its driver steps on the pedal. */
    void pull(ServerLevel level, VehicleState asked) {
        VehicleEntity carrier = carrier();
        if (carrier == null || Math.abs(asked.throttle()) < PULLS) {
            return;
        }
        if (carrier.isFlying() || carrier.state().velocity().length() > ROLLS) {
            tell("message.modern_warfare.vehicle.tied_moving");
        } else if (!carrier.isRampDown()) {
            tell("message.modern_warfare.vehicle.tied_ramp");
        } else {
            untie();
            sound(level, 1.1f);
        }
    }

    private void sound(ServerLevel level, float pitch) {
        level.playSound(null, me.getX(), me.getY() + 0.5, me.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.2f, pitch);
    }

    private void tell(String message) {
        if (me.driverSeat() instanceof ServerPlayer player && me.tickCount - toldAt >= TELLS_EVERY) {
            toldAt = me.tickCount;
            player.sendOverlayMessage(Component.translatable(message));
        }
    }

    /** Lets go if there is nothing any more that it could be tied down in. */
    void check(ServerLevel level) {
        VehicleEntity carrier = carrier();
        if (carrier == null && wanted != null && level.getEntity(wanted) instanceof VehicleEntity found) {
            me.setTied(packed(found.getId(), place()));
            wanted = null;
            carrier = found;
        }
        waited = carrier == null ? waited + 1 : 0;
        if (waited > WAITS || (carrier != null && carrier.damage().isWreck() && !carrier.isFalling())) {
            untie();
        }
    }

    void save(ValueOutput out) {
        VehicleEntity carrier = carrier();
        UUID in = carrier == null ? wanted : carrier.getUUID();
        if (isTied() && in != null) {
            out.store("TiedIn", UUIDUtil.CODEC, in);
            out.putIntArray("TiedAt", me.tied().stream().skip(1).mapToInt(Integer::intValue).toArray());
        }
    }

    void load(ValueInput in) {
        int[] at = in.getIntArray("TiedAt").orElse(new int[0]);
        wanted = at.length == 7 ? in.read("TiedIn", UUIDUtil.CODEC).orElse(null) : null;
        if (wanted != null) {
            List<Integer> all = new ArrayList<>(List.of(-1));
            Arrays.stream(at).forEach(all::add);
            me.setTied(List.copyOf(all));
        }
    }

    // --- Carrying ------------------------------------------------------------------------------

    private boolean isCarrier() {
        return me.spec().ramp().filter(RampSpec::whole).isPresent();
    }

    /** Takes along all that is tied down in here. */
    void carry() {
        if (!isCarrier()) {
            return;
        }
        refresh();
        double weight = 0;
        for (VehicleEntity load : inside) {
            if (load.hold.isTied()) {
                weight += load.spec().mass();
                load.follow(load.hold.place(), me.lastState(), me.state());
            }
        }
        if (Math.abs(weight - burden) > 1) {
            burden = weight;
            me.handle();
        }
    }

    private void refresh() {
        inside.clear();
        if (isCarrier()) {
            for (VehicleEntity other : me.level().getEntitiesOfClass(VehicleEntity.class, me.getBoundingBox().inflate(4), v -> v != me && !v.isRemoved())) {
                if (other.hold.carrier() == me || (!other.hold.isTied() && Hold.fits(me.spec(), other.spec())
                        && Hold.isIn(me.spec(), other.spec(), Hold.Place.of(me.state(), other.state())))) {
                    inside.add(other);
                }
            }
        }
    }

    private static Hold.Place placeOf(VehicleEntity carrier, VehicleEntity load) {
        return load.hold.isTied() ? load.hold.place() : Hold.Place.of(carrier.state(), load.state());
    }

    /** What is left of its engines' push with all this aboard. */
    double share() {
        return me.spec().mass() / (me.spec().mass() + burden);
    }

    /** Whether something stands where this seat folds down. */
    public boolean blocks(int seat) {
        RampSpec ramp = me.spec().ramp().orElse(null);
        return !inside.isEmpty() && ramp != null && ramp.leadsTo(me.spec().seats().get(seat))
                && inside.stream().anyMatch(load -> Hold.blocks(load.spec(), placeOf(me, load), me.spec().seats().get(seat)));
    }

    /** Whether something stands on the ramp, so that it cannot close. */
    boolean isRampTaken() {
        return isCarrier() && me.level().getEntitiesOfClass(VehicleEntity.class, me.getBoundingBox().inflate(4), v -> v != me && !v.isRemoved()).stream()
                .anyMatch(v -> !v.hold.isTied() && Hold.fits(me.spec(), v.spec()) && Hold.isOnRamp(me.spec(), v.spec(), Hold.Place.of(me.state(), v.state())));
    }

    /** Keeps somebody on foot in here out of the vehicles. */
    Vec3 clear(Vec3 feet, Vec3 before, double radius, double height) {
        Box aisle = me.spec().ramp().orElseThrow().aisle();
        for (VehicleEntity load : inside) {
            VehicleState there = placeOf(me, load).inside();
            Vec3 out = HullShape.clear(load.spec(), there, feet, radius - Hold.SQUEEZE, height);
            if (out.lengthSq() == 0) {
                continue;
            }
            Vec3 to = feet.add(out);
            boolean walled = Math.abs(to.x()) > aisle.maxX() - radius + Hold.SQUEEZE || to.y() < aisle.minY() - 0.01;
            // There is no way through between it and the wall
            feet = walled && !HullShape.touches(load.spec(), there, before, radius - Hold.SQUEEZE, height) ? before : to;
        }
        return feet;
    }

    /** Whether somebody stands on top of one of them. */
    boolean holdsUp(Vec3 feet, double radius) {
        return inside.stream().anyMatch(load -> HullShape.clear(load.spec(), placeOf(me, load).inside(), feet.add(0, -0.05, 0), radius - Hold.SQUEEZE, 1).y() > 0.001);
    }

    /** Where in here somebody gets down from {@code load}. */
    Vec3 beside(VehicleEntity load, double radius) {
        refresh();
        int from = inside.indexOf(load);
        return from < 0 ? load.hold.place().at() : Hold.beside(me.spec(), inside.stream().map(VehicleEntity::spec).toList(),
                inside.stream().map(v -> placeOf(me, v)).toList(), from, radius);
    }

    /** It has come down, and everything in it with it. */
    void ruin(ServerLevel level) {
        for (VehicleEntity load : List.copyOf(inside)) {
            if (load.hold.isTied()) {
                load.hold.untie();
                load.destroy(level);
            }
        }
    }

    void letGo() {
        inside.stream().filter(load -> load.hold.isTied()).forEach(load -> load.hold.untie());
    }

    // --- Driving in ----------------------------------------------------------------------------

    private static List<VehicleEntity> carriers(Level level, VehicleSpec load, AABB near) {
        return level.getEntitiesOfClass(VehicleEntity.class, near.inflate(1), other -> !other.isRemoved() && !other.damage().isWreck() && Hold.fits(other.spec(), load));
    }

    private static boolean isOpenTo(VehicleEntity carrier, VehicleSpec load, VehicleState state) {
        Hold.Place place = Hold.Place.of(carrier.state(), state);
        return carrier.isRampDown() ? Hold.isLinedUp(carrier.spec(), load, place) : Hold.isIn(carrier.spec(), load, place);
    }

    /** Whether two vehicles do not feel each other, because one of them is in the other or on its way in. */
    static boolean areOneInTheOther(VehicleEntity a, VehicleEntity b) {
        return isWithin(a, b) || isWithin(b, a);
    }

    private static boolean isWithin(VehicleEntity carrier, VehicleEntity load) {
        return load.hold.carrier() == carrier || (Hold.fits(carrier.spec(), load.spec()) && (isOpenTo(carrier, load.spec(), load.state())
                || (carrier.damage().isWreck() && Hold.isLinedUp(carrier.spec(), load.spec(), Hold.Place.of(carrier.state(), load.state())))));
    }

    /** The floors and ramps around a vehicle, as ground to drive on. */
    static Ground withFloors(Level level, VehicleSpec spec, VehicleState state, Box hull, Ground ground) {
        if (spec.flies()) {
            return ground;
        }
        List<Box> floors = new ArrayList<>();
        for (VehicleEntity carrier : carriers(level, spec, new AABB(hull.minX(), hull.minY(), hull.minZ(), hull.maxX(), hull.maxY(), hull.maxZ()))) {
            if (carrier.isRampDown() || isOpenTo(carrier, spec, state)) {
                floors.addAll(Hold.floor(carrier.spec().ramp().orElseThrow(), carrier.state(), state.position(),
                        Math.max(hull.maxX() - hull.minX(), hull.maxZ() - hull.minZ()) / 2 + 1));
            }
        }
        if (floors.isEmpty()) {
            return ground;
        }
        List<Box> boxes = new ArrayList<>(ground.boxes());
        boolean[] open = Arrays.copyOf(ground.open(), boxes.size() + floors.size());
        Arrays.fill(open, boxes.size(), open.length, true);
        boxes.addAll(floors);
        return new Ground(boxes, open, ground.grip(), ground.water(), ground.surface());
    }

    /** Off the walls and into line. */
    void guide(VehicleBody body) {
        for (VehicleEntity carrier : carriers(me.level(), me.spec(), me.getBoundingBox())) {
            if (isOpenTo(carrier, me.spec(), body.state())) {
                VehicleState led = Hold.guide(carrier.spec(), me.spec(), carrier.state(), body.state());
                if (!led.equals(body.state())) {
                    body.set(led);
                }
            }
        }
    }

    // --- Reaching for one ----------------------------------------------------------------------

    /** How far from somebody's eyes this vehicle is along their look, or infinity. */
    static double struck(VehicleEntity vehicle, Entity who, double wider) {
        Vec3 eyes = vehicle.state().toLocal(Conv.core(who.getEyePosition()));
        Vec3 way = vehicle.state().rotation().inverse().rotate(Conv.core(who.getLookAngle()));
        double nearest = vehicle.spec().ramp().map(r -> r.struck(eyes, way, vehicle.isRampDown())).orElse(Double.POSITIVE_INFINITY);
        List<Box> all = new ArrayList<>(vehicle.spec().hull());
        vehicle.spec().parts().forEach(part -> all.add(part.box()));
        for (Box b : all) {
            Box wide = new Box(b.minX() - wider, b.minY() - wider, b.minZ() - wider, b.maxX() + wider, b.maxY() + wider, b.maxZ() + wider);
            nearest = Math.min(nearest, wide.contains(eyes) ? 0 : wide.enteredAt(eyes, way));
        }
        return nearest;
    }

    /** The vehicle that somebody means who points at this one: something in its hold, or under its wing. Null if it is this one. */
    @Nullable
    VehicleEntity meant(Player player, double farthest, double mine) {
        VehicleEntity best = null;
        double least = Math.min(mine, farthest);
        for (VehicleEntity other : me.level().getEntitiesOfClass(VehicleEntity.class, player.getBoundingBox().inflate(farthest), v -> v != me && !v.isRemoved())) {
            double at = struck(other, player, 0);
            if (at > 0 && at < least) { // not what they are inside of
                least = at;
                best = other;
            }
        }
        return best;
    }
}
