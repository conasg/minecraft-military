package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/**
 * Positional 3D looping M61A1 Vulcan BRRRRRRT sound attached to a firing {@link CiwsBlockEntity}.
 * Automatically cuts off and triggers the open-sky {@code ciws_tail} echo when the burst ends.
 */
public final class CiwsSoundInstance extends AbstractTickableSoundInstance {

    private final CiwsBlockEntity ciws;
    private boolean tailPlayed;

    public CiwsSoundInstance(CiwsBlockEntity ciws) {
        super(ModernWarfareSounds.CIWS_FIRE, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.ciws = ciws;
        this.looping = true;
        this.delay = 0;
        this.volume = 1.65f;
        this.pitch = 1.0f;
        this.x = ciws.getBlockPos().getX() + 0.5;
        this.y = ciws.getBlockPos().getY() + 1.2;
        this.z = ciws.getBlockPos().getZ() + 0.5;
    }

    @Override
    public void tick() {
        if (ciws.isRemoved() || !ciws.isFiring()) {
            stop();
            if (!tailPlayed) {
                tailPlayed = true;
                Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(
                        ModernWarfareSounds.CIWS_TAIL, SoundSource.BLOCKS,
                        1.55f, 1.0f, SoundInstance.createUnseededRandom(),
                        this.x, this.y, this.z));
            }
            return;
        }
        // Subtle mechanical RPM shimmer so long bursts feel alive
        this.pitch = 0.985f + (float) (Math.sin(System.currentTimeMillis() * 0.017) * 0.015);
    }
}
