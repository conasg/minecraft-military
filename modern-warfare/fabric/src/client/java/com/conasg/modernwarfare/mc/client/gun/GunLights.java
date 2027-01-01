package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.mc.client.BallisticReentryRenderer;
import com.conasg.modernwarfare.mc.client.ShellEffects;
import com.conasg.modernwarfare.mc.client.vision.ClientVision;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.vehicle.Sightline;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The torches and lasers on people's guns. What a torch lights is drawn by
 * {@link com.conasg.modernwarfare.mc.client.vehicle.Headlights}; here is where it shines from, and the whole of a laser.
 */
public final class GunLights {

    /** How far a laser's dot can be made out, in blocks, and from how far away. */
    private static final double REACH = 120;
    private static final double SEEN_FROM = 160;
    /** Both sit a little behind the end of the barrel. */
    private static final double BEHIND = 0.30;

    private GunLights() {
    }

    /** Whether somebody's gun is drawn as its owner sees it. */
    private static boolean isOwn(Player player) {
        Minecraft mc = Minecraft.getInstance();
        return player == mc.player && mc.options.getCameraType().isFirstPerson() && GunHands.held() != null;
    }

    /** Where somebody's gun points. It leaves the line of their eyes while they run, reload or look it over. */
    public static Vec3 way(Player player, float partialTick) {
        Vec3 look = player.getViewVector(partialTick);
        if (!isOwn(player)) {
            return look;
        }
        double[] turned = GunView.turned(partialTick);
        Vec3 right = right(look);
        Vec3 up = right.cross(look);
        double a = Math.toRadians(turned[0]);
        double b = Math.toRadians(turned[1]);
        return look.scale(Math.cos(a) * Math.cos(b)).add(up.scale(Math.sin(a))).subtract(right.scale(Math.cos(a) * Math.sin(b)));
    }

    public static Vec3 up(Vec3 way) {
        return right(way).cross(way);
    }

    private static Vec3 right(Vec3 way) {
        Vec3 flat = way.cross(new Vec3(0, 1, 0));
        return flat.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : flat.normalize();
    }

    /** Where the light comes out, but never on the other side of a wall that the gun is held against. */
    public static Vec3 lamp(Player player, float partialTick) {
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 at = ShellEffects.barrelOf(player, partialTick).subtract(player.getViewVector(partialTick).scale(BEHIND));
        var wall = player.level().clip(new ClipContext(eye, at, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return wall.getType() == HitResult.Type.MISS ? at : eye.lerp(wall.getLocation(), 0.8);
    }

    /** The lasers of everybody near. */
    public static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || (ClientVision.active() != null && !ClientVision.amplifiesLight())) {
            return; // a thermal camera sees none of it
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        for (Player player : mc.level.players()) {
            if (GunItem.shines(player) == Attachment.LASER && player.position().closerThan(camera, SEEN_FROM)) {
                laser(ctx, player, camera, partialTick);
            }
        }
    }

    private static void laser(LevelRenderContext ctx, Player player, Vec3 camera, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = player.getEyePosition(partialTick);
        Vec3 way = way(player, partialTick);
        double far = Sightline.measure(player.level(), player, eye, way, REACH);
        Vec3 end = eye.add(way.scale(Math.min(far, REACH)));
        Vec3 start = lamp(player, partialTick);
        float day = mc.level == null ? 0 : 1 - Math.clamp(mc.level.getSkyDarken() / 11f, 0, 1);
        float shows = 0.34f - 0.22f * day;
        // Through their own scope it would only be a line across the marks
        if (!isOwn(player) || GunHands.atScope(partialTick) == 0) {
            ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.lightning(), (entry, vc) -> beam(vc, entry, start.subtract(camera), end.subtract(camera), shows));
        }
        if (far >= REACH) {
            return;
        }
        BallisticReentryRenderer.ensureTexturesRegistered();
        float away = (float) end.distanceTo(camera);
        // In front of what it falls on, or half of it would be inside. Through a scope it must not grow with all else
        Vec3 dot = end.subtract(way.scale(0.02)).add(camera.subtract(end).normalize().scale(Math.min(0.12, away * 0.05)));
        float size = 0.022f + 0.0021f * away / (float) (isOwn(player) ? GunHands.magnification() : 1);
        ctx.submitNodeCollector().submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
            BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, dot, size * 2.6f, 1, 0.06f, 0.04f, 0.45f);
            BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, dot, size, 1, 0.45f, 0.40f, 1);
        });
    }

    /** A thin strip that always faces the camera. It gets thinner with distance, but never thinner than a dot of the screen. */
    private static void beam(VertexConsumer vc, PoseStack.Pose pose, Vec3 start, Vec3 end, float shows) {
        Vec3 across = end.subtract(start).cross(start.add(end).scale(0.5));
        if (across.lengthSqr() < 1e-9) {
            return;
        }
        Vec3 side = across.normalize();
        int parts = 8;
        for (int i = 0; i < parts; i++) {
            Vec3 a = start.lerp(end, i / (double) parts);
            Vec3 b = start.lerp(end, (i + 1) / (double) parts);
            float fromA = shows * (1 - 0.6f * i / parts);
            float fromB = shows * (1 - 0.6f * (i + 1) / parts);
            corner(vc, pose, a, side, 1, fromA);
            corner(vc, pose, b, side, 1, fromB);
            corner(vc, pose, b, side, -1, fromB);
            corner(vc, pose, a, side, -1, fromA);
            corner(vc, pose, a, side, -1, fromA);
            corner(vc, pose, b, side, -1, fromB);
            corner(vc, pose, b, side, 1, fromB);
            corner(vc, pose, a, side, 1, fromA);
        }
    }

    private static void corner(VertexConsumer vc, PoseStack.Pose pose, Vec3 at, Vec3 side, int way, float alpha) {
        Vec3 p = at.add(side.scale(way * (0.0016 + 0.0009 * at.length())));
        vc.addVertex(pose, (float) p.x, (float) p.y, (float) p.z).setColor(1, 0.10f, 0.06f, alpha);
    }
}
