package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Footwork;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Somebody on their feet in a vehicle, or on its ramp. What counts is where they are inside it. Where that is in the world
 * follows from the vehicle, in every game and on the server, so nobody ever sees them beside or behind it. The player's own
 * game works it out and tells the others.
 */
public final class OnFoot {

    /** A player, who may have such a place. */
    public interface Holder {
        @Nullable
        OnFoot modernWarfare$onFoot();

        void modernWarfare$setOnFoot(@Nullable OnFoot place);
    }

    /** How long one lasts without news, in ticks: in the player's own game, and in all others. */
    private static final int OWN = 2;
    private static final int HEARD = 40;

    private final VehicleEntity vehicle;
    private final Footwork work = new Footwork();
    private final boolean own;
    private Vec3 before;
    private Vec3 now;
    private Vec3 leantBefore = Vec3.ZERO;
    private Vec3 leant = Vec3.ZERO;
    private Vec3 told;
    private Vec3 toldLeant = Vec3.ZERO;
    /** Which way they look, in degrees to the right of the vehicle's nose. */
    private float turned;
    private boolean inside;
    private int renewed;
    /** Where this put them in the world. Whatever has moved them since were their own steps. */
    private net.minecraft.world.phys.Vec3 put;

    OnFoot(VehicleEntity vehicle, Vec3 feet, boolean own) {
        this.vehicle = vehicle;
        this.own = own;
        this.before = feet;
        this.now = feet;
        this.told = feet;
        this.put = Conv.mc(vehicle.state().toWorld(feet));
        this.renewed = vehicle.tickCount;
    }

    /** The place of somebody, or null if they are not on their feet in a vehicle. */
    @Nullable
    public static OnFoot of(@Nullable Entity who) {
        if (!(who instanceof Holder holder)) {
            return null;
        }
        OnFoot place = holder.modernWarfare$onFoot();
        if (place == null) {
            return null;
        }
        if (who.isPassenger() || who.isSpectator() || !who.isAlive() || place.vehicle.isRemoved() || place.vehicle.level() != who.level()
                || place.vehicle.tickCount - place.renewed > (place.own ? OWN : HEARD)) {
            holder.modernWarfare$setOnFoot(null);
            return null;
        }
        return place;
    }

    static void set(Player who, @Nullable OnFoot place) {
        ((Holder) who).modernWarfare$setOnFoot(place);
    }

    public VehicleEntity vehicle() {
        return vehicle;
    }

    /** Whether it comes from the player's own game, elsewhere. */
    boolean isHeard() {
        return !own;
    }

    public boolean isInside() {
        return inside;
    }

    Footwork work() {
        return work;
    }

    /** In the vehicle's space, with what steps they have taken since the last tick. Null if something else has moved them. */
    @Nullable
    Vec3 stepped(Player who, VehicleState then, double farthest) {
        net.minecraft.world.phys.Vec3 steps = who.position().subtract(put);
        if (steps.length() > farthest) {
            return null;
        }
        // They walk over the floor, however it is tilted
        return now.add(VehicleState.facing(then.yawDegrees()).inverse().rotate(Conv.core(steps)));
    }

    /** Their own game has worked out where they are now. */
    void moved(Vec3 feet, boolean isInside, float yaw, net.minecraft.world.phys.Vec3 world, double swaying) {
        before = now;
        now = feet;
        inside = isInside;
        leantBefore = leant;
        leant = work.leaning().scale(swaying);
        turned = yaw;
        put = world;
        renewed = vehicle.tickCount;
    }

    /** News of somebody else. */
    void hear(Vec3 feet, Vec3 leaning, float yaw, boolean isInside) {
        told = feet;
        toldLeant = leaning;
        turned = yaw;
        inside = isInside;
        renewed = vehicle.tickCount;
    }

    /** Goes most of the way to where they were last heard of, so that late news does not show. */
    void follow(double share) {
        before = now;
        now = now.add(told.sub(now).scale(share));
        leantBefore = leant;
        leant = leant.add(toldLeant.sub(leant).scale(share));
    }

    public Vec3 feet() {
        return now;
    }

    public Vec3 leaning() {
        return leant;
    }

    public float turned() {
        return turned;
    }

    /** Which way they look in the world. */
    float yaw() {
        return (float) vehicle.state().yawDegrees() + turned;
    }

    /** How far they went over the floor in the last tick. */
    public float steps() {
        return (float) now.sub(before).horizontalLength();
    }

    public Vec3 feet(float partialTick) {
        return before.add(now.sub(before).scale(partialTick));
    }

    /** From somebody standing straight up in the vehicle's space to how they stand in the world. */
    public Quat stance(float partialTick) {
        Vec3 lean = leantBefore.add(leant.sub(leantBefore).scale(partialTick));
        double out = Math.min(0.9, lean.horizontalLength());
        Quat body = out < 1e-6 ? Quat.IDENTITY : Quat.aroundAxis(new Vec3(lean.z() / out, 0, -lean.x() / out), Math.asin(out));
        return vehicle.state(partialTick).rotation().times(body);
    }

    public Vec3 position(float partialTick) {
        return vehicle.state(partialTick).toWorld(feet(partialTick));
    }

    /** Where their eyes are. That is above their feet as the floor sees it, and so always inside. */
    public Vec3 eye(float partialTick, double height) {
        return position(partialTick).add(stance(partialTick).rotate(new Vec3(0, height, 0)));
    }

    /** How fast the vehicle around somebody carries them along, in blocks per second. */
    static net.minecraft.world.phys.Vec3 carried(Entity who) {
        OnFoot place = of(who);
        return place == null ? net.minecraft.world.phys.Vec3.ZERO : Conv.mc(place.vehicle.state().velocity());
    }

    /** Tilts a way in the world, as somebody standing upright would see it, with whoever sees it. As it is if they are not in a vehicle. */
    public static net.minecraft.world.phys.Vec3 tilt(Entity who, net.minecraft.world.phys.Vec3 way) {
        OnFoot place = of(who);
        return place == null ? way : Conv.mc(place.stance(1).rotate(VehicleState.facing(place.vehicle.state().yawDegrees()).inverse().rotate(Conv.core(way))));
    }

    /** Which way they look in the world, tilted as they are. {@code yaw} is what the game has for them. */
    public Vec3 look(float yaw, float pitch, float partialTick) {
        return stance(partialTick).rotate(Conv.core(Entity.calculateViewVector(pitch, yaw - (float) vehicle.state().yawDegrees())));
    }
}
