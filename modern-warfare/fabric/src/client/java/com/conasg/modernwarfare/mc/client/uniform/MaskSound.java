package com.conasg.modernwarfare.mc.client.uniform;

import com.conasg.modernwarfare.core.uniform.MaskBreath;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.uniform.CbrnItem;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;

/** The wearer's own breath in their respirator. Nobody else hears it. */
final class MaskSound {

    private static final MaskBreath BREATH = new MaskBreath();

    private MaskSound() {
    }

    static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (!mc.isPaused()) {
                tick(mc);
            }
        });
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        boolean worn = player != null && player.isAlive() && !player.isSpectator() && !player.isUnderWater()
                && CbrnItem.isRespirator(player.getItemBySlot(EquipmentSlot.HEAD));
        MaskBreath.Sound sound = BREATH.advance(worn, worn && player.isSprinting());
        if (player == null || sound == MaskBreath.Sound.NONE) {
            return;
        }
        mc.getSoundManager().play(new SimpleSoundInstance((sound == MaskBreath.Sound.IN ? ModernWarfareSounds.MASK_IN : ModernWarfareSounds.MASK_OUT).location(),
                SoundSource.PLAYERS, (float) BREATH.volume(), (float) BREATH.pitch(), player.getRandom(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }
}
