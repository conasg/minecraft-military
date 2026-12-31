package com.conasg.modernwarfare.mc.flag;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** What flags and banners have in common. */
final class FlagRaising {

    private FlagRaising() {
    }

    static void placed(Level level, BlockPos pos, @Nullable LivingEntity placer) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof FlagBlockEntity flag) {
            flag.raiseFor(player);
        }
    }

    /** A flag without a team becomes the flag of whoever clicks it. Any other has to be taken down first. */
    static InteractionResult used(Level level, BlockPos pos, Player player) {
        if (!(level.getBlockEntity(pos) instanceof FlagBlockEntity flag)) {
            return InteractionResult.PASS;
        }
        if (player instanceof ServerPlayer server && !flag.isTaken(server)) {
            flag.raiseFor(server);
        }
        return InteractionResult.SUCCESS;
    }
}
