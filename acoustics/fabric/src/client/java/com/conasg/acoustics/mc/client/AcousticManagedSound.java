package com.conasg.acoustics.mc.client;

import net.minecraft.client.resources.sounds.SoundInstance;

/**
 * Marker interface implemented ONLY by Acoustics' own opt-in {@link SoundInstance}s so
 * {@code SoundEngineEfxMixin} never touches vanilla footsteps, UI, or mob sounds.
 */
public interface AcousticManagedSound extends SoundInstance {

    /** Hardware EFX low-pass &amp; indoor reverb parameters for this acoustic voice. */
    OpenAlEfxManager.EfxParams acousticsEfxParams();
}
