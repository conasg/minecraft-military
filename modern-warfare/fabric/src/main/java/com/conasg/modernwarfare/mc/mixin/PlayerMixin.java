package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** People stoop under a vehicle's low roof, as they do under a low ceiling. */
@Mixin(Player.class)
public abstract class PlayerMixin {

    /** Sneaking makes a helicopter sink, so nobody may fall out of one by it. */
    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$stayAboard(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (self.getVehicle() instanceof VehicleEntity vehicle && !vehicle.mayLeave(self)) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "canPlayerFitWithinBlocksAndEntitiesWhen", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$stoopInVehicles(Pose pose, CallbackInfoReturnable<Boolean> cir) {
        if (pose == Pose.STANDING && VehicleEntity.isUnderLowRoof((Player) (Object) this)) {
            cir.setReturnValue(false);
        }
    }
}
