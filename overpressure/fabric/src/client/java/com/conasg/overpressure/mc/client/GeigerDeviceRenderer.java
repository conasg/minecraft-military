package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

import java.util.Locale;

/**
 * Renders the Overpressure Geiger Counter as a true 3D handheld tactical dosimeter in first-person
 * (both main hand and offhand) featuring:
 * <ul>
 *   <li>Chunky yellow/charcoal military housing with 3D thickness, rubberized bumpers, tactile buttons,
 *       speaker grille, and side-mounted metallic GM detector tube.</li>
 *   <li>Live fullbright glowing status LED dome (green -> amber -> flashing red -> critical strobe).</li>
 *   <li>Live 128x128 backlit LCD display ({@link DynamicTexture}) showing real-time SI dose rate,
 *       logarithmic 16-bar meter, rotating 360-degree directional hotspot compass, distance &amp; elevation,
 *       CBRN shielding status, and animated flashing DANGER / CRITICAL warning banners.</li>
 * </ul>
 */
public final class GeigerDeviceRenderer {

    private static final int SCREEN_SIZE = 128;
    private static final Identifier SCREEN_TEX_ID = Overpressure.id("dynamic/geiger_screen");
    private static final Identifier SOLID_TEX_ID = Overpressure.id("dynamic/geiger_solid");

    private static DynamicTexture screenTexture;
    private static NativeImage screenImage;
    private static boolean registered = false;
    private static long lastUploadMs = 0L;

    private GeigerDeviceRenderer() {}

    public static void ensureRegistered() {
        if (registered) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.getTextureManager() == null) {
            return;
        }
        registered = true;

        // 4x4 pure-white texture for crisp solid-colored 3D chassis panels under RenderTypes.text(...)
        NativeImage solid = new NativeImage(NativeImage.Format.RGBA, 4, 4, false);
        for (int y = 0; y < 4; y++) {
            for (int x = 0; x < 4; x++) {
                solid.setPixel(x, y, 0xFFFFFFFF);
            }
        }
        mc.getTextureManager().register(SOLID_TEX_ID, new DynamicTexture(() -> "overpressure_geiger_solid", solid));

