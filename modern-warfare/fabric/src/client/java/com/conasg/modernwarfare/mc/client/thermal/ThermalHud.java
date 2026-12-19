package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Minimal unobtrusive stow-key hint rendered when head-mounted Thermal Goggles are flipped down,
 * keeping the thermal vision view completely clean and free of camera-style overlays.
 */
public final class ThermalHud {

    private static final int COL_DIM = 0xAAFFD896;

    private ThermalHud() {
    }

    public static void renderIfActive(GuiGraphicsExtractor g) {
        if (!ThermalPostEffect.isGogglesThermalActive()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        String keyName = ModernWarfareClient.THERMAL_TOGGLE_KEY.getTranslatedKeyMessage().getString();
        Component hint = Component.translatable("gui.modern_warfare.thermal.stow_hint", keyName);
        g.text(mc.font, hint, w - 10 - mc.font.width(hint), h - 18, COL_DIM, true);
    }
}
