package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.mc.client.gun.GunHands;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Minimal unobtrusive ENVG-B control hint and transient mode/gain toast rendered when head-mounted
 * ENVG-B goggles are flipped down, keeping the view clean and free of camera-style overlays.
 */
public final class ThermalHud {

    private static final int COL_HINT = 0x99D8E8F4;
    private static final int COL_TOAST_THERMAL = 0xEEFF9C38;
    private static final int COL_TOAST_NVG = 0xEEDCF0FF;

    private ThermalHud() {
    }

    public static void renderIfActive(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (!EnvgState.isActive(mc)) {
            return;
        }
        int w = g.guiWidth();
        // Above the rounds of a gun, which are in the same corner
        int h = g.guiHeight() - (GunHands.held() == null ? 0 : 26);
        String stowKey = ModernWarfareClient.THERMAL_TOGGLE_KEY.getTranslatedKeyMessage().getString();
        String modeKey = ModernWarfareClient.ENVG_THERMAL_MODE_KEY.getTranslatedKeyMessage().getString();
        String gainDownKey = ModernWarfareClient.ENVG_GAIN_DOWN_KEY.getTranslatedKeyMessage().getString();
        String gainUpKey = ModernWarfareClient.ENVG_GAIN_UP_KEY.getTranslatedKeyMessage().getString();
        Component hint = Component.translatable(
                "gui.modern_warfare.thermal.envg_hint", stowKey, modeKey, gainDownKey, gainUpKey);
        g.text(mc.font, hint, w - 10 - mc.font.width(hint), h - 18, COL_HINT, true);

        String toast = EnvgState.activeToast();
        if (!toast.isEmpty()) {
            int col = EnvgState.mode() == EnvgState.Mode.ENVG_OUTLINE ? COL_TOAST_THERMAL : COL_TOAST_NVG;
            g.text(mc.font, toast, w - 10 - mc.font.width(toast), h - 30, col, true);
        }
    }
}
