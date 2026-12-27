package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.BoatSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/** What a boat does to the water: the spray it throws aside, and the foam it leaves behind. */
final class BoatEffects {

    private static final double SEEN_FROM = 320;
    private static final Identifier FOAM = ModernWarfare.id("textures/entity/foam.png");
    /** How long the foam lies on the water, in ticks. */
    private static final int LASTS = 150;
    /** Slower than this it leaves none, in blocks per second. */
    private static final double STIRS = 1.5;
    private static final double SPRAYS = 5;
    /** Where the bow cuts the water, as x and z, once it skims. */
    private static final double CUTS_X = 0.95;
    private static final double CUTS_Z = 1.3;
    /** A knock from below this hard, in blocks per second within a tick, throws water up. */
    private static final double SLAMS = 0.9;
    private static final float FOAM_LENGTH = 3.0f;
    /** Foam thins by falling apart, not by fading: see-through foam would leave a hole in the water. So many steps of that. */
    private static final int STEPS = 8;
    private static final Identifier SPRAY = ModernWarfare.id("textures/entity/spray.png");
    private static final int KINDS = 4;
    private static final int MOST_DROPS = 1500;
    private static final double FALLS = 11;
    private static final double SLOWS = 1.4;
    private static final int WHITE = 0xFFF4F8F9;

    /** A clump of drops in the air. */
    private static final class Drops {
        Vec3 at;
        Vec3 velocity;
        double age;
        final double life;
        final float size;
        final double water;
        final int kind = SmokePuffs.RNG.nextInt(KINDS);

        Drops(Vec3 at, Vec3 velocity, double life, double size, double water) {
            this.at = at;
            this.velocity = velocity;
            this.life = life;
            this.size = (float) size;
            this.water = water;
        }

        /** Returns whether it has fallen back or blown away. */
        boolean tick() {
            age += 0.05;
            velocity = velocity.scale(1 - SLOWS * 0.05).add(0, -FALLS * 0.05, 0);
            at = at.add(velocity.scale(0.05));
            return age >= life || at.y < water - 0.1;
        }
    }

    private static final List<Drops> SPRAYING = new ArrayList<>();

    /** Where the stern was: how high the water, which way is left, how fast it went, and how far the foam has run. */
    private record Mark(Vec3 at, Vec3 left, float speed, float run) {
    }

    private static final class Wake {
        final Deque<Mark> marks = new ArrayDeque<>();
        double rising;
        int quiet;
    }

    private static final Map<VehicleEntity, Wake> WAKES = new WeakHashMap<>();

    private BoatEffects() {
    }

