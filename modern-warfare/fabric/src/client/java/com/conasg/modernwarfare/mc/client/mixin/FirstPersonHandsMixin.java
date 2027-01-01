package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.MineSweeping;
import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.gun.GunView;
import com.conasg.modernwarfare.mc.client.medic.Paddles;
import com.conasg.modernwarfare.mc.client.mortar.MortarSight;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.uniform.UniformLook;
import com.conasg.modernwarfare.mc.client.vehicle.AirSight;
import com.conasg.modernwarfare.mc.client.vehicle.GunnerSight;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleDriver;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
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

/** A driver's hands are on the wheel. Shader packs draw hands their own way, but both end up here. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
public abstract class FirstPersonHandsMixin {

    @Inject(method = "submitHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$handsOnTheWheel(float partialTick, PoseStack pose, SubmitNodeCollector out, PlayerRenderState player,
                                              FirstPersonHandsAndItemsRenderState hands, CallbackInfo ci) {
        if (RagdollView.isOwn() || VehicleDriver.isDriving() || GunnerSight.isOn() || AirSight.isArmed() || MortarSight.isOn()) {
            ci.cancel();
        } else {
            GunView.remember(pose);
        }
    }

    /** The left hand at the night vision goggles, in front of whatever the other one holds. */
    @Inject(method = "submitHandsWithItems", at = @At("TAIL"))
    private void modernWarfare$handAtTheGoggles(float partialTick, PoseStack pose, SubmitNodeCollector out, PlayerRenderState player,
                                                FirstPersonHandsAndItemsRenderState hands, CallbackInfo ci) {
        int light = player.avatarRenderState.lightCoords;
        UniformLook.submitOwn(pose, out, light, partialTick, (at, arm) -> renderPlayerHand(at, out, light, arm, player));
    }

    @Shadow
    private void renderPlayerHand(PoseStack pose, SubmitNodeCollector out, int light, HumanoidArm arm, PlayerRenderState player) {
        throw new AssertionError();
    }

    /** A gun takes both hands, so nothing is seen of what the other one holds. */
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$holdGun(PlayerRenderState player, FirstPersonHandsAndItemsRenderState hands, float partialTick, float pitch,
                                       InteractionHand hand, float swing, ItemStack stack, float lowered, PoseStack pose,
                                       SubmitNodeCollector out, int light, CallbackInfo ci) {
        GunView.Arms arms = (at, arm) -> renderPlayerHand(at, out, light, arm, player);
        if (hand == InteractionHand.MAIN_HAND && !(stack.getItem() instanceof GunItem)
                && (Paddles.submit(pose, out, light, partialTick, lowered, arms) || MineSweeping.submit(pose, out, light, partialTick, lowered, arms))) {
            ci.cancel();
            return;
        }
        if (hand == InteractionHand.OFF_HAND && (Paddles.takesBothHands() || MineSweeping.takesBothHands())) {
            ci.cancel();
            return;
        }
        if (!GunHands.hasTrigger()) {
            return;
        }
        if (hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof GunItem) {
            GunView.submit(pose, out, light, lowered, (at, arm) -> renderPlayerHand(at, out, light, arm, player));
            ci.cancel();
        } else if (hand == InteractionHand.OFF_HAND) {
            ci.cancel();
        }
    }
}
