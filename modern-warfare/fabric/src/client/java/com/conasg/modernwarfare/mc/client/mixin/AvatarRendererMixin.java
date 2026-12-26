package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvPilotLayer;
import com.conasg.modernwarfare.mc.client.ParachuteLayer;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleRenderer;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Quaternionf;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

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
        if (avatar instanceof Player player) {
            ParachuteLayer.mark(player, state);
        }
        LocalPlayer me = Minecraft.getInstance().player;
        if (me != null && avatar.getVehicle() instanceof VehicleEntity vehicle && me.getVehicle() == vehicle) {
            state.nameTag = null; // it would hang in front of the instruments
        }
        state.setData(VehicleRenderer.SEAT_TILT, avatar.getVehicle() instanceof VehicleEntity vehicle
                ? VehicleRenderer.tilt(vehicle.state(partialTick)) : null);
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
}
