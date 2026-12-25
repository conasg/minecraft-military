package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.vehicle.TowSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.TowMissileEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleTurret;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Draws a missile on its wire, and the wire. */
final class TowRenderer extends EntityRenderer<TowMissileEntity, TowRenderer.State> {

    private static final int PIECES = 24;
    /** The wire hangs this much, as a share of its length, until it has had time to fall further. */
    private static final double SAG = 0.012;
    private static final float ROLL = 14.0f;

    private final ObjEntityMesh mesh;
    private final RenderType paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/bradley.png"));

    TowRenderer(EntityRendererProvider.Context context) {
        super(context);
        mesh = ObjEntityMesh.load(context.getResourceManager(), ModernWarfare.id("models/entity/tow_missile.obj"));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(TowMissileEntity missile, State state, float partialTick) {
        super.extractRenderState(missile, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, missile.yRotO, missile.getYRot());
        state.pitch = Mth.lerp(partialTick, missile.xRotO, missile.getXRot());
        state.roll = (missile.tickCount + partialTick) * ROLL;
        state.reel = reel(missile, partialTick);
        Vec3 at = missile.getPosition(partialTick);
        state.wire = state.reel == null ? null : state.reel.subtract(at);
    }

    /** The launcher end of the wire. */
    @Nullable
    private static Vec3 reel(TowMissileEntity missile, float partialTick) {
        VehicleEntity vehicle = missile.launcher();
        VehicleTurret turret = vehicle == null ? null : vehicle.turret();
        TowSpec tow = turret == null ? null : turret.spec().tow().orElse(null);
        return tow == null ? null : Conv.mc(vehicle.state(partialTick).toWorld(tow.mouthAt(turret.spec(), 0,
                turret.turn(partialTick), turret.raise(partialTick))));
    }

    @Override
    protected boolean affectedByCulling(TowMissileEntity missile) {
        return false; // the wire reaches a long way from it
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
        poseStack.rotate(Axis.ZP.rotationDegrees(state.roll));
        mesh.submit(poseStack, collector, paint, state.lightCoords);
        poseStack.popPose();
        Vec3 wire = state.wire;
        Vec3 reel = state.reel;
        if (wire != null && reel != null) {
            Vec3 eye = camera.pos.subtract(reel.subtract(wire));
            int light = state.lightCoords;
            collector.submitCustomGeometry(poseStack, RenderTypes.leash(), (pose, vc) -> strand(vc, pose, wire, eye, light));
        }
        super.submit(state, poseStack, collector, camera);
    }

    /** From the missile, at the middle, to the reel, always turned to face the eye. */
    private static void strand(VertexConsumer vc, PoseStack.Pose pose, Vec3 wire, Vec3 eye, int light) {
        double sag = wire.length() * SAG;
        for (int i = 0; i <= PIECES; i++) {
            double t = (double) i / PIECES;
            // Short pieces near the launcher, where people stand
            double s = 1 - (1 - t) * (1 - t);
            Vec3 at = wire.scale(s).add(0, -4 * sag * s * (1 - s), 0);
            Vec3 to = at.subtract(eye);
            Vec3 across = to.cross(wire);
            double wide = Math.max(0.004, to.length() * 0.0004);
            across = across.lengthSqr() < 1e-9 ? new Vec3(0, wide, 0) : across.normalize().scale(wide);
            float shade = 0.16f;
            vc.addVertex(pose, (float) (at.x + across.x), (float) (at.y + across.y), (float) (at.z + across.z))
                    .setColor(shade, shade, shade, 1.0f).setLight(light);
            vc.addVertex(pose, (float) (at.x - across.x), (float) (at.y - across.y), (float) (at.z - across.z))
                    .setColor(shade, shade, shade, 1.0f).setLight(light);
        }
    }

    /** What one frame needs to know. */
    static final class State extends EntityRenderState {
        private float yaw;
        private float pitch;
        private float roll;
        /** The launcher end of the wire, in the world and from the missile. */
        @Nullable
        private Vec3 reel;
        @Nullable
        private Vec3 wire;
    }
}
