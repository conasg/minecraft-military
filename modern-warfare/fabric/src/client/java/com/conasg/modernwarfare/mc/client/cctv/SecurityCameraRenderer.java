package com.conasg.modernwarfare.mc.client.cctv;

import com.conasg.modernwarfare.core.cctv.CameraDrive;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.cctv.SecurityCameraBlockEntity;
import com.conasg.modernwarfare.mc.client.ModernWarfareModelLayers;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** The part of a security camera that turns. Its bracket is an ordinary block model. */
public final class SecurityCameraRenderer
        implements BlockEntityRenderer<SecurityCameraBlockEntity, SecurityCameraRenderer.State> {

    private static final Identifier TEXTURE = ModernWarfare.id("textures/block/security_camera.png");

    public static final class State extends BlockEntityRenderState {
        float yaw;
        float pitch;
        boolean powered;
        boolean thermal;
    }

    private static final class Head extends Model<State> {
        private final ModelPart lampOn;
        private final ModelPart lampOff;
        private final ModelPart thermal;

        Head(ModelPart root) {
            super(root, RenderTypes::entityCutout);
            lampOn = root.getChild("lamp_on");
            lampOff = root.getChild("lamp_off");
            thermal = root.getChild("thermal");
        }

        @Override
        public void setupAnim(State state) {
            super.setupAnim(state);
            lampOn.visible = state.powered;
            lampOff.visible = !state.powered;
            thermal.visible = state.thermal;
        }
    }

    private final Head head;

    public SecurityCameraRenderer(BlockEntityRendererProvider.Context context) {
        head = new Head(context.bakeLayer(ModernWarfareModelLayers.SECURITY_CAMERA));
    }

    /** Built looking along +z, y down, around the point it turns on. */
    public static LayerDefinition createLayer() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("housing", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-2.5f, -2.0f, -5.0f, 5.0f, 4.0f, 9.0f)
                .texOffs(0, 13).addBox(-3.0f, -2.75f, -4.5f, 6.0f, 0.75f, 11.0f)
                .texOffs(28, 0).addBox(-1.5f, -1.5f, 4.0f, 3.0f, 3.0f, 1.5f), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("lamp_on", CubeListBuilder.create()
                .texOffs(28, 5).addBox(1.55f, 1.0f, 3.8f, 0.6f, 0.6f, 0.5f), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("lamp_off", CubeListBuilder.create()
                .texOffs(32, 5).addBox(1.55f, 1.0f, 3.8f, 0.6f, 0.6f, 0.5f), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild("thermal", CubeListBuilder.create()
                .texOffs(40, 0).addBox(-5.5f, -1.5f, -0.6f, 3.0f, 3.0f, 5.0f), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 32);
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(SecurityCameraBlockEntity camera, State state, float partialTick, Vec3 viewer,
                                   @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(camera, state, crumbling);
        CameraDrive.Aim aim = camera.shownAim(System.nanoTime());
        state.yaw = (float) aim.yaw();
        state.pitch = (float) aim.pitch();
        state.thermal = camera.optics().hasThermal();
        state.powered = camera.isPowered();
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState viewer) {
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.rotate(Axis.YP.rotationDegrees(-state.yaw));
        pose.rotate(Axis.XP.rotationDegrees(state.pitch));
        pose.scale(-1f, -1f, 1f);
        collector.submitModel(head, state, pose, RenderTypes.entityCutout(TEXTURE),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        pose.popPose();
    }
}
