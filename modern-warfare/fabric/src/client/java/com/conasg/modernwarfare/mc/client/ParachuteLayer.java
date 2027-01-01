package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.uniform.Insignia;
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
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/** A parachute's pack on somebody's back, and how they sit on an ejection seat or hang under the canopy. */
public final class ParachuteLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    /** Hanging under a canopy. */
    private static final RenderStateDataKey<Boolean> HANGS = RenderStateDataKey.create(() -> "modern_warfare hangs");
    /** The game itself only passes on what looks like armour. */
    private static final RenderStateDataKey<Boolean> WORN = RenderStateDataKey.create(() -> "modern_warfare parachute");
    private static final String PACK = "pack";
    private static final String STRAPS = "straps";
    /** Over armour the pack sits further back, and the straps go round it. */
    private static final float FURTHER_OUT = 1.5f / 16;
    private static final float OVER_ARMOUR_WIDE = 1.1f;
    private static final float OVER_ARMOUR_DEEP = 1.62f;
    private static final Identifier TEXTURE = ModernWarfare.id("textures/entity/parachute_pack.png");

    private final ModelPart pack;
    private final ModelPart straps;

    private ParachuteLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityModelSet models) {
        super(parent);
        ModelPart all = models.bakeLayer(ModernWarfareModelLayers.PARACHUTE_PACK);
        pack = all.getChild(PACK);
        straps = all.getChild(STRAPS);
    }

    static void register() {
        LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, layers, context) -> {
            if (renderer instanceof AvatarRenderer<?> player) {
                layers.register(new ParachuteLayer(player, context.getModelSet()));
            }
        });
    }

    /** Built around the neck, as the body is. The back is towards +z. */
    static LayerDefinition createPack() {
        MeshDefinition mesh = new MeshDefinition();
        mesh.getRoot().addOrReplaceChild(PACK, CubeListBuilder.create()
                .texOffs(0, 0).addBox(-3.5f, 0.8f, 2.1f, 7.0f, 9.0f, 3.4f)
                .texOffs(28, 0).addBox(-3.0f, 6.4f, 5.0f, 6.0f, 3.0f, 1.2f), PartPose.ZERO);
        mesh.getRoot().addOrReplaceChild(STRAPS, CubeListBuilder.create()
                .texOffs(0, 32).addBox(-3.6f, -0.35f, -2.35f, 1.3f, 9.0f, 4.7f)
                .texOffs(0, 32).addBox(2.3f, -0.35f, -2.35f, 1.3f, 9.0f, 4.7f)
                .texOffs(12, 32).addBox(-2.4f, 4.2f, -2.4f, 4.8f, 1.0f, 0.3f)
                .texOffs(0, 40).addBox(2.2f, 3.0f, -2.9f, 1.5f, 1.8f, 0.6f), PartPose.ZERO);
        return LayerDefinition.create(mesh, 64, 64);
    }

    /** Notes how they are to be drawn. */
    public static void mark(Player player, AvatarRenderState state) {
        Parachutes.Ride ride = Parachutes.of(player);
        state.setData(HANGS, ride != null && !ride.seat());
        Insignia insignia = Insignia.of(player);
        state.setData(WORN, Parachutes.isWorn(player) || (insignia != null && insignia.parachute()));
        if (ride != null) {
            state.isPassenger |= ride.seat();
        }
    }

    /** A body only has the pack on its back. */
    public static void dress(AvatarRenderState state, @org.jspecify.annotations.Nullable Insignia insignia) {
        state.setData(HANGS, false);
        state.setData(WORN, insignia != null && insignia.parachute());
    }

    /** Both hands up at the straps, and the legs loose. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        if (!state.getDataOrDefault(HANGS, false)) {
            return;
        }
        float swing = (float) Math.sin(state.ageInTicks * 0.09f) * 0.08f;
        model.rightArm.xRot = -2.75f;
        model.leftArm.xRot = -2.75f;
        model.rightArm.yRot = 0;
        model.leftArm.yRot = 0;
        model.rightArm.zRot = 0.22f;
        model.leftArm.zRot = -0.22f;
        model.rightLeg.xRot = -0.16f + swing;
        model.leftLeg.xRot = -0.05f - swing;
        model.rightLeg.zRot = 0.05f;
        model.leftLeg.zRot = -0.05f;
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector out, int light, AvatarRenderState state, float yaw, float pitch) {
        if (state.isInvisible || !state.getDataOrDefault(WORN, false)) {
            return;
        }
        poseStack.pushPose();
        getParentModel().body.translateAndRotate(poseStack);
        boolean over = !state.chestEquipment.isEmpty() && !state.chestEquipment.is(ModernWarfareRegistries.PARACHUTE);
        // Drawn later, so nothing of the shared parts themselves may change from one player to the next
        poseStack.pushPose();
        poseStack.translate(0, 0, over ? FURTHER_OUT : 0);
        out.submitModelPart(pack, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
        poseStack.popPose();
        if (over) {
            poseStack.scale(OVER_ARMOUR_WIDE, 1, OVER_ARMOUR_DEEP);
        }
        out.submitModelPart(straps, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null);
        poseStack.popPose();
    }
}
