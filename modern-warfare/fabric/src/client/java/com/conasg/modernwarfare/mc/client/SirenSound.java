package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.SirenBlock;
import com.conasg.modernwarfare.mc.SirenBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.Map;

/** The wail of one air-raid siren. Like the real thing it takes a moment to spin up, and winds down slowly. */
final class SirenSound extends AbstractTickableSoundInstance {

    private static final float SPIN_UP_PER_TICK = 1f / 30f;
    private static final float WIND_DOWN_PER_TICK = 1f / 80f;
    private static final Map<BlockPos, SirenSound> PLAYING = new HashMap<>();

    private final SirenBlockEntity siren;
    /** No two sirens in a town run at quite the same speed. */
    private final float tuning;
    private float spin;

    private SirenSound(SirenBlockEntity siren) {
        super(ModernWarfareSounds.SIREN, SoundSource.BLOCKS, SoundInstance.createUnseededRandom());
        this.siren = siren;
        BlockPos pos = siren.getBlockPos();
        tuning = 1f + (Math.floorMod(pos.asLong() * 31L, 9) - 4) * 0.006f;
        looping = true;
        delay = 0;
        x = pos.getX() + 0.5;
        y = pos.getY() + 1.2;
        z = pos.getZ() + 0.5;
        turn();
    }

    static void tick(Minecraft mc) {
        PLAYING.values().removeIf(SirenSound::isStopped);
        if (mc.level == null) {
            return;
        }
        for (SirenBlockEntity siren : SirenBlockEntity.clientSirens()) {
            if (siren.getLevel() == mc.level && isWailing(siren) && !PLAYING.containsKey(siren.getBlockPos())) {
                SirenSound sound = new SirenSound(siren);
                PLAYING.put(siren.getBlockPos(), sound);
                mc.getSoundManager().play(sound);
            }
        }
    }

    static void clear() {
        PLAYING.clear();
    }

    private static boolean isWailing(SirenBlockEntity siren) {
        return !siren.isRemoved() && siren.getBlockState().getValue(SirenBlock.LIT);
    }

    @Override
    public void tick() {
        spin = isWailing(siren) ? Math.min(1f, spin + SPIN_UP_PER_TICK) : spin - WIND_DOWN_PER_TICK;
        if (spin <= 0f) {
            stop();
        } else {
            turn();
        }
    }

    private void turn() {
        pitch = tuning * (0.5f + 0.5f * spin);
        volume = ModernWarfareSounds.SIREN_VOLUME * (0.04f + 0.96f * spin);
    }
}
