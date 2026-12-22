package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import com.conasg.modernwarfare.mc.client.cctv.FeedChunks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells camera feeds when land they show changes, and lets particles appear in front of cameras. */
@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {

    @Inject(method = "unload", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$keepFeedAlive(LevelChunk chunk, CallbackInfo ci) {
        if (FeedChunks.replaces(chunk)) {
            chunk.clearAllBlockEntities();
            ci.cancel();
        }
    }

    @Inject(method = "sendBlockUpdated", at = @At("HEAD"))
    private void modernWarfare$feedBlockChanged(BlockPos pos, BlockState old, BlockState now, int flags, CallbackInfo ci) {
        // One block out, since a change also uncovers and reshades its neighbours.
        CameraFeeds.onSectionsChanged(
                SectionPos.blockToSectionCoord(pos.getX() - 1), SectionPos.blockToSectionCoord(pos.getY() - 1),
                SectionPos.blockToSectionCoord(pos.getZ() - 1), SectionPos.blockToSectionCoord(pos.getX() + 1),
                SectionPos.blockToSectionCoord(pos.getY() + 1), SectionPos.blockToSectionCoord(pos.getZ() + 1));
    }

    @Inject(method = "setSectionDirtyWithNeighbors", at = @At("HEAD"))
    private void modernWarfare$feedSectionChanged(int x, int y, int z, CallbackInfo ci) {
        CameraFeeds.onSectionsChanged(x - 1, y - 1, z - 1, x + 1, y + 1, z + 1);
    }

    @Inject(method = "setSectionRangeDirty", at = @At("HEAD"))
    private void modernWarfare$feedSectionsChanged(int x0, int y0, int z0, int x1, int y1, int z1, CallbackInfo ci) {
        CameraFeeds.onSectionsChanged(x0, y0, z0, x1, y1, z1);
    }

    /** The game skips particles more than 32 blocks from the player's eyes; a camera may be right beside them. */
    @Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
    private void modernWarfare$addFeedParticle(ParticleOptions particle, boolean overrideLimiter, boolean alwaysShow,
                                               double x, double y, double z, double xd, double yd, double zd,
                                               CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (CameraFeeds.isNearCamera(x, y, z)
                && mc.gameRenderer.mainCamera().position().distanceToSqr(x, y, z) > 1024.0) {
            mc.particleEngine.createParticle(particle, x, y, z, xd, yd, zd);
            ci.cancel();
        }
    }
}
