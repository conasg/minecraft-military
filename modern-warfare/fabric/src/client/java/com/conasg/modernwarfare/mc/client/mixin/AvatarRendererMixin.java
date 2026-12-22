package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvPilotLayer;
import com.conasg.modernwarfare.mc.network.FpvSessions;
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
}
