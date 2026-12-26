package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.Canopy;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Canopies and ejection seats. They are drawn as part of the world and not of the player, so that whoever hangs under one sees
 * it when they look up. A seat that has let go of its pilot falls by itself, in each game alone, as nothing depends on it.
 */
final class ParachuteRenderer {

    private static final int BURNS = 9;
    private static final int CLEARS = 3;
    private static final int LIES = 400;
    private static final double SEEN_FROM = 400;

    /** A seat nobody sits on any more. */
    private static final class Empty {
        private Vec3 before;
        private Vec3 at;
        private Vec3 speed;
        private final float yaw;
        private float tumble;
        private float tumbleBefore;
        private int age;
        private boolean down;

        Empty(Vec3 at, Vec3 speed, float yaw) {
            this.at = at;
            before = at;
            this.speed = speed;
            this.yaw = yaw;
        }

        void tick(ClientLevel level) {
            age++;
            before = at;
            tumbleBefore = tumble;
            if (down) {
                return;
            }
            speed = speed.multiply(0.97, 0.98, 0.97).add(0, -0.08, 0);
            tumble += 11;
            Vec3 next = at.add(speed);
            BlockPos below = BlockPos.containing(next);
            if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
                down = true;
                next = new Vec3(next.x, below.getY() + 1.1, next.z);
                tumble = tumbleBefore = Math.round(tumble / 360) * 360 + 90; // on its back
            }
            at = next;
        }
    }

    @Nullable
    private static ObjEntityMesh canopy;
    @Nullable
    private static ObjEntityMesh seat;
    private static final RenderType PAINT = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/parachute.png"));
    private static final Map<UUID, Boolean> SEATED = new HashMap<>();
    private static final List<Empty> EMPTY = new ArrayList<>();

    private ParachuteRenderer() {
    }

    static void clear() {
        SEATED.clear();
        EMPTY.clear();
    }

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.isPaused()) {
            return;
        }
        for (AbstractClientPlayer player : level.players()) {
            Parachutes.Ride ride = Parachutes.of(player);
            boolean seated = ride != null && ride.seat();
            boolean was = Boolean.TRUE.equals(SEATED.put(player.getUUID(), seated));
            Vec3 speed = player.position().subtract(player.xo, player.yo, player.zo);
            if (seated && ride.age(player, 0) < BURNS) {
                for (int i = 0; i < 5; i++) {
                    double back = i / 5.0;
                    level.addParticle(ParticleTypes.FLAME, true, true, player.getX() - speed.x * back, player.getY() - speed.y * back, player.getZ() - speed.z * back, 0, -0.25, 0);
                    level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, true, player.getX() - speed.x * back, player.getY() - 0.4 - speed.y * back, player.getZ() - speed.z * back,
                            (level.getRandom().nextDouble() - 0.5) * 0.05, -0.05, (level.getRandom().nextDouble() - 0.5) * 0.05);
                }
            }
            if (was && !seated && ride != null) {
                EMPTY.add(new Empty(player.position(), speed, player.yBodyRot));
            }
        }
        for (Iterator<Empty> each = EMPTY.iterator(); each.hasNext(); ) {
            Empty one = each.next();
            one.tick(level);
            if (one.age > LIES) {
                each.remove();
            }
        }
    }

    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) {
            return;
        }
        ObjEntityMesh dome = canopy;
        ObjEntityMesh chair = seat;
        if (dome == null || chair == null) {
            dome = canopy = ObjEntityMesh.load(mc.getResourceManager(), ModernWarfare.id("models/entity/parachute.obj"));
            chair = seat = ObjEntityMesh.load(mc.getResourceManager(), ModernWarfare.id("models/entity/ejection_seat.obj"));
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        PoseStack pose = new PoseStack();
        for (AbstractClientPlayer player : level.players()) {
            Parachutes.Ride ride = Parachutes.of(player);
            Vec3 at = player.getPosition(partialTick);
            if (ride == null || player.isInvisible() || !at.closerThan(camera, SEEN_FROM)) {
                continue;
            }
            int light = LightCoordsUtil.getLightCoords(level, BlockPos.containing(at.add(0, 1, 0)));
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            if (ride.seat()) {
                if (player == mc.player && mc.options.getCameraType().isFirstPerson() && ride.age(player, partialTick) < CLEARS) {
                    pose.popPose();
                    continue; // the eye is still on its way up from the cockpit, and inside the seat
                }
                pose.rotate(Axis.YP.rotationDegrees(-Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot)));
                chair.submit(pose, ctx.submitNodeCollector(), PAINT, light);
            } else {
                double age = ride.age(player, partialTick);
                float open = (float) Canopy.open(age);
                Vec3 speed = player.position().subtract(player.xo, player.yo, player.zo);
                // It streams out behind them at first, and then swings above them
                float swing = (float) (2.5 * Math.sin(age * 0.09) * open);
                float across = (float) Math.clamp(speed.x * 28 * (1 - 0.6 * open), -60.0, 60.0);
                float along = (float) Math.clamp(-speed.z * 28 * (1 - 0.6 * open), -60.0, 60.0);
                pose.translate(0, 1.4, 0);
                pose.rotate(Axis.ZP.rotationDegrees(across + swing));
                pose.rotate(Axis.XP.rotationDegrees(along + swing * 0.6f));
                pose.translate(0, -1.4, 0);
                // A breath of air goes through it now and then
                float wide = 0.12f + 0.88f * open + 0.012f * (float) Math.sin(age * 0.23);
                pose.scale(wide, 0.75f + 0.25f * open, wide);
                dome.submit(pose, ctx.submitNodeCollector(), PAINT, light);
            }
            pose.popPose();
        }
        for (Empty one : EMPTY) {
            Vec3 at = one.before.lerp(one.at, partialTick);
            if (!at.closerThan(camera, SEEN_FROM)) {
                continue;
            }
            pose.pushPose();
            pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
            pose.rotate(Axis.YP.rotationDegrees(-one.yaw));
            pose.translate(0, 0.6, 0);
            pose.rotate(Axis.XP.rotationDegrees(-Mth.lerp(partialTick, one.tumbleBefore, one.tumble)));
            pose.translate(0, -0.6, 0);
            chair.submit(pose, ctx.submitNodeCollector(), PAINT, LightCoordsUtil.getLightCoords(level, BlockPos.containing(at.add(0, 1, 0))));
            pose.popPose();
        }
    }
}
