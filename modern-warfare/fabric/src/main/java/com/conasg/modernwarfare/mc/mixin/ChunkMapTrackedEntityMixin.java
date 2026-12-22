package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Creatures on a player's camera feed are sent to them however far away the player is. */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class ChunkMapTrackedEntityMixin {

    @Shadow
    @Final
    private Entity entity;

    @Redirect(method = "updatePlayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayer;position()Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 modernWarfare$measureFromCamera(ServerPlayer player) {
        return FeedSessions.watches(player, entity.getX(), entity.getZ()) ? entity.position() : player.position();
    }
}
