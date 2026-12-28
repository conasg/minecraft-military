package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.grenade.GrenadeKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.grenade.GrenadeEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import java.util.EnumMap;
import java.util.Map;

/** Draws a thrown grenade, tumbling end over end. */
final class GrenadeRenderer extends EntityRenderer<GrenadeEntity, GrenadeRenderer.State> {

    /** Half as thick as the thing is, so that it lies on the ground and not in it. */
    private static final double MIDDLE = 0.09;
    private static final int GLOWS = 0xF000F0;

    private final Map<GrenadeKind, ObjEntityMesh> meshes = new EnumMap<>(GrenadeKind.class);
    private final RenderType paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/grenades.png"));

    GrenadeRenderer(EntityRendererProvider.Context context) {
        super(context);
        for (GrenadeKind kind : GrenadeKind.values()) {
            meshes.put(kind, ObjEntityMesh.load(context.getResourceManager(), ModernWarfare.id("models/entity/" + kind.item() + ".obj")));
        }
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(GrenadeEntity grenade, State state, float partialTick) {
        super.extractRenderState(grenade, state, partialTick);
        state.kind = grenade.kind();
        state.yaw = grenade.getYRot();
        state.spin = grenade.spin(partialTick);
        state.burns = grenade.isWorking() && state.kind == GrenadeKind.INCENDIARY;
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        ObjEntityMesh mesh = meshes.get(state.kind);
        if (mesh != null) {
            poseStack.pushPose();
            poseStack.translate(0, MIDDLE, 0);
            poseStack.rotate(Axis.YP.rotationDegrees(-state.yaw));
            // The mesh stands upright; it lies on its side once it has stopped
            poseStack.rotate(Axis.XP.rotationDegrees(state.spin));
            poseStack.rotate(Axis.ZP.rotationDegrees(90));
            mesh.submit(poseStack, collector, paint, state.burns ? GLOWS : state.lightCoords);
            poseStack.popPose();
        }
        super.submit(state, poseStack, collector, camera);
    }

    /** What one frame needs to know. */
    static final class State extends EntityRenderState {
        private GrenadeKind kind = GrenadeKind.FRAG;
        private float yaw;
        private float spin;
        private boolean burns;
    }
}
