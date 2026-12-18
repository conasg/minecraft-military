package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ModernWarfareModelLayers;
import com.conasg.modernwarfare.mc.thermal.ThermalHelmetItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.ArmorRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Custom Fabric {@link ArmorRenderer} for {@link ThermalHelmetItem}: renders the 3D tactical FAST
 * helmet and articulated binocular thermal goggles directly on the wearer's head bone, visibly
 * flipped down over the eyes when active or stowed up on the brow when off — visible in third-person
 * and to all other players in multiplayer.
 */
public final class ThermalHelmetArmorRenderer implements ArmorRenderer {

    private static final Identifier TEXTURE = ModernWarfare.id("textures/entity/thermal_helmet.png");

    @Nullable
    private ThermalHelmetModel model;

    @Override
    public void render(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            ItemStack stack,
            HumanoidRenderState state,
            EquipmentSlot slot,
            int light,
            HumanoidModel<HumanoidRenderState> contextModel) {
        if (slot != EquipmentSlot.HEAD) {
            return;
        }
        ThermalHelmetModel localModel = this.model;
        if (localModel == null) {
            localModel = new ThermalHelmetModel(
                    Minecraft.getInstance().getEntityModels().bakeLayer(ModernWarfareModelLayers.THERMAL_HELMET));
            this.model = localModel;
        }

        boolean down = ThermalHelmetItem.isFlippedDown(stack);
        ThermalHelmetModel.State modelState = new ThermalHelmetModel.State(down ? 1.0f : 0.0f);

        poseStack.pushPose();
        contextModel.head.translateAndRotate(poseStack);
        collector.submitModel(
                localModel,
                modelState,
                poseStack,
                RenderTypes.entityCutout(TEXTURE),
                light,
                OverlayTexture.NO_OVERLAY,
                state.outlineColor
        );
        poseStack.popPose();
    }
}
