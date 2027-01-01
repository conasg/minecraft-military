package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.medic.LastView;
import com.conasg.modernwarfare.mc.grenade.RingingPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;

/** The player's ears after a flashbang: a high ringing, while everything else goes quiet and slowly comes back. */
public final class Hearing {

    /** Of all other sounds, this much is gone at worst. */
    private static final float DULLED = 0.88f;
    /** Ticks before it sets in, so that the bang itself is still heard. */
    private static final int BANG = 5;
    private static final float RINGS = 0.34f;

    private static int left;
    private static int whole;
    private static float strength;
    private static float dull;
    /** What was last set for somebody who lies there wounded. */
    private static float deaf;
    private static boolean isRinging;

    private Hearing() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RingingPayload.TYPE, (payload, context) -> ring(payload.ticks(), payload.strength()));
    }

    static void clear() {
        left = 0;
        dull = 0;
        isRinging = false;
    }

    private static void ring(int ticks, float hard) {
        strength = left > 0 ? Math.max(strength, hard) : hard;
        left = Math.max(left, ticks);
        whole = left;
    }

    static void tick(Minecraft mc) {
        float before = dull;
        if (left > 0) {
            left--;
            int since = whole - left;
            // Quiet at first, and most of it comes back in the second half
            float fades = Mth.clamp(left / (whole * 0.6f), 0, 1);
            dull = strength * Mth.clamp((since - BANG) / 4f, dull > 0 ? dull : 0, 1) * fades;
            if (!isRinging) {
                isRinging = true;
                mc.getSoundManager().play(new Ringing());
            }
        } else {
            dull = 0;
        }
        float deafer = LastView.deafness();
        boolean changed = Math.abs(deaf - deafer) > 0.01f || (deaf > 0 && deafer <= 0);
        deaf = changed ? deafer : deaf;
        if (changed || Math.abs(before - dull) > 0.002f || (before > 0 && dull <= 0)) {
            for (SoundSource source : SoundSource.values()) {
                mc.getSoundManager().refreshCategoryVolume(source);
            }
        }
    }

    /** How loud a sound still is, from 0 to 1. */
    public static float left(SoundInstance sound) {
        return sound instanceof Ringing ? 1 : (1 - DULLED * dull) * LastView.hears(sound);
    }

    /** Inside the head: the same from every side. */
    private static final class Ringing extends AbstractTickableSoundInstance {

        Ringing() {
            super(ModernWarfareSounds.EARS_RINGING, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            looping = true;
            delay = 0;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.01f;
        }

        @Override
        public void tick() {
            volume = RINGS * dull;
            if (left <= 0) {
                isRinging = false;
                stop();
            }
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }
    }
}
