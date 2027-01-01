package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The player's own body stays where it fell until they come back to life. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerMixin {

    @Inject(method = "tickDeath", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$leaveTheBody(CallbackInfo ci) {
        if (Ragdolls.is((LocalPlayer) (Object) this)) {
            ci.cancel();
        }
    }
}
