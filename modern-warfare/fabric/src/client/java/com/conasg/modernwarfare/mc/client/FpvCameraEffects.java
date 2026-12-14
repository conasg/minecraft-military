package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.DroneEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Owns the FPV camera entity switch, night-vision gamma override, and cockpit warning tones. */
final class FpvCameraEffects {
    private static final double NIGHT_GAMMA = 1.0;
    private static double savedGamma = -1;

    private FpvCameraEffects() {
    }

    static void enter(Minecraft mc, DroneEntity drone) {
        mc.setCameraEntity(drone);
        if (savedGamma < 0) {
            savedGamma = mc.options.gamma().get();
        }
        mc.options.gamma().set(NIGHT_GAMMA);
    }

    static void exit(Minecraft mc) {
        restoreGamma(mc);
        if (mc.player != null) {
            mc.setCameraEntity(mc.player);
        }
    }

    static void disconnect(Minecraft mc) {
        restoreGamma(mc);
    }

    static void beep(Minecraft mc, float pitch) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(
                SoundEvents.NOTE_BLOCK_BIT.value(), pitch, 0.4f));
    }

    private static void restoreGamma(Minecraft mc) {
        if (savedGamma >= 0) {
            mc.options.gamma().set(savedGamma);
            savedGamma = -1;
        }
    }
}
