package com.conasg.modernwarfare.mc.mixin;

import com.conasg.modernwarfare.mc.cctv.FeedSessions;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts land on a player's camera feeds as land they can see, so its changes and creatures are sent to them. */
@Mixin(ChunkMap.class)
public abstract class ChunkMapMixin {

    @Inject(method = "isChunkTracked", at = @At("RETURN"), cancellable = true)
    private void modernWarfare$trackFeedChunks(ServerPlayer player, int chunkX, int chunkZ,
                                               CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && FeedSessions.hasSent(player, chunkX, chunkZ)
                && !player.connection.chunkSender.isPending(ChunkPos.pack(chunkX, chunkZ))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "dropChunk", at = @At("HEAD"))
    private static void modernWarfare$resendFeedChunk(ServerPlayer player, ChunkPos pos, CallbackInfo ci) {
        FeedSessions.onChunkForgotten(player, pos);
    }
}
