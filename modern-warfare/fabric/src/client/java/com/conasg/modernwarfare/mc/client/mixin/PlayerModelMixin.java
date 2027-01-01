package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.MineSweeping;
import com.conasg.modernwarfare.mc.client.FpvPilotLayer;
import com.conasg.modernwarfare.mc.client.ParachuteLayer;
import com.conasg.modernwarfare.mc.client.gun.GunStance;
import com.conasg.modernwarfare.mc.client.medic.Paddles;
import com.conasg.modernwarfare.mc.client.mortar.MortarStance;
import com.conasg.modernwarfare.mc.client.ragdoll.RagdollView;
import com.conasg.modernwarfare.mc.client.stance.CrawlPose;
import com.conasg.modernwarfare.mc.client.uniform.UniformLook;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Puts a drone pilot's hands on the controller, and those of somebody under a parachute on its straps, and both on a gun. */
@Mixin(PlayerModel.class)
public abstract class PlayerModelMixin {

    @Inject(method = "setupAnim(Lnet/minecraft/client/renderer/entity/state/AvatarRenderState;)V", at = @At("TAIL"))
    private void modernWarfare$holdController(AvatarRenderState state, CallbackInfo ci) {
        CrawlPose.pose((PlayerModel) (Object) this, state);
        GunStance.pose((PlayerModel) (Object) this, state);
        Paddles.pose((PlayerModel) (Object) this, state);
        MineSweeping.pose((PlayerModel) (Object) this, state);
        MortarStance.pose((PlayerModel) (Object) this, state);
        ParachuteLayer.pose((PlayerModel) (Object) this, state);
        if (state.getDataOrDefault(FpvPilotLayer.PILOTING, false)) {
            FpvPilotLayer.poseArms((PlayerModel) (Object) this, state);
        }
        UniformLook.pose((PlayerModel) (Object) this, state);
        RagdollView.pose((PlayerModel) (Object) this, state);
    }
}
