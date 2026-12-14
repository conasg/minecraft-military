package com.conasg.overpressure.mc.client.mixin;

import com.conasg.overpressure.mc.client.GeigerDeviceRenderer;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.state.level.FirstPersonHandsAndItemsRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts first-person hand rendering when holding {@code overpressure:geiger_counter} in either
 * main hand or offhand, rendering the 3D handheld dosimeter with its live glowing 128x128 LCD display.
 */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsAndItemsRendererMixin {

    @Shadow
    private void renderPlayerArm(
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            int packedLight,
            float equipProgress,
            float swingProgress,
            HumanoidArm arm,
            PlayerRenderState playerRenderState) {}

    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void overpressure$renderHandheldGeiger(
            PlayerRenderState playerRenderState,
            FirstPersonHandsAndItemsRenderState handsState,
            float partialTicks,
            float xRot,
            InteractionHand hand,
            float swingProgress,
            ItemStack stack,
            float equipProgress,
            PoseStack poseStack,
            SubmitNodeCollector submitNodeCollector,
            int packedLight,
            CallbackInfo ci) {
        if (handsState.isScoping || !stack.is(OverpressureItems.GEIGER_COUNTER)) {
            return;
        }
        AvatarRenderState avatar = playerRenderState.avatarRenderState;
        if (avatar == null) {
            return;
        }

        HumanoidArm arm = (hand == InteractionHand.MAIN_HAND) ? avatar.mainArm : avatar.mainArm.getOpposite();
        float sign = (arm == HumanoidArm.RIGHT) ? 1.0f : -1.0f;

        poseStack.pushPose();
        // Position the holding arm cleanly under the device handle (matching vanilla one-handed map grip)
        poseStack.translate(sign * 0.125f, -0.145f, 0.0f);
        if (!avatar.isInvisible) {
            poseStack.pushPose();
            poseStack.rotateDegrees(Axis.ZP, sign * 10.0f);
            this.renderPlayerArm(poseStack, submitNodeCollector, packedLight, equipProgress, swingProgress, arm, playerRenderState);
            poseStack.popPose();
        }
        GeigerDeviceRenderer.submitFirstPersonDevice(
                poseStack, submitNodeCollector, packedLight, arm, equipProgress, swingProgress);
        poseStack.popPose();
        ci.cancel();
    }
}
