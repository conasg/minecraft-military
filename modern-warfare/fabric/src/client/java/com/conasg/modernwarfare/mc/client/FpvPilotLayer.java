package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** Someone flying a drone: video goggles over the eyes, and a controller held in both hands. */
public final class FpvPilotLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    /** Set on the render state of a player who is flying a drone. */
    public static final RenderStateDataKey<Boolean> PILOTING = RenderStateDataKey.create(() -> "modern_warfare piloting");

    private static final Identifier TEXTURE = ModernWarfare.id("textures/entity/fpv_pilot.png");

    private final ModelPart goggles;
    private final ModelPart controller;

    private FpvPilotLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
        super(parent);
        goggles = models.bakeLayer(ModernWarfareModelLayers.FPV_GOGGLES);
        controller = models.bakeLayer(ModernWarfareModelLayers.FPV_CONTROLLER);
    }

    public static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof AvatarRenderer<?> player) {
                layers.register(new FpvPilotLayer(player, context.getModelSet()));
            }
        });
    }

    /** Both hands in front of the chest, where the controller is drawn. */
    public static void poseArms(PlayerModel model, AvatarRenderState state) {
        float fidget = Mth.sin(state.ageInTicks * 0.35f) * 0.02f;
        model.rightArm.xRot = -0.95f + fidget;
        model.leftArm.xRot = -0.95f - fidget;
        model.rightArm.yRot = -0.24f;
        model.leftArm.yRot = 0.24f;
        model.rightArm.zRot = 0f;
        model.leftArm.zRot = 0f;
    }

    /** Built around the head's pivot at the neck, face towards -z. */
    static LayerDefinition createGoggles() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("goggles", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-4.5f, -6.4f, -7.6f, 9.0f, 5.0f, 3.0f)
                .texOffs(0, 9).addBox(-3.5f, -5.6f, -8.1f, 7.0f, 3.0f, 0.5f)
                .texOffs(0, 14).addBox(-4.7f, -5.2f, -4.7f, 9.4f, 2.0f, 9.4f)
                .texOffs(40, 0).addBox(-3.9f, -9.4f, -6.4f, 0.6f, 3.0f, 0.6f)
                .texOffs(40, 0).addBox(3.3f, -9.4f, -6.4f, 0.6f, 3.0f, 0.6f), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Built around the middle of the controller. */
    static LayerDefinition createController() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild("controller", CubeListBuilder.create()
                .texOffs(0, 28).addBox(-3.5f, -0.75f, -2.0f, 7.0f, 1.5f, 4.0f)
                .texOffs(26, 28).addBox(-2.5f, -1.75f, -0.3f, 0.6f, 1.0f, 0.6f)
                .texOffs(26, 28).addBox(1.9f, -1.75f, -0.3f, 0.6f, 1.0f, 0.6f)
                .texOffs(0, 36).addBox(-1.0f, -0.9f, -0.8f, 2.0f, 0.3f, 1.8f)
                .texOffs(40, 0).addBox(-0.3f, -3.4f, -2.3f, 0.6f, 3.0f, 0.6f), PartPose.rotation(0.3f, 0f, 0f));
        return LayerDefinition.create(mesh, 64, 64);
    }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector out, int light, AvatarRenderState state,
                       float yaw, float pitch) {
        if (state.isInvisible || !state.getDataOrDefault(PILOTING, false)) {
            return;
        }
        RenderType look = RenderTypes.entityCutout(TEXTURE);
        PlayerModel body = getParentModel();
        pose.pushPose();
        body.head.translateAndRotate(pose);
        out.submitModelPart(goggles, pose, look, light, OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
        // Follows the shoulders, so it stays in the hands when the pilot is hunched under a low roof.
        pose.pushPose();
        pose.translate(0f, (body.rightArm.y + 5.2f) / 16f, (body.rightArm.z - 9.0f) / 16f);
        out.submitModelPart(controller, pose, look, light, OverlayTexture.NO_OVERLAY, null);
        pose.popPose();
    }
}
