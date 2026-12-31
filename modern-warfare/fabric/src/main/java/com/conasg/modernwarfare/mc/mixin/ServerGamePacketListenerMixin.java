package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Somebody standing in or on a vehicle has something under their feet, so they are not flying. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMixin {

    @Shadow
    public ServerPlayer player;

    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$vehiclesHoldPeopleUp(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (!entity.level().getEntitiesOfClass(VehicleEntity.class, entity.getBoundingBox().inflate(0.3)).isEmpty()) {
            cir.setReturnValue(false);
        }
    }

    /** In creative mode the player's own game says what is in a slot. The game would only listen up to that of the other hand. */
    @ModifyConstant(method = "handleSetCreativeModeSlot", constant = @Constant(intValue = 45))
    private int mw$takeGearInCreative(int last) {
        return Math.max(last, player.inventoryMenu.slots.size() - 1);
    }
}
