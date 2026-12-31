package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.team.FriendlyFire;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The game spares teammates everything if their team wants no friendly fire. Explosions hurt them all the same. */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {

    @ModifyExpressionValue(method = "hurtServer",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;canHarmPlayer(Lnet/minecraft/world/entity/player/Player;)Z"))
    private boolean modernWarfare$blastsHurtFriends(boolean mayHarm, @Local(argsOnly = true) ServerLevel level,
                                                    @Local(argsOnly = true) DamageSource source) {
        return mayHarm || (level.isPvpAllowed() && FriendlyFire.isBlast(source));
    }
}
