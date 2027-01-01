package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.drone.DroneDrops;
import net.minecraft.world.item.ItemStack;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/**
 * Analog FPV goggles OSD (link bars, battery, telemetry, flight timer, blinking REC, and static).
 * Called from {@code HudMixin} to replace the vanilla HUD while flying or fading out after link loss.
 */
public final class FpvHud {

    private static final int OSD_WHITE = 0xFFE8E8E8;
    private static final int OSD_DIM = 0xFFB0B0B0;

    private static Component reason = Component.empty();
    private static int reasonTicks;

    private FpvHud() {
    }

    public static void flashReason(String translationKey) {
        reason = Component.translatable(translationKey);
        reasonTicks = 70;
    }

    /** Returns true if the FPV overlay took ownership of the HUD this frame. */
    public static boolean extractIfActive(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        int w = g.guiWidth();
        int h = g.guiHeight();

        if (!FpvController.active()) {
            if (reasonTicks > 0) {
                reasonTicks--;
                FpvNoiseRenderer.draw(g, w, h, Math.min(1f, reasonTicks / 40f));
                overStatic(g, mc, reason, w / 2, h / 2 - 4);
                return true;
            }
            return false;
        }

        DroneEntity drone = FpvController.drone();
        float signal = drone != null ? drone.signal() : 0f;

        float staticAlpha = (float) Math.pow(Math.max(0.0, (0.4 - signal) / 0.4), 1.5);
        if (staticAlpha > 0.02f) {
            FpvNoiseRenderer.draw(g, w, h, staticAlpha);
        }

        if (signal < 0.06f) {
            overStatic(g, mc, Component.translatable("gui.modern_warfare.fpv.no_signal"), w / 2, h / 2 - 4);
        } else if (drone != null && mc.player != null) {
            drawOsd(g, mc, drone, w, h, signal);
        }
        return true;
    }

    /** Text on a dark plate, as nobody could read it in the middle of the noise. */
    private static void overStatic(GuiGraphicsExtractor g, Minecraft mc, Component text, int x, int y) {
        int half = mc.font.width(text) / 2 + 6;
        g.fill(x - half, y - 5, x + half, y + 13, 0xD0101010);
        g.centeredText(mc.font, text, x, y, OSD_WHITE);
    }

