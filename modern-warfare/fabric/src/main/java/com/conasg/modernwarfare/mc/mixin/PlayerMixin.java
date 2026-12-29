package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** People stay in a vehicle until they mean to get out, and stoop under its low roof as they do under a low ceiling. */
@Mixin(Player.class)
public abstract class PlayerMixin implements OnFoot.Holder {

    @Unique
    @Nullable
    private OnFoot modernWarfare$place;

    @Override
    @Nullable
    public OnFoot modernWarfare$onFoot() {
        return modernWarfare$place;
    }

    @Override
    public void modernWarfare$setOnFoot(@Nullable OnFoot place) {
        modernWarfare$place = place;
    }

    /** Sneaking does not get anybody out of a vehicle: there is a key for that, which {@code VehicleEntity.work} hears of. */
    @Inject(method = "wantsToStopRiding", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$stayAboard(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (self.getVehicle() instanceof VehicleEntity) {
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
