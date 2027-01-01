package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** People stay in a vehicle until they mean to get out, and stoop under its low roof as they do under a low ceiling. */
@Mixin(Player.class)
public abstract class PlayerMixin implements OnFoot.Holder, Lying.Holder, Ragdolls.Holder {

    /** Degrees a tick at which a body on the ground follows the eyes. */
    @Unique
    private static final float TURNS = 14;

    @Unique
    private boolean modernWarfare$liesDown;

    @Unique
    private boolean modernWarfare$isFallen;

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

    @Override
    public boolean modernWarfare$wantsToLie() {
        return modernWarfare$liesDown;
    }

    @Override
    public void modernWarfare$wantToLie(boolean wants) {
        modernWarfare$liesDown = wants;
    }

    @Override
    public boolean modernWarfare$isDown() {
        return modernWarfare$isFallen;
    }

    @Override
    public void modernWarfare$setDown(boolean down) {
        modernWarfare$isFallen = down;
    }

    @ModifyReturnValue(method = "getDesiredPose", at = @At("RETURN"))
    private Pose modernWarfare$lieDown(Pose pose) {
        if (modernWarfare$isFallen) {
            return Pose.SWIMMING;
        }
        return modernWarfare$liesDown && (pose == Pose.STANDING || pose == Pose.CROUCHING) && Lying.isAble((Player) (Object) this) ? Pose.SWIMMING : pose;
    }

    /** Whoever lies there turns with their whole body. The game would only turn the head until the neck gives no more. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void modernWarfare$turnOnTheGround(CallbackInfo ci) {
        Player self = (Player) (Object) this;
        if (Lying.is(self)) {
            self.yBodyRot += Mth.clamp(Mth.wrapDegrees(self.yHeadRot - self.yBodyRot), -TURNS, TURNS);
        }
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
