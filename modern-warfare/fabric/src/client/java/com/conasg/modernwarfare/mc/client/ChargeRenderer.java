package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.charge.Burial;
import com.conasg.modernwarfare.core.charge.ChargeKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;

import java.util.EnumMap;
import java.util.Map;

/** Draws a mine or a charge where it was laid, sunk into the ground as far as it is buried, and a Claymore's tripwire. */
final class ChargeRenderer extends EntityRenderer<ChargeEntity, ChargeRenderer.State> {

    private static final double WIRE_HEIGHT = 0.22;
    private static final double WIRE_STARTS = 0.06;

    private final Map<ChargeKind, ObjEntityMesh> meshes = new EnumMap<>(ChargeKind.class);
    private final RenderType paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/charges.png"));

    ChargeRenderer(EntityRendererProvider.Context context) {
        super(context);
        for (ChargeKind kind : ChargeKind.values()) {
            meshes.put(kind, ObjEntityMesh.load(context.getResourceManager(), ModernWarfare.id("models/entity/" + kind.id() + ".obj")));
        }
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(ChargeEntity charge, State state, float partialTick) {
        super.extractRenderState(charge, state, partialTick);
        state.kind = charge.kind();
        state.sunk = Burial.sunk(state.kind, charge.depth());
        state.wire = charge.wire();
        state.shift = Vec3.ZERO;
        Vec3 up = charge.out();
        Vec3 ahead = Math.abs(up.y) > 0.7 ? charge.facing() : new Vec3(0, 1, 0);
        VehicleEntity vehicle = charge.vehicle();
        if (vehicle != null) {
            VehicleState now = vehicle.state(partialTick);
            // The entity follows once a tick, but the vehicle is drawn in between
            state.shift = Conv.mc(now.toWorld(Conv.core(charge.spot()))).subtract(charge.getPosition(partialTick));
            ahead = Conv.mc(now.rotation().rotate(Conv.core(Math.abs(up.y) > 0.7 ? new Vec3(0, 0, 1) : ahead)));
            up = Conv.mc(now.rotation().rotate(Conv.core(up)));
        }
        state.turn = facing(up, ahead);
        state.ahead = ahead;
    }

    /** Turns a mesh so that its top points up and its front ahead. */
    private static Quaternionf facing(Vec3 up, Vec3 ahead) {
        Vec3 left = up.cross(ahead).normalize();
        Vec3 front = left.cross(up).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(left.toVector3f(), up.normalize().toVector3f(), front.toVector3f()));
    }

    @Override
    protected boolean affectedByCulling(ChargeEntity charge) {
        return charge.wire() <= 0; // the wire reaches out of its box
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        ObjEntityMesh mesh = meshes.get(state.kind);
        if (mesh != null) {
            poseStack.pushPose();
            poseStack.translate(state.shift.x, state.shift.y - state.sunk, state.shift.z);
            poseStack.rotate(state.turn);
            mesh.submit(poseStack, collector, paint, state.lightCoords);
            poseStack.popPose();
        }
        if (state.wire > 0) {
            Vec3 eye = camera.pos.subtract(state.x, state.y, state.z);
            Vec3 from = state.ahead.scale(WIRE_STARTS).add(0, WIRE_HEIGHT, 0);
            Vec3 to = from.add(state.ahead.scale(state.wire));
            int light = state.lightCoords;
            collector.submitCustomGeometry(poseStack, RenderTypes.leash(), (pose, vc) -> line(vc, pose, from, to, eye, 0.0035, light));
            // A peg to tie it to
            collector.submitCustomGeometry(poseStack, RenderTypes.leash(),
                    (pose, vc) -> line(vc, pose, new Vec3(to.x, 0, to.z), to.add(0, 0.05, 0), eye, 0.016, light));
        }
        super.submit(state, poseStack, collector, camera);
    }

    /** A strip that always turns its flat side to the eye. */
    private static void line(VertexConsumer vc, PoseStack.Pose pose, Vec3 from, Vec3 to, Vec3 eye, double wide, int light) {
        Vec3 along = to.subtract(from);
        for (int i = 0; i <= 4; i++) {
            Vec3 at = from.add(along.scale(i / 4.0));
            Vec3 look = at.subtract(eye);
            Vec3 across = look.cross(along);
            double half = Math.max(wide, look.length() * 0.0004);
            across = across.lengthSqr() < 1e-9 ? new Vec3(0, half, 0) : across.normalize().scale(half);
            vc.addVertex(pose, (float) (at.x + across.x), (float) (at.y + across.y), (float) (at.z + across.z)).setColor(0.30f, 0.31f, 0.27f, 1f).setLight(light);
            vc.addVertex(pose, (float) (at.x - across.x), (float) (at.y - across.y), (float) (at.z - across.z)).setColor(0.30f, 0.31f, 0.27f, 1f).setLight(light);
        }
    }

    /** What one frame needs to know. */
    static final class State extends EntityRenderState {
        private ChargeKind kind = ChargeKind.C4;
        private double sunk;
        private double wire;
        private Vec3 shift = Vec3.ZERO;
        private Vec3 ahead = new Vec3(0, 0, 1);
        private Quaternionf turn = new Quaternionf();
    }
}
