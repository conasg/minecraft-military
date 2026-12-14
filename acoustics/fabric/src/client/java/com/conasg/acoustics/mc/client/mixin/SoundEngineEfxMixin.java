package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.client.AcousticManagedSound;
import com.conasg.acoustics.mc.client.AcousticsChannelDuck;
import com.conasg.acoustics.mc.client.DynamicAcousticAudio;
import com.conasg.acoustics.mc.client.OpenAlEfxManager;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundEngineExecutor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

/**
 * Strictly opt-in EFX wiring on {@link SoundEngine}: prepares EFX parameters on
 * {@link AcousticManagedSound} channels strictly BEFORE {@code Channel.attachStaticBuffer} and
 * {@code Channel.play()} are queued on the audio executor thread, drains expired procedural
 * {@link com.mojang.blaze3d.audio.SoundBuffer}s safely on the audio thread, and clears cached
 * buffers on sound engine shutdown.
 */
@Mixin(SoundEngine.class)
public abstract class SoundEngineEfxMixin {

    @Shadow
    @Final
    private Map<SoundInstance, ChannelAccess.ChannelHandle> instanceToChannel;

    @Shadow
    @Final
    private SoundEngineExecutor executor;

    @Inject(
            method = "play(Lnet/minecraft/client/resources/sounds/SoundInstance;)Lnet/minecraft/client/sounds/SoundEngine$PlayResult;",
            at = {
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getCompleteBuffer(Lnet/minecraft/resources/Identifier;)Ljava/util/concurrent/CompletableFuture;"
                    ),
                    @At(
                            value = "INVOKE",
                            target = "Lnet/minecraft/client/sounds/SoundBufferLibrary;getStream(Lnet/minecraft/resources/Identifier;Z)Ljava/util/concurrent/CompletableFuture;"
                    )
            }
    )
    private void acoustics$prepareEfxBeforePlay(
            SoundInstance sound, CallbackInfoReturnable<SoundEngine.PlayResult> cir) {
        if (!(sound instanceof AcousticManagedSound managed)) {
            return;
        }
        ChannelAccess.ChannelHandle handle = this.instanceToChannel.get(sound);
        if (handle != null) {
            OpenAlEfxManager.EfxParams params = managed.acousticsEfxParams();
            handle.execute(channel -> ((AcousticsChannelDuck) channel).acoustics$prepareForPlay(params));
        }
    }

    @Inject(method = "tickInGameSound()V", at = @At("TAIL"))
    private void acoustics$drainExpiredBuffers(CallbackInfo ci) {
        DynamicAcousticAudio.sweepExpiredBuffers();
        this.executor.execute(OpenAlEfxManager::drainPendingBufferDiscardsOnAudioThread);
    }

    @Inject(method = "destroy()V", at = @At("HEAD"))
    private void acoustics$onSoundEngineDestroy(CallbackInfo ci) {
        DynamicAcousticAudio.clear();
        this.executor.execute(OpenAlEfxManager::drainPendingBufferDiscardsOnAudioThread);
    }
}
