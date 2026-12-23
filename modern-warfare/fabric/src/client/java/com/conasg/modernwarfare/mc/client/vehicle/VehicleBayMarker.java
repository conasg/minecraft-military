package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlockEntity;
import com.conasg.modernwarfare.mc.vehicle.VehiclePayloads;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Marking out a build zone by clicking two corners of the ground, from as far away as you can see it. */
public final class VehicleBayMarker {

    private static final double SIGHT = 48.0;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF4030;

    @Nullable
    private static BlockPos bay;
    @Nullable
    private static BlockPos first;

    private VehicleBayMarker() {
    }

    public static void start(BlockPos controller) {
        bay = controller.immutable();
        first = null;
    }

    public static boolean active() {
        return bay != null;
    }

    public static void stop() {
        bay = null;
        first = null;
    }

    /** The right mouse button, while marking. */
    public static void click() {
        BlockPos at = aimed(Minecraft.getInstance());
        if (at == null || bay == null) {
            return;
        }
        if (first == null) {
            first = at;
        } else {
            ClientPlayNetworking.send(new VehiclePayloads.MarkZone(bay, first, at, facing(Minecraft.getInstance())));
            stop();
        }
    }

    public static void tick(Minecraft mc) {
        if (bay == null) {
            return;
        }
        if (mc.player == null || mc.level == null || !(mc.level.getBlockEntity(bay) instanceof VehicleBayBlockEntity)
                || mc.player.distanceToSqr(Vec3.atCenterOf(bay))
                > VehiclePayloads.MARKING_REACH * VehiclePayloads.MARKING_REACH) {
            stop();
            return;
        }
        BuildZone zone = aimedZone(mc);
        mc.player.sendOverlayMessage(zone == null
                ? Component.translatable("message.modern_warfare.vehicle_bay.first_corner")
                : Component.translatable("message.modern_warfare.vehicle_bay.second_corner", zone.width(), zone.length()));
    }

    /** Vehicles will face the way the player looks while marking, in quarter turns from south. */
    private static int facing(Minecraft mc) {
        return mc.player == null ? 0 : mc.player.getDirection().get2DDataValue();
    }

    /** The block looked at, water included, so that zones can lie on it. */
    @Nullable
    private static BlockPos aimed(Minecraft mc) {
        return mc.player != null && mc.player.pick(SIGHT, 1.0f, true) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos().immutable() : null;
    }

    /** From the first corner to wherever the player is looking now. */
    @Nullable
    private static BuildZone aimedZone(Minecraft mc) {
        BlockPos to = aimed(mc);
        return first == null || to == null ? null : BuildZone.between(first.getX(), first.getY(), first.getZ(),
                to.getX(), to.getY(), to.getZ());
    }

    public static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        BlockPos at = bay == null ? null : aimed(mc);
        if (at == null) {
            return;
        }
        BuildZone zone = aimedZone(mc);
        if (zone == null) {
            zone = BuildZone.between(at.getX(), at.getY(), at.getZ(), at.getX(), at.getY(), at.getZ());
        }
        Vec3 eyes = mc.gameRenderer.mainCamera().position();
        boolean usable = zone.isUsableFrom(Conv.core(Vec3.atCenterOf(bay)));
        outline(new PoseStack(), ctx.submitNodeCollector(), zone, eyes, usable ? AMBER : RED);
        if (first != null && mc.level != null && mc.level.getBlockEntity(bay) instanceof VehicleBayBlockEntity controller) {
            VehicleSpec vehicle = controller.job().blueprint().vehicle();
            int turns = zone.turnsToFit(vehicle, facing(mc));
            VehicleBayRenderer.submitSpace(new PoseStack(), ctx.submitNodeCollector(), zone, vehicle, turns, eyes,
                    usable && zone.fits(vehicle, turns));
        }
    }

    /** A border on the ground with a short post at each corner. {@code origin} is where the pose stack stands. */
    static void outline(PoseStack poseStack, SubmitNodeCollector collector, BuildZone zone, Vec3 origin, int colour) {
        double y = zone.floor() + 0.04;
        Vec3[] corners = {new Vec3(zone.minX(), y, zone.minZ()), new Vec3(zone.maxX(), y, zone.minZ()),
                new Vec3(zone.maxX(), y, zone.maxZ()), new Vec3(zone.minX(), y, zone.maxZ())};
        collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, lines) -> {
            for (int i = 0; i < 4; i++) {
                line(pose, lines, corners[i], corners[(i + 1) % 4], origin, colour);
                line(pose, lines, corners[i], corners[i].add(0, 1, 0), origin, colour);
            }
        });
    }

    static void line(PoseStack.Pose pose, VertexConsumer lines, Vec3 from, Vec3 to, Vec3 origin, int colour) {
        Vec3 way = to.subtract(from).normalize();
        for (Vec3 end : new Vec3[] {from.subtract(origin), to.subtract(origin)}) {
            lines.addVertex(pose, (float) end.x, (float) end.y, (float) end.z).setColor(colour)
                    .setNormal(pose, (float) way.x, (float) way.y, (float) way.z).setLineWidth(3.0f);
        }
    }
}
