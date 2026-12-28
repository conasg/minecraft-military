package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.vehicle.VehicleKeys;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/** Keys that work something in the player's seat work nothing else. See {@link VehicleKeys}. */
@Mixin(KeyMapping.class)
public abstract class KeyMappingMixin {

    @Shadow
    private int clickCount;

    @Inject(method = "click", at = @At("HEAD"), cancellable = true)
    private static void modernWarfare$clickInSeat(InputConstants.Key key, CallbackInfo ci) {
        List<KeyMapping> seat = VehicleKeys.claiming(key);
        if (!seat.isEmpty()) {
            seat.forEach(k -> ((KeyMappingMixin) (Object) k).clickCount++);
            ci.cancel();
        }
    }

    /** Letting go is for everybody, so that nothing stays pressed. */
    @Inject(method = "set", at = @At("HEAD"), cancellable = true)
    private static void modernWarfare$holdInSeat(InputConstants.Key key, boolean down, CallbackInfo ci) {
        List<KeyMapping> seat = down ? VehicleKeys.claiming(key) : List.of();
        if (!seat.isEmpty()) {
            seat.forEach(k -> k.setDown(true));
            ci.cancel();
        }
    }

    /** The game's list of controls marks two bindings on one key in red. These may share. */
    @Inject(method = "same", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$mayShare(KeyMapping other, CallbackInfoReturnable<Boolean> cir) {
        if (VehicleKeys.areApart((KeyMapping) (Object) this, other) || GunHands.areApart((KeyMapping) (Object) this, other)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "setAll", at = @At("TAIL"))
    private static void modernWarfare$hushOthers(CallbackInfo ci) {
        VehicleKeys.hush();
    }
}
