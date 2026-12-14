package com.conasg.acoustics.mc.client;

import org.jetbrains.annotations.Nullable;

/**
 * Duck interface mixed into {@code com.mojang.blaze3d.audio.Channel} by {@code ChannelEfxMixin}
 * to prepare per-channel hardware EFX parameters strictly BEFORE {@code Channel.play()} runs on
 * the OpenAL audio thread.
 */
public interface AcousticsChannelDuck {

    /**
     * Marks this channel as Acoustics-managed and stores its immutable EFX parameters on the audio
     * thread strictly BEFORE {@code Channel.attachStaticBuffer} and {@code Channel.play()} execute.
     */
    void acoustics$prepareForPlay(@Nullable OpenAlEfxManager.EfxParams params);
}
