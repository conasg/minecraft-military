package com.conasg.modernwarfare.mc.client.thermal;

import com.conasg.modernwarfare.core.thermal.ThermalSignatureModel;
import com.conasg.modernwarfare.mc.client.ModernWarfareClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * Minimal, authentic military HUD overlay rendered when head-mounted Thermal Goggles are flipped
 * down on foot: displays palette mode, live center-reticle spot pyrometer temperature in Celsius,
 * daytime solar washout warning when midday sunlight saturates the microbolometer, and stow hint.
 */
public final class ThermalHud {

    private static final int COL_AMBER = 0xFFFFC048;
    private static final int COL_DIM = 0xCCFFD896;
    private static final int COL_WARN = 0xFFFF6040;
    private static final int COL_RETICLE = 0xB0FFE29A;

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
        int cx = w / 2;
        int cy = h / 2;

        // Crisp subtle corner brackets around center spot pyrometer
        g.fill(cx - 10, cy - 10, cx - 5, cy - 9, COL_RETICLE);
        g.fill(cx - 10, cy - 10, cx - 9, cy - 5, COL_RETICLE);
        g.fill(cx + 6, cy - 10, cx + 11, cy - 9, COL_RETICLE);
        g.fill(cx + 10, cy - 10, cx + 11, cy - 5, COL_RETICLE);
        g.fill(cx - 10, cy + 10, cx - 5, cy + 11, COL_RETICLE);
        g.fill(cx - 10, cy + 6, cx - 9, cy + 11, COL_RETICLE);
        g.fill(cx + 6, cy + 10, cx + 11, cy + 11, COL_RETICLE);
        g.fill(cx + 10, cy + 6, cx + 11, cy + 11, COL_RETICLE);

        // Live spot pyrometer temperature just below center reticle
        float spotC = ClientThermalWorld.spotTempC();
        String spotStr = String.format(Locale.ROOT, "%+.0f°C", spotC);
        int spotCol = spotC >= 120.0f ? COL_WARN : (spotC >= 33.0f ? COL_AMBER : COL_DIM);
        g.centeredText(mc.font, Component.literal(spotStr), cx, cy + 14, spotCol);

        // Bottom-left tactical goggle status telemetry (stays clear of top-left & top-right minimaps)
        ThermalSignatureModel.SensorFrameParams frame = ClientThermalWorld.frameParams();
        int baseY = h - 30;
        if (frame.solarWashout() >= 0.45f) {
            g.text(mc.font, Component.translatable("gui.modern_warfare.thermal.solar_washout"),
                    10, baseY - 12, COL_WARN, true);
        }
        g.text(mc.font, Component.translatable("gui.modern_warfare.thermal.goggles_mode"),
                10, baseY, COL_AMBER, true);

        String ambStr = String.format(Locale.ROOT, "AMB %+.0f°C  RNG %.0f..%.0f°C",
                frame.ambientTempC(), frame.minDisplayTempC(), frame.maxDisplayTempC());
        g.text(mc.font, Component.literal(ambStr), 10, baseY + 12, COL_DIM, true);

        // Bottom-right keybind stow hint
        String keyName = ModernWarfareClient.THERMAL_TOGGLE_KEY.getTranslatedKeyMessage().getString();
        Component hint = Component.translatable("gui.modern_warfare.thermal.stow_hint", keyName);
        g.text(mc.font, hint, w - 10 - mc.font.width(hint), h - 18, COL_DIM, true);
    }
}