    private static void drawOsd(GuiGraphicsExtractor g, Minecraft mc, DroneEntity drone,
                                int w, int h, float signal) {
        int cx = w / 2;
        int cy = h / 2;
        drawBrackets(g, cx, cy, 42, 12, FpvController.bellyCam() ? 0xFFFFB000 : OSD_WHITE);
        g.fill(cx - 6, cy, cx - 2, cy + 1, OSD_WHITE);
        g.fill(cx + 2, cy, cx + 6, cy + 1, OSD_WHITE);
        g.fill(cx, cy - 6, cx + 1, cy - 2, OSD_WHITE);
        g.fill(cx, cy + 2, cx + 1, cy + 6, OSD_WHITE);

        g.text(mc.font, Component.translatable(FpvController.bellyCam()
                        ? "gui.modern_warfare.fpv.camera_belly" : "gui.modern_warfare.fpv.camera_front"),
                8, 8, OSD_WHITE, true);
        if ((FpvController.sessionTicks() / 12) % 2 == 0) {
            g.fill(8, 21, 13, 26, 0xFFFF4040);
        }
        g.text(mc.font, Component.translatable("gui.modern_warfare.fpv.recording"),
                17, 20, OSD_DIM, true);

        float battery = drone.batteryCharge();
        int batteryColor = battery > 0.4f ? OSD_WHITE : battery > 0.15f ? 0xFFFFB000 : 0xFFFF5050;
        boolean lowBlink = battery <= 0.15f && (FpvController.sessionTicks() / 8) % 2 == 0;
        if (!lowBlink) {
            g.text(mc.font, Component.translatable("gui.modern_warfare.fpv.battery",
                    (int) (battery * 100)), 8, 32, batteryColor, true);
        }

        switch (drone.droneType()) {
            case BOMBER -> g.text(mc.font,
                    drone.payload() == null ? Component.translatable("gui.modern_warfare.fpv.payload_released")
                            : Component.translatable("gui.modern_warfare.fpv.payload_ready", new ItemStack(DroneDrops.item(drone.payload())).getHoverName()),
                    8, 44, drone.hasPayload() ? OSD_WHITE : OSD_DIM, true);
            case STRIKE -> g.text(mc.font, Component.translatable(drone.isArmed()
                            ? "gui.modern_warfare.fpv.armed" : "gui.modern_warfare.fpv.safe"), 8, 44,
                    drone.isArmed() ? 0xFFFF5050 : OSD_DIM, true);
            case SURVEILLANCE -> {
            }
        }

        int bars = (int) Math.ceil(signal * 5);
        int bx = w - 8 - 5 * 6;
        for (int i = 0; i < 5; i++) {
            int barH = 3 + i * 2;
            int color = i < bars ? OSD_WHITE : 0x50FFFFFF;
            g.fill(bx + i * 6, 8 + (11 - barH), bx + i * 6 + 4, 19, color);
        }
        Component lnk = Component.translatable("gui.modern_warfare.fpv.link", (int) (signal * 100));
        g.text(mc.font, lnk, w - 8 - mc.font.width(lnk), 22, OSD_DIM, true);
        String activeMode = drone.activeLinkLabel();
        int modeColor = activeMode.equals(DroneEntity.JAMMED) ? 0xFFFFB000 : activeMode.startsWith("SAT") ? 0xFF60E8FF
                : (activeMode.startsWith("RF-L") ? 0xFF70F090 : OSD_DIM);
        g.text(mc.font, activeMode, w - 8 - mc.font.width(activeMode), 33, modeColor, true);

        if (drone.hasThermalOptics()) {
            boolean flirOn = drone.isThermalEnabled();
            String thermalKey = ModernWarfareClient.THERMAL_TOGGLE_KEY.getTranslatedKeyMessage().getString();
            Component flirLabel = flirOn
                    ? Component.translatable("gui.modern_warfare.fpv.flir_on")
                    : Component.translatable("gui.modern_warfare.fpv.flir_off", thermalKey);
            g.text(mc.font, flirLabel, w - 8 - mc.font.width(flirLabel), 45, flirOn ? OSD_WHITE : OSD_DIM, true);
            if (flirOn) {
                float spotC = com.conasg.modernwarfare.mc.client.thermal.ClientThermalWorld.spotTempC();
                String spotStr = String.format(java.util.Locale.ROOT, "%+.0f°C", spotC);
                g.centeredText(mc.font, Component.literal(spotStr), cx, cy + 16, OSD_WHITE);
                if (com.conasg.modernwarfare.mc.client.thermal.ClientThermalWorld.frameParams().solarWashout() >= 0.45f) {
                    Component wash = Component.translatable("gui.modern_warfare.fpv.flir_solar_wash");
                    g.text(mc.font, wash, w - 8 - mc.font.width(wash), 56, OSD_WHITE, true);
                }
            }
        }

        int yaw = (((int) drone.getYRot()) % 360 + 360) % 360;
        Component hdg = Component.translatable("gui.modern_warfare.fpv.telemetry",
                (int) drone.getY(), String.format("%03d", yaw), Component.translatable(cardinalKey(yaw)));
        g.text(mc.font, hdg, 8, h - 16, OSD_WHITE, true);
        Component dst = Component.translatable("gui.modern_warfare.fpv.home",
                (int) mc.player.position().distanceTo(drone.position()));
        g.text(mc.font, dst, w - 8 - mc.font.width(dst), h - 16, OSD_WHITE, true);
        int seconds = FpvController.sessionTicks() / 20;
        Component t = Component.translatable("gui.modern_warfare.fpv.flight_time",
                String.format("%02d", seconds / 60), String.format("%02d", seconds % 60));
        g.centeredText(mc.font, t, w / 2, h - 16, OSD_DIM);

        if (drone.isLanding()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.fpv.landing"), cx, cy + 50, 0xFFFFB000);
        } else if (!drone.isFlying()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.fpv.motors_off",
                    mc.options.keyJump.getTranslatedKeyMessage()), cx, cy + 50, OSD_WHITE);
        }

        Component hints = Component.translatable("gui.modern_warfare.fpv.controls",
                FpvController.EXIT_KEY.getTranslatedKeyMessage(),
                FpvController.CAMERA_KEY.getTranslatedKeyMessage(),
                FpvController.LAND_KEY.getTranslatedKeyMessage(),
                Component.translatable(!drone.isResting() ? "gui.modern_warfare.fpv.land"
                        : drone.isFlying() ? "gui.modern_warfare.fpv.motors_stop" : "gui.modern_warfare.fpv.motors_start"));
        g.centeredText(mc.font, hints, w / 2, h - 28, 0x90FFFFFF);
    }

    private static void drawBrackets(GuiGraphicsExtractor g, int cx, int cy, int half, int arm, int color) {
        int t = 2;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                int x = cx + sx * half;
                int y = cy + sy * half;
                int hx = sx < 0 ? x : x - arm;
                int vy = sy < 0 ? y : y - arm;
                g.fill(hx, y, hx + arm, y + t, color);
                g.fill(x, vy, x + t, vy + arm, color);
            }
        }
    }

    private static String cardinalKey(int yawDeg) {
        String[] keys = {"south", "south_west", "west", "north_west",
                "north", "north_east", "east", "south_east"};
        return "direction.modern_warfare." + keys[((yawDeg + 22) % 360) / 45];
    }
}
