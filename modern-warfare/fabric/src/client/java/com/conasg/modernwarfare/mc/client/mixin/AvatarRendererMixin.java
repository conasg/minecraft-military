package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.MineSweeping;
import com.conasg.modernwarfare.mc.client.FpvPilotLayer;
import com.conasg.modernwarfare.mc.client.ParachuteLayer;
import com.conasg.modernwarfare.mc.client.RankTag;
import com.conasg.modernwarfare.mc.client.gun.GunStance;
import com.conasg.modernwarfare.mc.client.medic.Paddles;
import com.conasg.modernwarfare.mc.client.mortar.MortarStance;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.stance.CrawlPose;
import com.conasg.modernwarfare.mc.client.uniform.UniformLook;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleRenderer;
import com.conasg.modernwarfare.mc.gun.GunItem;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Marks players who are flying a drone, and empties their hands for the controller drawn there. */
@Mixin(AvatarRenderer.class)
public abstract class AvatarRendererMixin {

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void modernWarfare$markPilot(Avatar avatar, AvatarRenderState state, float partialTick, CallbackInfo ci) {
        boolean piloting = avatar instanceof Player player && FpvSessions.isPiloting(player);
        state.setData(FpvPilotLayer.PILOTING, piloting);
        if (piloting) {
            state.rightHandItemState.clear();
            state.leftHandItemState.clear();
            if (avatar instanceof LocalPlayer) {
                state.nameTag = null;
            }
        }
    }

    @Inject(method = "extractRenderState(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;F)V",
            at = @At("TAIL"))
    private void modernWarfare$leanWithVehicle(Avatar avatar, AvatarRenderState state, float partialTick,
                                               CallbackInfo ci) {
        RagdollView.mark(avatar, state, partialTick);
        CrawlPose.mark(avatar, state, partialTick);
        GunStance.mark(avatar, state, partialTick);
        com.conasg.modernwarfare.mc.client.jammer.JammerLampLayer.mark(avatar, state);
        Paddles.mark(avatar, state, partialTick);
        MineSweeping.mark(avatar, state, partialTick);
        MortarStance.mark(avatar, state);
        if (avatar instanceof Player player) {
            ParachuteLayer.mark(player, state);
            UniformLook.mark(player, state, partialTick);
        }
        if (state.nameTag != null && avatar instanceof Player player && RankTag.of(player) instanceof Component tag) {
            state.nameTag = tag;
        }
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && avatar.getVehicle() instanceof VehicleEntity vehicle && me.getVehicle() == vehicle) {
            state.nameTag = null; // it would hang in front of the instruments
        }
        state.setData(VehicleRenderer.SEAT_TILT, avatar.getVehicle() instanceof VehicleEntity vehicle
                ? VehicleRenderer.tilt(vehicle.state(partialTick)) : null);
        OnFoot place = OnFoot.of(avatar);
        if (place != null) {
            Quaternionf tilt = VehicleRenderer.tilt(place, partialTick);
            state.setData(VehicleRenderer.SEAT_TILT, tilt);
            if (state.nameTagAttachment != null) {
                var above = tilt.transform(state.nameTagAttachment.toVector3f());
                state.nameTagAttachment = new Vec3(above.x, above.y, above.z);
            }
            var at = place.position(partialTick);
            state.x = at.x();
            state.y = at.y();
            state.z = at.z();
        }
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("HEAD"))
    private void modernWarfare$tiltInSeat(AvatarRenderState state, PoseStack poseStack, float bodyYaw, float scale,
                                          CallbackInfo ci) {
        Quaternionf tilt = state.getData(VehicleRenderer.SEAT_TILT);
        if (tilt != null) {
            poseStack.rotate(tilt);
        }
    }

    /** Somebody on the ground is moved along with their fall, see {@link CrawlPose#settle}. In water the game does as it always did. */
    @WrapOperation(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;translate(FFF)V"))
    private void modernWarfare$notAtOnce(PoseStack pose, float x, float y, float z, Operation<Void> game, @Local(argsOnly = true) AvatarRenderState state) {
        if (state.isInWater) {
            game.call(pose, x, y, z);
        }
    }

    @Inject(method = "setupRotations(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;FF)V",
            at = @At("TAIL"))
    private void modernWarfare$goDown(AvatarRenderState state, PoseStack pose, float bodyYaw, float scale, CallbackInfo ci) {
        if (CrawlPose.flat(state) > 0) {
            CrawlPose.settle(pose, state);
        }
    }

    /** The sleeve of the player's skin would stick out at the corners of that of a uniform. */
    @ModifyVariable(method = "renderHand", at = @At("HEAD"), argsOnly = true)
    private boolean modernWarfare$underSleeve(boolean showSleeve) {
        return showSleeve && !UniformLook.isOwnArmCovered();
    }

    /** The player's own arms wear the sleeves too. */
    @Inject(method = "renderHand", at = @At("TAIL"))
    private void modernWarfare$sleeve(PoseStack pose, SubmitNodeCollector out, int light, Identifier skin, ModelPart arm, boolean showSleeve, CallbackInfo ci) {
        UniformLook.submitOwnSleeve(pose, out, light, arm, arm == ((AvatarRenderer<?>) (Object) this).getModel().rightArm);
    }

    /** Keeps the game from swinging the arms of somebody with a gun. {@link GunStance} then puts them on it. */
    @Inject(method = "getArmPose(Lnet/minecraft/world/entity/Avatar;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)Lnet/minecraft/client/model/HumanoidModel$ArmPose;",
            at = @At("HEAD"), cancellable = true)
    private static void modernWarfare$shoulderGun(Avatar avatar, ItemStack stack, InteractionHand hand, CallbackInfoReturnable<HumanoidModel.ArmPose> cir) {
        if (hand == InteractionHand.MAIN_HAND && stack.getItem() instanceof GunItem) {
            cir.setReturnValue(HumanoidModel.ArmPose.CROSSBOW_HOLD);
        }
    }
}
