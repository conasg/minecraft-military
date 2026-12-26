package com.conasg.modernwarfare.mc.radar;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * The kinds of contact the air-defence radar can be told to lock onto. Each is an exact entity test;
 * a radar stores a bitmask of the enabled ones (see {@link RadarBlockEntity}). Enabling a category
 * means the radar tracks it <i>and</i> the battery will engage it — there's no IFF yet, so the
 * switches are the only filter. (Create-aircraft detection is a deliberate later addition.)
 */
public enum TargetCategory {

    /** Inbound cruise missiles (not your own interceptors). On by default. */
    MISSILE(true) {
        @Override
        public boolean matches(Entity e) {
            return e instanceof CruiseMissileEntity missile && !missile.isInterceptor();
        }
    },

    /**
     * Genuinely-airborne hostiles — phantoms, ghasts, vexes, … On by default. Requires real altitude
     * above the surface below it (not just "off the ground"), so a ground mob mid-jump or knocked into
     * the air doesn't get engaged — only things actually flying.
     */
    HOSTILE_FLYER(true) {
        @Override
        public boolean matches(Entity e) {
            return e instanceof Enemy && !e.onGround() && genuinelyAirborne(e);
        }
    },

    /** Players gliding on an elytra. Off by default (carry a matching IFF card to glide safely). */
    GLIDING_PLAYER(false) {
        @Override
        public boolean matches(Entity e) {
            return e instanceof Player player && player.isFallFlying();
        }
    },

    /**
     * Our own helicopters, and configured aircraft: any entity whose type id matches the {@code trackedAircraftTypes}
     * config patterns — Create (Aeronautics) contraptions, airplane mods, modded flying mobs.
     * Same genuine-altitude gate as flyers, so ground contraptions (trains, carts, parked
     * machines) are ignored; only things actually in the air read as aircraft.
     */
    AIRCRAFT(true) {
        @Override
        public boolean matches(Entity e) {
            return (e instanceof VehicleEntity vehicle ? vehicle.isWorthShootingDown() : AircraftTypes.matches(e)) && genuinelyAirborne(e);
        }
    },

    /**
     * FPV drones with their motors running. Small, low and slow: the radar gather gives them a
     * low signature ({@code DroneEntity.DRONE_SIGNATURE}), so they're only seen well inside
     * nominal range — slipping a quad under the radar picket is the whole modern problem.
     */
    DRONE(true) {
        @Override
        public boolean matches(Entity e) {
            return e instanceof DroneEntity drone && drone.isFlying();
        }
    };

    /** Vertical clearance below an entity for it to count as flying rather than jumping/parked. */
    private static final double AIRBORNE_CLEARANCE = 4.0;

    /**
     * "Actually in the air": clearly above the column's surface, OR — when the heightmap top is
     * above the entity (it's under a roof, bridge, or cave ceiling) — with no solid ground within
     * the clearance distance below its feet.
     */
    private static boolean genuinelyAirborne(Entity e) {
        double surface = e.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                e.getBlockX(), e.getBlockZ());
        if (e.getY() - surface > AIRBORNE_CLEARANCE) {
            return true;
        }
        var below = e.level().clip(new net.minecraft.world.level.ClipContext(
                e.position(), e.position().add(0, -AIRBORNE_CLEARANCE, 0),
                net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, e));
        return below.getType() == net.minecraft.world.phys.HitResult.Type.MISS;
    }

    private final boolean defaultOn;

    TargetCategory(boolean defaultOn) {
        this.defaultOn = defaultOn;
    }

    public String translationKey() {
        return "category.modern_warfare.target." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public abstract boolean matches(Entity e);

    /** Whether something flies that a plane could shoot at: anything these know, except somebody gliding. */
    public static boolean fliesFree(Entity e) {
        for (TargetCategory category : values()) {
            if (category != GLIDING_PLAYER && category.matches(e)) {
                return true;
            }
        }
        return false;
    }

    public int bit() {
        return 1 << ordinal();
    }

    /** The bitmask a freshly-placed radar starts with. */
    public static int defaultMask() {
        int mask = 0;
        for (TargetCategory c : values()) {
            if (c.defaultOn) {
                mask |= c.bit();
            }
        }
        return mask;
    }

    /** Strip unknown bits supplied by configuration or a client payload. */
    public static int sanitizeMask(int mask) {
        int known = 0;
        for (TargetCategory category : values()) {
            known |= category.bit();
        }
        return mask & known;
    }

    /** True if {@code e} matches any category enabled in {@code mask}. */
    public static boolean anyMatch(int mask, Entity e) {
        for (TargetCategory c : values()) {
            if ((mask & c.bit()) != 0 && c.matches(e)) {
                return true;
            }
        }
        return false;
    }
}