    static void tick(ClientLevel level, Entity viewer) {
        WAKES.keySet().removeIf(boat -> boat.isRemoved() || boat.level() != level);
        SPRAYING.removeIf(Drops::tick);
        if (WAKES.isEmpty()) {
            SPRAYING.clear();
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof VehicleEntity boat && boat.spec().boat().isPresent() && boat.distanceToSqr(viewer) < SEEN_FROM * SEEN_FROM) {
                stir(level, boat, WAKES.computeIfAbsent(boat, b -> new Wake()));
            }
        }
    }

    /** The surface of the water here, or not a number if there is none. */
    private static double surface(ClientLevel level, Vec3 at) {
        for (int up = 1; up >= -1; up--) {
            BlockPos pos = BlockPos.containing(at.x, at.y + up, at.z);
            FluidState fluid = level.getFluidState(pos);
            if (fluid.is(FluidTags.WATER)) {
                return pos.getY() + fluid.getHeight(level, pos);
            }
        }
        return Double.NaN;
    }

    private static void stir(ClientLevel level, VehicleEntity boat, Wake wake) {
        BoatSpec spec = boat.spec().boat().orElseThrow();
        var now = boat.state();
        Vec3 stern = Conv.mc(now.toWorld(new com.conasg.modernwarfare.core.math.Vec3(0, spec.draught(), spec.stern())));
        double water = surface(level, stern);
        double speed = now.velocity().horizontalLength();
        Vec3 ahead = Conv.mc(now.forward().horizontalUnit());
        Vec3 left = new Vec3(ahead.z, 0, -ahead.x);
        boolean stirs = !Double.isNaN(water) && speed > STIRS && !boat.damage().isWreck();
        Mark last = wake.marks.peekFirst();
        Vec3 at = new Vec3(stern.x, water, stern.z);
        float run = last == null || !stirs ? 0 : last.run + (float) at.distanceTo(last.at);
        wake.marks.addFirst(new Mark(stirs ? at : stern, left, stirs ? (float) speed : 0, run));
        while (wake.marks.size() > LASTS) {
            wake.marks.removeLast();
        }
        double jolt = now.velocity().y() - wake.rising;
        wake.rising = now.velocity().y();
        wake.quiet = Math.max(0, wake.quiet - 1);
        if (!stirs) {
            return;
        }
        Vec3 velocity = Conv.mc(now.velocity());
        double hard = Math.clamp((speed - SPRAYS) / 12, 0.0, 1.0);
        boolean slams = jolt > SLAMS && wake.quiet == 0;
        if (slams) {
            wake.quiet = 6;
            level.playLocalSound(boat.getX(), boat.getY(), boat.getZ(), SoundEvents.PLAYER_SPLASH, SoundSource.NEUTRAL, (float) Math.min(0.8, 0.25 + jolt * 0.2), 0.6f, false);
        }
        double turning = now.spin().y();
        for (int side = 1; side >= -1; side -= 2) {
            // The side it leans to digs in and throws more
            double much = Math.max(0, hard * (1 + side * turning * 1.4)) * 9 + (slams ? 16 : 0);
            Vec3 out = left.scale(side);
            for (double rest = much; rest > SmokePuffs.RNG.nextDouble(); rest--) {
                Vec3 cut = Conv.mc(now.toWorld(new com.conasg.modernwarfare.core.math.Vec3(side * CUTS_X, spec.draught(), CUTS_Z - hard * 1.2 - SmokePuffs.RNG.nextDouble() * 1.5)));
                Vec3 from = new Vec3(cut.x, water, cut.z).subtract(velocity.scale(0.05 * SmokePuffs.RNG.nextDouble())).add(out.scale(0.15 * SmokePuffs.RNG.nextDouble()));
                double throwing = 1.8 + 3.2 * hard * SmokePuffs.RNG.nextDouble();
                Vec3 flies = out.scale(throwing).add(velocity.scale(0.5)).add(0, 1.0 + 2.4 * hard * SmokePuffs.RNG.nextDouble() + (slams ? 1 : 0), 0);
                spray(from, flies, 0.45 + 0.35 * SmokePuffs.RNG.nextDouble(), 0.30 + 0.35 * hard * SmokePuffs.RNG.nextDouble(), water);
            }
        }
        if (hard > 0.1 && SmokePuffs.RNG.nextDouble() < 0.4 + hard) {
            Vec3 boils = at.subtract(ahead.scale(0.9)).add(left.scale((SmokePuffs.RNG.nextDouble() - 0.5) * 0.9));
            spray(boils, velocity.scale(0.2).add(0, 1.6 + 1.4 * hard, 0), 0.5, 0.4 + 0.3 * hard, water);
        }
    }

    private static void spray(Vec3 from, Vec3 velocity, double life, double size, double water) {
        if (SPRAYING.size() < MOST_DROPS) {
            SPRAYING.add(new Drops(from, velocity, life, size, water));
        }
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        WAKES.forEach((boat, wake) -> {
            List<Mark> marks = new ArrayList<>(wake.marks);
            if (marks.size() < 2 || marks.stream().allMatch(m -> m.speed == 0)) {
                return;
            }
            // The newest is where the boat will be at the end of this tick
            Mark first = marks.getFirst();
            Mark second = marks.get(1);
            marks.set(0, new Mark(second.at.lerp(first.at, partialTick), first.left, first.speed, second.run + (first.run - second.run) * partialTick));
            int light = LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(first.at.add(0, 1, 0)));
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(FOAM), (pose, vc) -> {
                for (int i = 0; i + 1 < marks.size(); i++) {
                    Mark a = marks.get(i);
                    Mark b = marks.get(i + 1);
                    if (a.speed == 0 || b.speed == 0 || a.at.distanceToSqr(b.at) > 9) {
                        continue;
                    }
                    float ageA = i == 0 ? 0 : i - 1 + partialTick;
                    float ageB = i + partialTick;
                    for (int side = -1; side <= 1; side++) {
                        strip(vc, pose, camera, light, a, b, ageA, ageB, side);
                    }
                }
            });
        });
        if (!SPRAYING.isEmpty()) {
            Vector3f right = new Vector3f(1, 0, 0).rotate(mc.gameRenderer.mainCamera().rotation());
            Vector3f up = new Vector3f(0, 1, 0).rotate(mc.gameRenderer.mainCamera().rotation());
            int light = LightCoordsUtil.getLightCoords(mc.level, BlockPos.containing(SPRAYING.getFirst().at.add(0, 1, 0)));
            List<Drops> now = List.copyOf(SPRAYING);
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.entityCutout(SPRAY), (pose, vc) -> {
                for (Drops d : now) {
                    drops(vc, pose, d, d.at.add(d.velocity.scale(0.05 * (partialTick - 1))).subtract(camera), right, up, light);
                }
            });
        }
    }

    private static void drops(VertexConsumer vc, PoseStack.Pose pose, Drops d, Vec3 at, Vector3f right, Vector3f up, int light) {
        double old = d.age / d.life;
        float half = d.size * (0.35f + 0.65f * (float) Math.sqrt(old)) / 2;
        float u = Math.min(STEPS - 1, (int) (old * STEPS)) / (float) STEPS;
        float v = d.kind / (float) KINDS;
        for (int i = 0; i < 4; i++) {
            int x = i == 0 || i == 3 ? -1 : 1;
            int y = i < 2 ? -1 : 1;
            vc.addVertex(pose, (float) at.x + (right.x * x + up.x * y) * half, (float) at.y + (right.y * x + up.y * y) * half, (float) at.z + (right.z * x + up.z * y) * half)
                    .setColor(WHITE).setUv(u + (x + 1) / 2f / STEPS, v + (1 - y) / 2f / KINDS)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
        }
    }

    /** A piece of the boiling water behind the screws, or of one of the two waves that run out to the sides. */
    private static void strip(VertexConsumer vc, PoseStack.Pose pose, Vec3 camera, int light, Mark a, Mark b, float ageA, float ageB, int side) {
        float old = ageA / LASTS;
        float strong = Math.min(1, (a.speed - (float) STIRS) / 6) * (1 - old) * (side == 0 ? 1 : 0.85f - 0.5f * old);
        int step = Math.clamp((int) ((1 - strong) * STEPS), 0, STEPS);
        if (step == STEPS) {
            return;
        }
        corner(vc, pose, camera, light, a, ageA, side, 0, step);
        corner(vc, pose, camera, light, a, ageA, side, 1, step);
        corner(vc, pose, camera, light, b, ageB, side, 1, step);
        corner(vc, pose, camera, light, b, ageB, side, 0, step);
    }

    private static void corner(VertexConsumer vc, PoseStack.Pose pose, Vec3 camera, int light, Mark m, float age, int side, int edge, int step) {
        float seconds = age / 20;
        double wide = side == 0 ? 0.55 + 0.55 * Math.sqrt(seconds) : 0.22 + 0.20 * seconds;
        double off = side * (0.95 + Math.min(2.0, m.speed * 0.30) * Math.pow(seconds, 0.8));
        Vec3 at = m.at.add(m.left.scale(off + (edge == 0 ? -wide : wide))).subtract(camera);
        double lift = 0.015 + at.length() * 0.0009 + (side == 0 ? 0 : 0.004);
        vc.addVertex(pose, (float) at.x, (float) (at.y + lift), (float) at.z).setColor(WHITE).setUv((step + edge) / (float) STEPS, m.run / FOAM_LENGTH)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0, 1, 0);
    }
}
