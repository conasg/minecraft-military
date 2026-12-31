package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import com.conasg.modernwarfare.mc.comms.CommsSlotHolder;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserves the player's Comms, Tablet &amp; Parachute slots across dimension portals and {@code keepInventory} respawns. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerCommsSlotMixin {

    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void mw$restoreCommsSlot(ServerPlayer oldPlayer, boolean alive, CallbackInfo ci) {
        ServerPlayer self = (ServerPlayer) (Object) this;
        boolean keep = alive || Boolean.TRUE.equals(self.level().getGameRules().get(GameRules.KEEP_INVENTORY));
        if (keep && oldPlayer instanceof CommsSlotHolder oldHolder && self instanceof CommsSlotHolder newHolder) {
            newHolder.mw$setCommsItem(oldHolder.mw$getCommsItem().copy());
            newHolder.mw$setTabletItem(oldHolder.mw$getTabletItem().copy());
            newHolder.mw$setParachute(oldHolder.mw$getParachute().copy());
        }
        CommsSlotContainer.syncToClient(self);
    }
}
