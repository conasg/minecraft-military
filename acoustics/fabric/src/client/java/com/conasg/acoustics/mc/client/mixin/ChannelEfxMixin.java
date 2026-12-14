package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.client.AcousticsChannelDuck;
import com.conasg.acoustics.mc.client.OpenAlEfxManager;
import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.SoundBuffer;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Applies hardware-accelerated OpenAL Soft EFX filters ONCE strictly before {@code alSourcePlay}
 * on Acoustics-tagged channels, tracks procedural {@link SoundBuffer} attachment for pause-safe
 * OpenAL buffer cleanup, and cleanly resets filters &amp; unbinds buffers on {@code stop()}/{@code destroy()}
 * so pooled OpenAL sources never leak EFX state onto vanilla Minecraft sounds.
 */
@Mixin(Channel.class)
public abstract class ChannelEfxMixin implements AcousticsChannelDuck {

    @Shadow
    @Final
    private int source;

    @Unique
    @Nullable
    private OpenAlEfxManager.EfxParams acoustics$efxParams;

    @Unique
    @Nullable
    private SoundBuffer acoustics$boundBuffer;

    @Unique
    private boolean acoustics$appliedEfx;

    @Override
    public void acoustics$prepareForPlay(@Nullable OpenAlEfxManager.EfxParams params) {
        this.acoustics$efxParams = params;
        if (params != null) {
            // Mark active strictly BEFORE Channel.play() runs so SprCoexistMixin cleanly skips SPR's
            // onPlaySound raycast/occlusion/repositioning on Acoustics explosions and cliff echoes.
            OpenAlEfxManager.markManagedPlayingSource(this.source);
        }
    }

    @Inject(method = "attachStaticBuffer(Lcom/mojang/blaze3d/audio/SoundBuffer;)V", at = @At("HEAD"))
    private void acoustics$onAttachStaticBuffer(SoundBuffer buffer, CallbackInfo ci) {
        if (this.acoustics$efxParams != null && buffer != null) {
            if (this.acoustics$boundBuffer != null && this.acoustics$boundBuffer != buffer) {
                OpenAlEfxManager.unmarkBufferBound(this.acoustics$boundBuffer);
            }
            this.acoustics$boundBuffer = buffer;
            OpenAlEfxManager.markBufferBound(buffer);
        }
    }

    @Inject(method = "play()V", at = @At("HEAD"))
    private void acoustics$onPlayHead(CallbackInfo ci) {
        if (this.acoustics$efxParams != null) {
            OpenAlEfxManager.markManagedPlayingSource(this.source);
            if (OpenAlEfxManager.applyToSourceBeforePlayOnAudioThread(this.source, this.acoustics$efxParams)) {
                this.acoustics$appliedEfx = true;
            }
        }
    }

    @Inject(method = "stop()V", at = @At("TAIL"))
    private void acoustics$onStopTail(CallbackInfo ci) {
        if (this.acoustics$boundBuffer != null && this.source != 0 && AL10.alIsSource(this.source)) {
            // Unbind static buffer immediately after alSourceStop so alDeleteBuffers never hits AL_INVALID_OPERATION
            AL10.alSourcei(this.source, AL10.AL_BUFFER, 0);
            AL10.alGetError();
        }
        acoustics$resetIfApplied();
    }

    @Inject(method = "destroy()V", at = @At("HEAD"))
    private void acoustics$onDestroy(CallbackInfo ci) {
        // Channel.destroy() deletes this.source right after HEAD, releasing any attached AL_BUFFER
        acoustics$resetIfApplied();
    }

    @Unique
    private void acoustics$resetIfApplied() {
        OpenAlEfxManager.unmarkManagedPlayingSource(this.source);
        this.acoustics$efxParams = null;
        if (this.acoustics$boundBuffer != null) {
            OpenAlEfxManager.unmarkBufferBound(this.acoustics$boundBuffer);
            this.acoustics$boundBuffer = null;
        }
        if (this.acoustics$appliedEfx) {
            this.acoustics$appliedEfx = false;
            OpenAlEfxManager.clearSourceOnAudioThread(this.source);
        }
    }
}
