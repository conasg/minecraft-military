package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.FpvController;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Captures WASD + jump + shift from the operator's keyboard while in FPV and zeroes
 * the player's own movement impulses so the pilot stays stationary while flying the drone.
 */
@Mixin(KeyboardInput.class)
public abstract class KeyboardInputMixin extends ClientInput {

    @Inject(method = "tick", at = @At("TAIL"))
    private void ordnance$captureFpvMovement(CallbackInfo ci) {
        if (FpvController.active()) {
            FpvController.captureMovement(this);
            this.moveVector = Vec2.ZERO;
            this.keyPresses = Input.EMPTY;
        }
    }
}