        screenImage = new NativeImage(NativeImage.Format.RGBA, SCREEN_SIZE, SCREEN_SIZE, false);
        screenTexture = new DynamicTexture(() -> "overpressure_geiger_screen", screenImage);
        mc.getTextureManager().register(SCREEN_TEX_ID, screenTexture);
    }

    /**
     * Submits the 3D handheld Geiger Counter device into the first-person hand {@link PoseStack}.
     * Called from {@code FirstPersonHandsAndItemsRendererMixin} right after positioning the holding arm.
     */
    public static void submitFirstPersonDevice(
            PoseStack poseStack,
            SubmitNodeCollector collector,
            int packedLight,
            HumanoidArm arm,
            float equipProgress,
            float swingProgress) {

        ensureRegistered();
        if (!registered || screenTexture == null) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        long nowMs = System.currentTimeMillis();

        // Update the 128x128 live LCD bitmap at ~20 Hz (zero stutter, instant yaw & click responsiveness)
        if (player != null && (nowMs - lastUploadMs) >= 45L) {
            lastUploadMs = nowMs;
            renderLcdPixels(screenImage, player, nowMs);
            screenTexture.upload();
        }

        float sign = (arm == HumanoidArm.RIGHT) ? 1.0f : -1.0f;

        poseStack.pushPose();
        // Ergonomic handheld position: clearly readable in lower-side view without blocking the center crosshair
        poseStack.translate(sign * 0.42f, -0.22f + equipProgress * -1.05f, -0.74f);

        // Smooth vanilla swing response
        float sq = Mth.sqrt(swingProgress);
        float sPi = Mth.sin(sq * (float) Math.PI);
        float s2Pi = Mth.sin(sq * ((float) Math.PI * 2.0f));
        poseStack.translate(sign * (-0.32f * sPi), 0.25f * s2Pi - 0.18f * sPi, -0.18f * Mth.sin(swingProgress * (float) Math.PI));
        poseStack.rotateDegrees(Axis.XP, -28.0f * sPi);
        poseStack.rotateDegrees(Axis.YP, sign * (-18.0f * sPi));

        // Tilt device comfortably inward toward the player's eyes so the LCD screen reads cleanly head-on
        poseStack.rotateDegrees(Axis.YP, sign * -18.0f);
        poseStack.rotateDegrees(Axis.XP, -9.0f);
        poseStack.rotateDegrees(Axis.ZP, sign * 3.0f);

        // Dimensions (in local first-person meters)
        final float w = 0.34f;
        final float h = 0.45f;
        final float d = 0.082f;
        final float hw = w * 0.5f;
        final float hh = h * 0.5f;
        final float hd = d * 0.5f;

        // Compute live physical LED dome color
        float geig = ClientRadiationState.geigerUSvH();
        float exp = ClientRadiationState.exposedUSvH();
        float hazard = Math.max(geig, exp);
        boolean critical = hazard >= 5_000.0f;
        boolean danger = hazard >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H;
        boolean elevated = hazard >= 50.0f;
        boolean clickPulse = ClientRadiationState.isClickPulseActive();

        int ledArgb;
        if (critical) {
            boolean strobe = ((nowMs / 110L) & 1L) == 0L;
            ledArgb = strobe ? 0xFFFF2424 : 0xFFFFE0D8;
        } else if (danger) {
            boolean flash = ((nowMs / 210L) & 1L) == 0L;
            ledArgb = flash ? 0xFFFF4218 : 0xFF6B1408;
        } else if (elevated) {
            boolean pulse = clickPulse || ((nowMs / 420L) & 1L) == 0L;
            ledArgb = pulse ? 0xFFFFBF20 : 0xFF6E4B0A;
        } else {
            ledArgb = clickPulse ? 0xFF52FF7E : 0xFF1D8C42;
        }

        RenderType solidType = RenderTypes.text(SOLID_TEX_ID);
        RenderType screenType = RenderTypes.text(SCREEN_TEX_ID);

        // 1. Ambient-lit 3D tactical housing + side GM detector probe + tactile controls
        collector.submitCustomGeometry(poseStack, solidType, (entry, vc) -> {
            // Main rugged yellow-ochre military chassis
            emitBox(vc, entry, -hw, -hh, -hd, hw, hh, hd, 0xFFD9A626, packedLight);

            // Top & bottom dark charcoal protective rubber bumpers
            emitBox(vc, entry, -hw - 0.008f, hh - 0.036f, -hd - 0.005f, hw + 0.008f, hh + 0.006f, hd + 0.005f, 0xFF2B2E33, packedLight);
            emitBox(vc, entry, -hw - 0.008f, -hh - 0.006f, -hd - 0.005f, hw + 0.008f, -hh + 0.052f, hd + 0.005f, 0xFF2B2E33, packedLight);

            // Left & right side rubber grip rails
            emitBox(vc, entry, -hw - 0.007f, -hh + 0.04f, -hd + 0.006f, -hw + 0.005f, hh - 0.03f, hd - 0.006f, 0xFF26292E, packedLight);
            emitBox(vc, entry, hw - 0.005f, -hh + 0.04f, -hd + 0.006f, hw + 0.007f, hh - 0.03f, hd - 0.006f, 0xFF26292E, packedLight);

            // Recessed dark gunmetal screen bezel frame on front face
            emitFrontRect(vc, entry, -hw + 0.022f, -hh + 0.132f, hw - 0.022f, hh - 0.046f, hd + 0.0015f, 0xFF15181B, packedLight);

            // Front lower panel: dark speaker grille strip + louvers
            emitFrontRect(vc, entry, -hw + 0.026f, -hh + 0.062f, 0.015f, -hh + 0.118f, hd + 0.0015f, 0xFF23262A, packedLight);
            for (int s = 0; s < 4; s++) {
                float sy = -hh + 0.070f + s * 0.012f;
                emitFrontRect(vc, entry, -hw + 0.034f, sy, 0.007f, sy + 0.005f, hd + 0.0022f, 0xFF0E1012, packedLight);
            }

            // Front tactile buttons (right side below screen): red power/alarm button + 2 dark gray control switches
            emitBox(vc, entry, 0.034f, -hh + 0.072f, hd, 0.076f, -hh + 0.110f, hd + 0.009f, 0xFFB82B24, packedLight);
            emitBox(vc, entry, 0.090f, -hh + 0.072f, hd, 0.136f, -hh + 0.088f, hd + 0.007f, 0xFF3A3E45, packedLight);
            emitBox(vc, entry, 0.090f, -hh + 0.094f, hd, 0.136f, -hh + 0.110f, hd + 0.007f, 0xFF3A3E45, packedLight);

            // Side-mounted metallic GM detector wand/probe clipped to outer edge!
            float px0 = sign > 0 ? (hw + 0.008f) : (-hw - 0.056f);
            float px1 = sign > 0 ? (hw + 0.056f) : (-hw - 0.008f);
            // Probe mounting clips
            emitBox(vc, entry, Math.min(px0, sign * hw), 0.06f, -0.020f, Math.max(px1, sign * hw), 0.085f, 0.020f, 0xFF23262A, packedLight);
            emitBox(vc, entry, Math.min(px0, sign * hw), -0.10f, -0.020f, Math.max(px1, sign * hw), -0.075f, 0.020f, 0xFF23262A, packedLight);
            // Metallic GM cylinder body
            emitBox(vc, entry, px0, -hh + 0.03f, -0.024f, px1, hh + 0.045f, 0.024f, 0xFF7D858E, packedLight);
            // Dark intake sensor window on GM tube
            emitBox(vc, entry, px0 - 0.001f, -0.04f, -0.015f, px1 + 0.001f, 0.12f, 0.015f, 0xFF1D2024, packedLight);
            // Yellow protective top cap on GM tube
            emitBox(vc, entry, px0 - 0.002f, hh + 0.045f, -0.026f, px1 + 0.002f, hh + 0.066f, 0.026f, 0xFFD9A626, packedLight);

            // Top LED metallic collar
            emitBox(vc, entry, hw - 0.075f, hh + 0.006f, -0.018f, hw - 0.033f, hh + 0.016f, 0.018f, 0xFF363A40, packedLight);
        });

        // 2. Fullbright glowing physical LED dome on top of the casing (glows vividly in dark caves!)
        final int finalLed = ledArgb;
        collector.submitCustomGeometry(poseStack, solidType, (entry, vc) ->
                emitBox(vc, entry, hw - 0.070f, hh + 0.016f, -0.014f, hw - 0.038f, hh + 0.036f, 0.014f,
                        finalLed, LightCoordsUtil.FULL_BRIGHT));

        // 3. Fullbright live 128x128 backlit LCD screen inset cleanly into the front bezel
        collector.submitCustomGeometry(poseStack, screenType, (entry, vc) -> {
            float sx0 = -hw + 0.030f;
            float sy0 = -hh + 0.140f;
            float sx1 = hw - 0.030f;
            float sy1 = hh - 0.054f;
            float sz = hd + 0.0030f;
            vc.addVertex(entry, sx0, sy0, sz).setColor(0xFFFFFFFF).setUv(0.0f, 1.0f).setLight(LightCoordsUtil.FULL_BRIGHT);
            vc.addVertex(entry, sx1, sy0, sz).setColor(0xFFFFFFFF).setUv(1.0f, 1.0f).setLight(LightCoordsUtil.FULL_BRIGHT);
            vc.addVertex(entry, sx1, sy1, sz).setColor(0xFFFFFFFF).setUv(1.0f, 0.0f).setLight(LightCoordsUtil.FULL_BRIGHT);
            vc.addVertex(entry, sx0, sy1, sz).setColor(0xFFFFFFFF).setUv(0.0f, 0.0f).setLight(LightCoordsUtil.FULL_BRIGHT);
        });

        poseStack.popPose();
    }

    // =========================================================================
    // Live 128x128 Backlit LCD Pixel Rasterizer
    // =========================================================================

    private static void renderLcdPixels(NativeImage img, Player player, long nowMs) {
        float geig = Math.max(OverpressureRadiation.BACKGROUND_USV_H, ClientRadiationState.geigerUSvH());
        float exp = ClientRadiationState.exposedUSvH();
        float hazard = Math.max(geig, exp);

        boolean critical = hazard >= 5_000.0f;
        boolean danger = hazard >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H;
        boolean elevated = hazard >= 50.0f;
        boolean flashFast = ((nowMs / 150L) & 1L) == 0L;
        boolean flashMed = ((nowMs / 320L) & 1L) == 0L;
        boolean clickPulse = ClientRadiationState.isClickPulseActive();

        // Dark backlit military LCD background (subtle red/amber tint shift under danger!)
        int bgCol = critical ? 0xFF1A090B : (danger ? 0xFF1A100A : 0xFF0C1812);
        int borderCol = critical ? 0xFF5A1818 : (danger ? 0xFF5A3214 : 0xFF1E3A2B);
        fillRect(img, 0, 0, SCREEN_SIZE, SCREEN_SIZE, bgCol);
        drawRectOutline(img, 0, 0, SCREEN_SIZE, SCREEN_SIZE, borderCol);

        // --- 1. TOP STATUS / DANGER HEADER BANNER (y = 2..17) ---
        if (critical) {
            int hdrBg = flashFast ? 0xFFD81818 : 0xFF4C0808;
            int hdrFg = flashFast ? 0xFFFFFFFF : 0xFFFF5A5A;
            fillRect(img, 2, 2, 124, 15, hdrBg);
            drawTextCentered(img, 64, 6, "! CRITICAL !", hdrFg, 1);
        } else if (danger) {
            int hdrBg = flashMed ? 0xFFD84A10 : 0xFF4A1B08;
            int hdrFg = flashMed ? 0xFFFFFFFF : 0xFFFF9850;
            fillRect(img, 2, 2, 124, 15, hdrBg);
            drawTextCentered(img, 64, 6, "!! DANGER !!", hdrFg, 1);
        } else if (elevated) {
            fillRect(img, 2, 2, 124, 15, 0xFF42300A);
            drawText(img, 6, 6, "OP-GM4", 0xFF9FB89E, 1);
            drawText(img, 62, 6, "ELEVATED", 0xFFFFCC33, 1);
        } else {
            fillRect(img, 2, 2, 124, 15, 0xFF132A1E);
            drawText(img, 6, 6, "OP-GM4", 0xFF72B886, 1);
            drawText(img, 74, 6, "SAFE", 0xFF48E878, 1);
            // Tiny click-synced activity pip in top-right corner
            fillRect(img, 114, 6, 6, 6, clickPulse ? 0xFF7CFF9E : 0xFF1E4A2E);
        }

        // --- 2. HUGE DIGITAL DOSE-RATE READOUT (y = 21..46) ---
        String numStr;
        String unitStr;
        if (geig >= 1_000_000.0f) {
            numStr = String.format(Locale.ROOT, "%.2f", geig / 1_000_000.0f);
            unitStr = "Sv/h";
        } else if (geig >= 1_000.0f) {
            float msv = geig / 1_000.0f;
            numStr = msv >= 100.0f ? String.format(Locale.ROOT, "%.0f", msv)
                    : (msv >= 10.0f ? String.format(Locale.ROOT, "%.1f", msv) : String.format(Locale.ROOT, "%.2f", msv));
            unitStr = "mSv/h";
        } else {
            numStr = geig >= 100.0f ? String.format(Locale.ROOT, "%.0f", geig)
                    : (geig >= 10.0f ? String.format(Locale.ROOT, "%.1f", geig) : String.format(Locale.ROOT, "%.2f", geig));
            unitStr = "uSv/h";
        }

        int numCol = critical ? 0xFFFF4040 : (danger ? 0xFFFF9636 : (elevated ? 0xFFFFD84A : 0xFF8CFF9A));
        int unitCol = critical ? 0xFFFF8888 : (danger ? 0xFFFFC080 : 0xFF68B87E);

        // Recessed readout box
        fillRect(img, 4, 20, 120, 26, 0xFF07100B);
        drawRectOutline(img, 4, 20, 120, 26, borderCol);
        drawText(img, 8, 26, numStr, numCol, 2);
        drawText(img, 120 - unitStr.length() * 6, 34, unitStr, unitCol, 1);

        // --- 3. 16-SEGMENT LOGARITHMIC BAR METER (y = 50..60) ---
        // Maps 0.1 µSv/h (log=-1) -> 0 bars up to 1 Sv/h (log=6) -> 16 bars
        double logVal = Math.log10(Math.max(0.1, geig));
        float barNorm = (float) Math.max(0.0, Math.min(1.0, (logVal + 1.0) / 6.2));
        int litBars = Math.round(barNorm * 16.0f);
        if (clickPulse && litBars < 16 && geig >= 1.0f) {
            litBars = Math.min(16, litBars + 1);
        }
        for (int b = 0; b < 16; b++) {
            int bx = 5 + b * 7 + (b / 4); // subtle grouping every 4 bars
            int onCol = b < 6 ? 0xFF3EE674 : (b < 10 ? 0xFFFFCC29 : (b < 13 ? 0xFFFF7A18 : 0xFFFF2828));
            int offCol = b < 6 ? 0xFF12281A : (b < 10 ? 0xFF282210 : 0xFF2A1412);
            fillRect(img, bx, 50, 6, 9, b < litBars ? onCol : offCol);
        }

        // Divider line
        fillRect(img, 4, 62, 120, 1, borderCol);

        // --- 4. DIRECTIONAL COMPASS DIAL (left) + TELEMETRY PANEL (right) (y = 66..111) ---
        final int cx = 27;
        final int cy = 88;
        final int rad = 20;
        drawCircle(img, cx, cy, rad, borderCol);
        drawCircle(img, cx, cy, rad - 1, 0xFF102218);
        // Cardinal compass ticks
        fillRect(img, cx, cy - rad + 1, 1, 3, 0xFF4A785E);
        fillRect(img, cx, cy + rad - 3, 1, 3, 0xFF4A785E);
        fillRect(img, cx - rad + 1, cy, 3, 1, 0xFF4A785E);
        fillRect(img, cx + rad - 3, cy, 3, 1, 0xFF4A785E);

        boolean hasHot = ClientRadiationState.hasHotspot() && geig >= 2.0f;
        boolean carriedOnly = !hasHot && geig >= 5.0f;

        String distLine = "---";
        String elevLine = "CLEAR";
        int elevCol = 0xFF609A74;

        if (hasHot) {
            double dx = (ClientRadiationState.hotX() + 0.5) - player.getX();
            double dy = (ClientRadiationState.hotY() + 0.5) - player.getEyeY();
            double dz = (ClientRadiationState.hotZ() + 0.5) - player.getZ();
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            double horiz = Math.hypot(dx, dz);

            distLine = dist < 10.0 ? String.format(Locale.ROOT, "%.1fM", dist)
                    : String.format(Locale.ROOT, "%.0fM", dist);
            if (dy > 1.8) {
                elevLine = "▲ ABOVE";
                elevCol = 0xFF7CE0FF;
            } else if (dy < -1.8) {
                elevLine = "▼ BELOW";
                elevCol = 0xFFFFC860;
            } else {
                elevLine = "= LEVEL";
                elevCol = 0xFF7CF096;
            }

            int arrowCol = critical ? 0xFFFF3838 : (danger ? 0xFFFF9830 : 0xFF56FF88);
            if (horiz < 1.15) {
                // Directly above/below/underfoot: draw glowing target ring!
                drawCircle(img, cx, cy, 8, arrowCol);
                drawCircle(img, cx, cy, 4, arrowCol);
                fillRect(img, cx - 1, cy - 1, 3, 3, 0xFFFFFFFF);
            } else {
                // Project world (dx, dz) into player's camera forward/right frame:
                //   forward = (-sin(yaw), +cos(yaw)) -> UP (-Y on dial)
                //   right   = (-cos(yaw), -sin(yaw)) -> RIGHT (+X on dial)
                double yawRad = Math.toRadians(player.getYRot());
                double sinY = Math.sin(yawRad);
                double cosY = Math.cos(yawRad);
                double fwdDot = dx * (-sinY) + dz * cosY;
                double rightDot = dx * (-cosY) + dz * (-sinY);
                double len = Math.hypot(fwdDot, rightDot);
                double ax = rightDot / len;
                double ay = -fwdDot / len; // -Y is UP on screen!

                drawCompassArrow(img, cx, cy, ax, ay, rad - 4, arrowCol);
            }
        } else if (carriedOnly) {
            distLine = "PACK";
            elevLine = "IN INV!";
            elevCol = 0xFFFFAA30;
            int ringCol = flashMed ? 0xFFFF5030 : 0xFFFFB830;
            drawCircle(img, cx, cy, 11, ringCol);
            drawCircle(img, cx, cy, 6, ringCol);
            fillRect(img, cx - 1, cy - 1, 3, 3, 0xFFFFFFFF);
        } else {
            // Idle clean radar center dot
            fillRect(img, cx - 1, cy - 1, 3, 3, 0xFF2D6644);
        }

        // Right telemetry stack (x = 54..124)
        drawText(img, 54, 68, "DIST", 0xFF6B8E78, 1);
        drawText(img, 84, 68, distLine, hasHot || carriedOnly ? 0xFFE8FFF0 : 0xFF4B6E58, 1);

        drawText(img, 54, 81, elevLine, elevCol, 1);

        // Personal biological safety / CBRN shielding status line
        String statusStr;
        int statusCol;
        if (geig >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H
                && exp < OverpressureRadiation.DAMAGE_THRESHOLD_USV_H) {
            statusStr = "SHIELDED";
            statusCol = 0xFF5CE6FF;
        } else if (exp >= 5_000.0f) {
            statusStr = "LETHAL!";
            statusCol = flashFast ? 0xFFFFFFFF : 0xFFFF3636;
        } else if (exp >= OverpressureRadiation.DAMAGE_THRESHOLD_USV_H) {
            statusStr = "HAZARD!";
            statusCol = flashMed ? 0xFFFFB038 : 0xFFFF4A28;
        } else if (geig >= 5.0f) {
            statusStr = "DETECTED";
            statusCol = 0xFFFFD448;
        } else {
            statusStr = "BG CLEAN";
            statusCol = 0xFF52B870;
        }
        drawText(img, 54, 96, statusStr, statusCol, 1);

        // --- 5. BOTTOM HAZARD WARNING FOOTER STRIP (y = 113..125) ---
        if (danger || critical) {
            int stripeA = critical ? 0xFFD01818 : 0xFFD8A018;
            int stripeB = 0xFF161414;
            int animShift = (int) ((nowMs / 90L) % 8L);
            for (int y = 113; y < 126; y++) {
                for (int x = 2; x < 126; x++) {
                    boolean isStripe = (((x + y + animShift) / 4) & 1) == 0;
                    img.setPixel(x, y, isStripe ? stripeA : stripeB);
                }
            }
            // Centered dark pill over chevrons so warning text pops crisply
            fillRect(img, 24, 114, 80, 11, 0xFF100C0C);
            drawTextCentered(img, 64, 116, critical ? "EVACUATE!" : "CBRN REQ!",
                    critical ? 0xFFFF5050 : 0xFFFFD84A, 1);
        } else {
            fillRect(img, 2, 113, 124, 13, 0xFF0E1D15);
            drawText(img, 7, 116, "GM-TUBE OK", 0xFF4F8866, 1);
            // Live click pulse bar on bottom right
            int pipCol = clickPulse ? 0xFF7AFF9C : 0xFF1B3A28;
            fillRect(img, 96, 117, 24, 5, pipCol);
        }
    }

    // =========================================================================
    // 2D Pixel-Art Primitives & Crisp 5x7 Bitmap Font
    // =========================================================================

    private static void drawCompassArrow(NativeImage img, int cx, int cy, double ax, double ay, int length, int color) {
        int tipX = cx + (int) Math.round(ax * length);
        int tipY = cy + (int) Math.round(ay * length);
        int tailX = cx - (int) Math.round(ax * (length * 0.55));
        int tailY = cy - (int) Math.round(ay * (length * 0.55));

        // Thick bright shaft
        drawThickLine(img, tailX, tailY, tipX, tipY, color);

        // Crisp triangular arrowhead
        double px = -ay;
        double py = ax;
        int baseX = cx + (int) Math.round(ax * (length - 6.5));
        int baseY = cy + (int) Math.round(ay * (length - 6.5));
        int leftX = baseX + (int) Math.round(px * 5.0);
        int leftY = baseY + (int) Math.round(py * 5.0);
        int rightX = baseX - (int) Math.round(px * 5.0);
        int rightY = baseY - (int) Math.round(py * 5.0);

        drawThickLine(img, tipX, tipY, leftX, leftY, 0xFFFFFFFF);
        drawThickLine(img, tipX, tipY, rightX, rightY, 0xFFFFFFFF);
        drawLine(img, leftX, leftY, rightX, rightY, color);
        // Center pivot dot
        fillRect(img, cx - 1, cy - 1, 3, 3, 0xFFFFFFFF);
    }

    private static void drawThickLine(NativeImage img, int x0, int y0, int x1, int y1, int col) {
        drawLine(img, x0, y0, x1, y1, col);
        drawLine(img, x0 + 1, y0, x1 + 1, y1, col);
        drawLine(img, x0, y0 + 1, x1, y1 + 1, col);
    }

    private static void drawLine(NativeImage img, int x0, int y0, int x1, int y1, int col) {
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        while (true) {
            setPixelSafe(img, x0, y0, col);
            if (x0 == x1 && y0 == y1) break;
            int e2 = err * 2;
            if (e2 > -dy) { err -= dy; x0 += sx; }
            if (e2 < dx) { err += dx; y0 += sy; }
        }
    }

    private static void drawCircle(NativeImage img, int cx, int cy, int r, int col) {
        int steps = Math.max(24, r * 6);
        for (int i = 0; i < steps; i++) {
            double a = (i * 2.0 * Math.PI) / steps;
            int x = cx + (int) Math.round(Math.cos(a) * r);
            int y = cy + (int) Math.round(Math.sin(a) * r);
            setPixelSafe(img, x, y, col);
        }
    }

    private static void fillRect(NativeImage img, int x, int y, int w, int h, int col) {
        int x1 = Math.min(SCREEN_SIZE, x + w);
        int y1 = Math.min(SCREEN_SIZE, y + h);
        for (int py = Math.max(0, y); py < y1; py++) {
            for (int px = Math.max(0, x); px < x1; px++) {
                img.setPixel(px, py, col);
            }
        }
    }

    private static void drawRectOutline(NativeImage img, int x, int y, int w, int h, int col) {
        fillRect(img, x, y, w, 1, col);
        fillRect(img, x, y + h - 1, w, 1, col);
        fillRect(img, x, y, 1, h, col);
        fillRect(img, x + w - 1, y, 1, h, col);
    }

    private static void setPixelSafe(NativeImage img, int x, int y, int col) {
        if (x >= 0 && x < SCREEN_SIZE && y >= 0 && y < SCREEN_SIZE) {
            img.setPixel(x, y, col);
        }
    }

    private static void drawTextCentered(NativeImage img, int centerX, int y, String text, int col, int scale) {
        int totalW = text.length() * 6 * scale - scale;
        drawText(img, centerX - totalW / 2, y, text, col, scale);
    }

    private static void drawText(NativeImage img, int x, int y, String text, int col, int scale) {
        int cx = x;
        for (int i = 0; i < text.length(); i++) {
            byte[] glyph = glyph5x7(text.charAt(i));
            if (glyph != null) {
                for (int row = 0; row < 7; row++) {
                    int bits = glyph[row];
                    for (int colBit = 0; colBit < 5; colBit++) {
                        if ((bits & (1 << (4 - colBit))) != 0) {
                            fillRect(img, cx + colBit * scale, y + row * scale, scale, scale, col);
                        }
                    }
                }
            }
            cx += 6 * scale;
        }
    }

    /** Crisp 5x7 monochrome LCD bitmap font covering digits, uppercase, units, and tactical symbols. */
    private static byte[] glyph5x7(char ch) {
        return switch (ch) {
            case '0' -> new byte[]{0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E};
            case '1' -> new byte[]{0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E};
            case '2' -> new byte[]{0x0E, 0x11, 0x01, 0x06, 0x08, 0x10, 0x1F};
            case '3' -> new byte[]{0x1E, 0x01, 0x01, 0x0E, 0x01, 0x01, 0x1E};
            case '4' -> new byte[]{0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02};
            case '5' -> new byte[]{0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E};
            case '6' -> new byte[]{0x0E, 0x10, 0x1E, 0x11, 0x11, 0x11, 0x0E};
            case '7' -> new byte[]{0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08};
            case '8' -> new byte[]{0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E};
            case '9' -> new byte[]{0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C};
            case 'A' -> new byte[]{0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11};
            case 'B' -> new byte[]{0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E};
            case 'C' -> new byte[]{0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E};
            case 'D' -> new byte[]{0x1C, 0x12, 0x11, 0x11, 0x11, 0x12, 0x1C};
            case 'E' -> new byte[]{0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F};
            case 'F' -> new byte[]{0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x10};
            case 'G' -> new byte[]{0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F};
            case 'H' -> new byte[]{0x11, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11};
            case 'I' -> new byte[]{0x0E, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E};
            case 'K' -> new byte[]{0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11};
            case 'L' -> new byte[]{0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F};
            case 'M' -> new byte[]{0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11};
            case 'N' -> new byte[]{0x11, 0x19, 0x15, 0x13, 0x11, 0x11, 0x11};
            case 'O' -> new byte[]{0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E};
            case 'P' -> new byte[]{0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10};
            case 'Q' -> new byte[]{0x0E, 0x11, 0x11, 0x11, 0x15, 0x12, 0x0D};
            case 'R' -> new byte[]{0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11};
            case 'S' -> new byte[]{0x0F, 0x10, 0x10, 0x0E, 0x01, 0x01, 0x1E};
            case 'T' -> new byte[]{0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04};
            case 'U' -> new byte[]{0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E};
            case 'V' -> new byte[]{0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04};
            case 'W' -> new byte[]{0x11, 0x11, 0x11, 0x15, 0x15, 0x1B, 0x11};
            case 'X' -> new byte[]{0x11, 0x11, 0x0A, 0x04, 0x0A, 0x11, 0x11};
            case 'Y' -> new byte[]{0x11, 0x11, 0x0A, 0x04, 0x04, 0x04, 0x04};
            case 'Z' -> new byte[]{0x1F, 0x01, 0x02, 0x04, 0x08, 0x10, 0x1F};
            // Lowercase SI unit glyphs (u, m, h, v)
            case 'u' -> new byte[]{0x00, 0x00, 0x11, 0x11, 0x11, 0x1E, 0x10}; // crisp micro µ!
            case 'm' -> new byte[]{0x00, 0x00, 0x1A, 0x15, 0x15, 0x15, 0x11};
            case 'h' -> new byte[]{0x10, 0x10, 0x16, 0x19, 0x11, 0x11, 0x11};
            case 'v' -> new byte[]{0x00, 0x00, 0x11, 0x11, 0x11, 0x0A, 0x04};
            case '.' -> new byte[]{0x00, 0x00, 0x00, 0x00, 0x00, 0x0C, 0x0C};
            case ':' -> new byte[]{0x00, 0x0C, 0x0C, 0x00, 0x0C, 0x0C, 0x00};
            case '-' -> new byte[]{0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00};
            case '=' -> new byte[]{0x00, 0x00, 0x1F, 0x00, 0x1F, 0x00, 0x00};
            case '/' -> new byte[]{0x01, 0x02, 0x02, 0x04, 0x08, 0x08, 0x10};
            case '!' -> new byte[]{0x04, 0x04, 0x04, 0x04, 0x04, 0x00, 0x04};
            case '^', '▲' -> new byte[]{0x04, 0x0E, 0x1F, 0x04, 0x04, 0x04, 0x00};
            case '▼' -> new byte[]{0x00, 0x04, 0x04, 0x04, 0x1F, 0x0E, 0x04};
            default -> null;
        };
    }

    // =========================================================================
    // 3D Box & Quad Geometry Builders (RenderTypes.text compatible)
    // =========================================================================

    private static void emitBox(
            VertexConsumer vc, PoseStack.Pose entry,
            float x0, float y0, float z0, float x1, float y1, float z1,
            int argb, int light) {
        int frontCol = shadeArgb(argb, 0.96f);
        int backCol = shadeArgb(argb, 0.65f);
        int topCol = shadeArgb(argb, 1.00f);
        int botCol = shadeArgb(argb, 0.58f);
        int sideCol = shadeArgb(argb, 0.78f);

        // Front (+Z)
        emitQuad(vc, entry, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, frontCol, light);
        // Back (-Z)
        emitQuad(vc, entry, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, backCol, light);
        // Top (+Y)
        emitQuad(vc, entry, x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, topCol, light);
        // Bottom (-Y)
        emitQuad(vc, entry, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, botCol, light);
        // Right (+X)
        emitQuad(vc, entry, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, sideCol, light);
        // Left (-X)
        emitQuad(vc, entry, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, sideCol, light);
    }

    private static void emitFrontRect(
            VertexConsumer vc, PoseStack.Pose entry,
            float x0, float y0, float x1, float y1, float z,
            int argb, int light) {
        emitQuad(vc, entry, x0, y0, z, x1, y0, z, x1, y1, z, x0, y1, z, argb, light);
    }

    private static void emitQuad(
            VertexConsumer vc, PoseStack.Pose entry,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            int argb, int light) {
        vc.addVertex(entry, x0, y0, z0).setColor(argb).setUv(0.5f, 0.5f).setLight(light);
        vc.addVertex(entry, x1, y1, z1).setColor(argb).setUv(0.5f, 0.5f).setLight(light);
        vc.addVertex(entry, x2, y2, z2).setColor(argb).setUv(0.5f, 0.5f).setLight(light);
        vc.addVertex(entry, x3, y3, z3).setColor(argb).setUv(0.5f, 0.5f).setLight(light);
    }

    private static int shadeArgb(int argb, float factor) {
        int a = (argb >>> 24) & 0xFF;
        int r = Math.min(255, Math.round(((argb >>> 16) & 0xFF) * factor));
        int g = Math.min(255, Math.round(((argb >>> 8) & 0xFF) * factor));
        int b = Math.min(255, Math.round((argb & 0xFF) * factor));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }
}
