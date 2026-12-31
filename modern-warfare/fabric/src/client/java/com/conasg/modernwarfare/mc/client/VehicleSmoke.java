package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Smoke from a hurt engine, and the flames once a vehicle catches fire. */
final class VehicleSmoke {

    private static final double SEEN_FROM = FarSmoke.FADES_TO;
    /** Brighter than white, because the daylight and a shader pack both dim it. */
    private static final float WHITE = 1.5f;

    private VehicleSmoke() {
    }

    static void tick(ClientLevel level, Entity viewer) {
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof VehicleEntity vehicle && vehicle.distanceToSqr(viewer) < SEEN_FROM * SEEN_FROM) {
                if (vehicle.damage().isBurning()) {
                    burn(level, vehicle);
                } else if (!vehicle.damage().isWreck()) {
                    smoke(vehicle);
                    drip(level, vehicle);
                }
            }
        }
    }

    private static void smoke(VehicleEntity vehicle) {
        VehicleDamage.Smoke smoke = vehicle.damage().smoke();
        double often = switch (smoke) {
            case NONE -> 0;
            case WISPS -> 0.4;
            case WHITE, BLACK -> 0.85;
        };
        if (SmokePuffs.RNG.nextDouble() >= often) {
            return;
        }
        for (PartSpec part : vehicle.spec().parts()) {
            if (part.kind() != PartSpec.Kind.ENGINE) {
                continue;
            }
            com.conasg.modernwarfare.core.math.Vec3 at = on(part.box());
            float vary = SmokePuffs.RNG.nextFloat();
            switch (smoke) {
                case WISPS -> puff(vehicle, at, new Vec3(0, 1.3, 0), 0.45f, 0.16f, 0.75f, 2.0f + vary,
                        SmokePuffs.Look.grey(WHITE, 0.50f));
                case WHITE -> puff(vehicle, at, new Vec3(0, 1.9, 0), 0.32f, 0.22f, 1.5f, 3.2f + 1.5f * vary,
                        SmokePuffs.Look.grey(WHITE, 0.62f));
                default -> puff(vehicle, at, new Vec3(0, 2.1, 0), 0.28f, 0.24f, 1.9f, 4.5f + 2.0f * vary,
                        SmokePuffs.Look.grey(0.13f, 0.46f));
            }
        }
    }

    /** Diesel running out of a holed tank. */
    private static void drip(ClientLevel level, VehicleEntity vehicle) {
        if (!vehicle.damage().isLeaking()) {
            return;
        }
        for (PartSpec part : vehicle.spec().parts()) {
            if (part.kind() == PartSpec.Kind.FUEL_TANK) {
                com.conasg.modernwarfare.core.math.Vec3 at = within(part.box(), 0.6);
                Vec3 world = world(vehicle, new com.conasg.modernwarfare.core.math.Vec3(at.x(), part.box().minY(), at.z()));
                level.addParticle(ParticleTypes.FALLING_HONEY, world.x, world.y, world.z, 0, 0, 0);
            }
        }
    }

    private static void burn(ClientLevel level, VehicleEntity vehicle) {
        Box hull = vehicle.spec().bounds();
        boolean everywhere = vehicle.damage().isWreck();
        for (int i = 0; i < (everywhere ? 5 : 3); i++) {
            com.conasg.modernwarfare.core.math.Vec3 at = everywhere ? within(hull, 0.75) : fireSpot(vehicle);
            puff(vehicle, at, new Vec3(0, 2.6, 0), 1.1f, 0.34f, 0.55f, 0.55f,
                    new SmokePuffs.Look(0.9f, 0.42f, 0.10f, 0.85f, 1.0f));
            if (i == 0) {
                puff(vehicle, at.add(0, 0.7, 0), new Vec3(0, 2.6, 0), 0.25f, 0.4f, 2.6f,
                        5.0f + SmokePuffs.RNG.nextFloat() * 3.0f, SmokePuffs.Look.grey(0.10f, 0.48f).hot(0.5f));
            }
            if (SmokePuffs.RNG.nextInt(3) > 0) {
                continue;
            }
            Vec3 world = world(vehicle, at);
            level.addParticle(ParticleTypes.FLAME, world.x, world.y, world.z,
                    SmokePuffs.RNG.nextGaussian() * 0.02, 0.05, SmokePuffs.RNG.nextGaussian() * 0.02);
        }
        if (vehicle.tickCount % 24 == 0) {
            level.playLocalSound(vehicle.getX(), vehicle.getY() + 1, vehicle.getZ(), SoundEvents.FIRE_AMBIENT,
                    SoundSource.NEUTRAL, 1.6f, 0.6f + SmokePuffs.RNG.nextFloat() * 0.3f, false);
        }
    }

    /** Before the whole thing goes, the fire is at the tank and under the bonnet. */
    private static com.conasg.modernwarfare.core.math.Vec3 fireSpot(VehicleEntity vehicle) {
        var parts = vehicle.spec().parts().stream()
                .filter(p -> p.kind() == PartSpec.Kind.FUEL_TANK || p.kind() == PartSpec.Kind.ENGINE).toList();
        return parts.isEmpty() ? within(vehicle.spec().bounds(), 0.6)
                : on(parts.get(SmokePuffs.RNG.nextInt(parts.size())).box());
    }

    private static com.conasg.modernwarfare.core.math.Vec3 on(Box box) {
        com.conasg.modernwarfare.core.math.Vec3 at = within(box, 0.8);
        return new com.conasg.modernwarfare.core.math.Vec3(at.x(), box.maxY(), at.z());
    }

    private static com.conasg.modernwarfare.core.math.Vec3 within(Box box, double share) {
        com.conasg.modernwarfare.core.math.Vec3 m = box.middle();
        return new com.conasg.modernwarfare.core.math.Vec3(
                m.x() + (SmokePuffs.RNG.nextDouble() - 0.5) * (box.maxX() - box.minX()) * share,
                m.y() + (SmokePuffs.RNG.nextDouble() - 0.3) * (box.maxY() - box.minY()) * share * 0.7,
                m.z() + (SmokePuffs.RNG.nextDouble() - 0.5) * (box.maxZ() - box.minZ()) * share);
    }

    private static Vec3 world(VehicleEntity vehicle, com.conasg.modernwarfare.core.math.Vec3 local) {
        return Conv.mc(vehicle.state().toWorld(local));
    }

    private static void puff(VehicleEntity vehicle, com.conasg.modernwarfare.core.math.Vec3 local, Vec3 rise,
                             float drag, float from, float to, float life, SmokePuffs.Look look) {
        SmokePuffs.add(world(vehicle, local),
                Conv.mc(vehicle.state().velocity()).scale(0.35).add(rise).add(SmokePuffs.jitter(0.3)),
                drag, from, to, life, look, 0f, 0);
    }
}
