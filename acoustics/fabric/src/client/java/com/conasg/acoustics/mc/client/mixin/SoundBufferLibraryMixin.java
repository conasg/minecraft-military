package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.client.DynamicAcousticAudio;
import com.mojang.blaze3d.audio.SoundBuffer;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

/**
 * Supplies procedurally synthesized direct &amp; reflection {@link SoundBuffer}s for Acoustics
 * through Minecraft's standard {@link SoundBufferLibrary} seam.
 */
@Mixin(SoundBufferLibrary.class)
public abstract class SoundBufferLibraryMixin {

    @Inject(method = "getCompleteBuffer", at = @At("HEAD"), cancellable = true)
    private void acoustics$supplyDynamicBuffer(
            Identifier location, CallbackInfoReturnable<CompletableFuture<SoundBuffer>> cir) {
        SoundBuffer dynamic = DynamicAcousticAudio.lookup(location);
        if (dynamic != null) {
            cir.setReturnValue(CompletableFuture.completedFuture(dynamic));
        }
    }
}
