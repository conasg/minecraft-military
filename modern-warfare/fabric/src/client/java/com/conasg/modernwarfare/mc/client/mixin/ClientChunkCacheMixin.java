package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.FeedChunks;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundLevelChunkPacketData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keeps land from camera feeds, which the game would otherwise refuse as too far away. */
@Mixin(ClientChunkCache.class)
public abstract class ClientChunkCacheMixin {

    @Shadow
    @Final
    private ClientLevel level;

    /** Reached only when the chunk is outside the player's own range. */
    @Inject(method = "replaceWithPacketData", cancellable = true, at = @At(value = "INVOKE",
            target = "Lorg/slf4j/Logger;warn(Ljava/lang/String;Ljava/lang/Object;Ljava/lang/Object;)V", remap = false))
    private void modernWarfare$keepFeedChunk(int x, int z, ClientboundLevelChunkPacketData data,
                                             CallbackInfoReturnable<LevelChunk> cir) {
        if (CameraFeeds.isWatching()) {
            cir.setReturnValue(FeedChunks.put(level, x, z, data));
        }
    }

    @Inject(method = "replaceWithPacketData", at = @At("RETURN"))
    private void modernWarfare$preferOwnChunk(int x, int z, ClientboundLevelChunkPacketData data,
                                              CallbackInfoReturnable<LevelChunk> cir) {
        FeedChunks.supersede(x, z, cir.getReturnValue());
    }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/LevelChunk;",
            at = @At("RETURN"), cancellable = true)
    private void modernWarfare$findFeedChunk(int x, int z, ChunkStatus status, boolean load,
                                             CallbackInfoReturnable<LevelChunk> cir) {
        LevelChunk own = cir.getReturnValue();
        if (FeedChunks.isEmpty() || (own != null && !own.isEmpty())) {
            return;
        }
        LevelChunk chunk = FeedChunks.get(x, z);
        if (chunk != null) {
            cir.setReturnValue(chunk);
        }
    }

    @Inject(method = "drop", at = @At("HEAD"))
    private void modernWarfare$dropFeedChunk(ChunkPos pos, CallbackInfo ci) {
        FeedChunks.drop(level, pos);
    }

    @Inject(method = "onLightUpdate", at = @At("HEAD"))
    private void modernWarfare$relightFeeds(LightLayer layer, SectionPos pos, CallbackInfo ci) {
        CameraFeeds.onSectionsChanged(pos.x(), pos.y(), pos.z(), pos.x(), pos.y(), pos.z());
    }
}
