package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.comms.MultiTapKeypad;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.comms.RadioControlPayload;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Modern digital military handheld VHF radio GUI (AN/PRC-152 class):
 * realistic vertical polymer body, whip antenna, rotary channel &amp; volume/power knobs, side PTT
 * paddle, backlit LCD screen with live VHF frequency/signal/inbox, softkeys, and a full 12-key
 * numeric keypad supporting direct channel tuning, real keyboard SMS typing, and classic multi-tap
 * T9 keypad texting.
 */
public class TacticalRadioScreen extends Screen {

    private static final int BODY_W = 166;
    private static final int BODY_H = 266;
    private static final int ANTENNA_H = 34;

    private final MultiTapKeypad composer = new MultiTapKeypad(96);
    private boolean msgMode;
    private boolean localPttHeld;

    private final List<ClickZone> clicks = new ArrayList<>();
    private int chKnobX, chKnobY, chKnobW, chKnobH;
    private int volKnobX, volKnobY, volKnobW, volKnobH;
    private int pttX, pttY, pttW, pttH;

    private record ClickZone(int x, int y, int w, int h, Runnable action) {
    }

    public TacticalRadioScreen() {
        super(Component.literal("TACTICAL VHF RADIO"));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private int bodyLeft() {
        return (width - BODY_W) / 2;
    }

    private int bodyTop() {
        return Math.max(ANTENNA_H + 8, (height - BODY_H) / 2 + 12);
    }

    private RadioChannel currentChannel() {
        if (minecraft == null || minecraft.player == null) {
            return RadioChannel.DEFAULT;
        }
        ItemStack radio = TacticalRadioItem.findAccessibleRadio(minecraft.player);
        return radio.isEmpty() ? RadioChannel.DEFAULT : TacticalRadioItem.channelOf(radio);
    }

    private boolean isScrambled() {
        return minecraft != null && DimensionInterference.isScrambled(minecraft.level);
    }

    private boolean hasRadio() {
        return minecraft != null && minecraft.player != null
                && !TacticalRadioItem.findAccessibleRadio(minecraft.player).isEmpty();
    }

    private void addClick(int x, int y, int w, int h, Runnable action) {
        clicks.add(new ClickZone(x, y, w, h, action));
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        CrtGuiPrimitives.syncTextInput(this, msgMode);
        clicks.clear();
        g.fill(0, 0, width, height, 0x55030705);

        int bx = bodyLeft();
        int by = bodyTop();
        RadioChannel ch = currentChannel();
        boolean on = ch.poweredOn();
        boolean blink = ((System.currentTimeMillis() / 420L) & 1L) == 0L;

        // 1. Top Whip Antenna + Knurled Rotary Knobs (Channel + Power/Volume)
        drawTopHardware(g, bx, by, ch, mouseX, mouseY, blink);

        // 2. Left-Edge Tactile PTT Paddle
        pttX = bx - 7;
        pttY = by + 34;
        pttW = 7;
        pttH = 44;
        boolean pttHov = CrtGuiPrimitives.inRect(mouseX, mouseY, pttX, pttY, pttW, pttH);
        int pttCol = localPttHeld ? 0xFFD83838 : pttHov ? 0xFF70322A : 0xFF3E2622;
        g.fill(pttX, pttY, pttX + pttW, pttY + pttH, pttCol);
        CrtGuiPrimitives.drawBorder(g, pttX, pttY, pttW, pttH, 0xFF141816);
        // Grip ribs on PTT paddle
        for (int ry = pttY + 6; ry < pttY + pttH - 5; ry += 5) {
            g.fill(pttX + 2, ry, pttX + pttW - 1, ry + 1, 0x66000000);
        }

        // 3. Main Molded Rugged Polymer Handheld Body
        g.fill(bx - 2, by + 2, bx + BODY_W + 2, by + BODY_H - 2, 0xFF181E1A);
        g.fill(bx, by, bx + BODY_W, by + BODY_H, 0xFF212924);
        // Subtle beveled polymer frame
        g.fill(bx, by, bx + BODY_W, by + 2, 0xFF3D4B42);
        g.fill(bx, by + BODY_H - 2, bx + BODY_W, by + BODY_H, 0xFF0E1310);
        g.fill(bx, by, bx + 2, by + BODY_H, 0xFF35423A);
        g.fill(bx + BODY_W - 2, by, bx + BODY_W, by + BODY_H, 0xFF101512);
        // Molded side grip ribs
        for (int ry = by + 116; ry < by + BODY_H - 14; ry += 8) {
            g.fill(bx - 2, ry, bx + 2, ry + 3, 0xFF101412);
            g.fill(bx + BODY_W - 2, ry, bx + BODY_W + 2, ry + 3, 0xFF101412);
        }

        // Top faceplate brand strip + LED + Close button
        int ledCol = !on ? 0xFF1A221D : localPttHeld ? (blink ? 0xFFFF3838 : 0xFF991818) : 0xFF33FF66;
        g.fill(bx + 10, by + 6, bx + 15, by + 11, ledCol);
        CrtGuiPrimitives.drawBorder(g, bx + 9, by + 5, 7, 7, 0xFF0E1310);
        g.text(font, "PRC-152 VHF", bx + 21, by + 5, 0xFF8AA494, false);
        CrtGuiPrimitives.drawButton(g, font, bx + BODY_W - 24, by + 4, 16, 11, "X",
                mouseX, mouseY, 0xFF2A1818, 0xFF5A3030, 0xFFD08080);
        addClick(bx + BODY_W - 24, by + 4, 16, 11, this::onClose);

        // 4. Recessed Backlit Digital LCD Screen
        int lcdX = bx + 10;
        int lcdY = by + 18;
        int lcdW = BODY_W - 20;
        int lcdH = 88;
        drawLcd(g, lcdX, lcdY, lcdW, lcdH, ch, mouseX, mouseY, blink);

        // 5. Acoustic Speaker Grille
        int spkY = lcdY + lcdH + 5;
        for (int i = 0; i < 4; i++) {
            int gy = spkY + i * 4;
            g.fill(bx + 24, gy, bx + BODY_W - 24, gy + 2, 0xFF0F1411);
            g.fill(bx + 24, gy + 2, bx + BODY_W - 24, gy + 3, 0xFF2E3832);
        }

        // 6. Softkeys Row (PWR / MSG / GRD / CLR)
        int skY = spkY + 19;
        int skGap = 4;
        int skW = (lcdW - skGap * 3) / 4;
        drawRadioKey(g, lcdX, skY, skW, 15, "PWR", "",
                mouseX, mouseY, on ? 0xFF143420 : 0xFF341616, on ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED);
        addClick(lcdX, skY, skW, 15, () -> sendControl(RadioControlPayload.ACTION_TOGGLE_POWER, 0));

        drawRadioKey(g, lcdX + (skW + skGap), skY, skW, 15, msgMode ? "NET" : "MSG", "",
                mouseX, mouseY, msgMode ? 0xFF163240 : 0xFF19221E, msgMode ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.WHITE);
        addClick(lcdX + (skW + skGap), skY, skW, 15, () -> {
            if (currentChannel().poweredOn()) {
                msgMode = !msgMode;
                composer.commitPending();
            }
        });

        boolean guardOn = ch.guardChannel() > 0;
        drawRadioKey(g, lcdX + (skW + skGap) * 2, skY, skW, 15, "GRD", "",
                mouseX, mouseY, guardOn ? 0xFF382910 : 0xFF19221E, guardOn ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM);
        addClick(lcdX + (skW + skGap) * 2, skY, skW, 15, () -> sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0));

        drawRadioKey(g, lcdX + (skW + skGap) * 3, skY, skW, 15, "CLR", "",
                mouseX, mouseY, 0xFF2A1818, CrtGuiPrimitives.RED);
        addClick(lcdX + (skW + skGap) * 3, skY, skW, 15, () -> {
            if (msgMode) {
                composer.backspace();
            }
        });

        // 7. Channel & Volume Rocker Row (CH- / CH+ / VOL- / VOL+)
        int rkY = skY + 19;
        drawRadioKey(g, lcdX, rkY, skW, 14, "CH-", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.GREEN);
        addClick(lcdX, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_PREV_CHANNEL, 0));

        drawRadioKey(g, lcdX + (skW + skGap), rkY, skW, 14, "CH+", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.GREEN);
        addClick(lcdX + (skW + skGap), rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_NEXT_CHANNEL, 0));

        drawRadioKey(g, lcdX + (skW + skGap) * 2, rkY, skW, 14, "V-", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.CYAN);
        addClick(lcdX + (skW + skGap) * 2, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, -10));

        drawRadioKey(g, lcdX + (skW + skGap) * 3, rkY, skW, 14, "V+", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.CYAN);
        addClick(lcdX + (skW + skGap) * 3, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, 10));

        // 8. Full 3x4 Rubberized Numeric Keypad (Direct CH 1-8 in HOME mode; T9 multi-tap in MSG mode!)
        int kpY = rkY + 19;
        int kpGapX = 5;
        int kpGapY = 4;
        int kpW = (lcdW - kpGapX * 2) / 3;
        int kpH = 21;
        int[] digits = {1, 2, 3, 4, 5, 6, 7, 8, 9};
        for (int i = 0; i < 9; i++) {
            int col = i % 3;
            int row = i / 3;
            int kx = lcdX + col * (kpW + kpGapX);
            int ky = kpY + row * (kpH + kpGapY);
            int digit = digits[i];
            String sub = msgMode ? MultiTapKeypad.legendFor(digit) : (digit <= 8 ? "CH" + digit : "");
            boolean activeCh = !msgMode && on && ch.activeChannel() == digit;
            drawRadioKey(g, kx, ky, kpW, kpH, Integer.toString(digit), sub,
                    mouseX, mouseY, activeCh ? 0xFF163826 : 0xFF141B17,
                    activeCh ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.WHITE);
            addClick(kx, ky, kpW, kpH, () -> onNumericKey(digit));
        }

        // Bottom row: [* a/A], [0 SPC], [# SEND]
        int row3Y = kpY + 3 * (kpH + kpGapY);
        drawRadioKey(g, lcdX, row3Y, kpW, kpH, "*", msgMode ? (composer.uppercase() ? "ABC" : "abc") : "GRD",
                mouseX, mouseY, 0xFF141B17, CrtGuiPrimitives.AMBER);
        addClick(lcdX, row3Y, kpW, kpH, () -> {
            if (msgMode) {
                composer.toggleCase();
            } else {
                sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0);
            }
        });

        drawRadioKey(g, lcdX + (kpW + kpGapX), row3Y, kpW, kpH, "0", msgMode ? "SPC" : "",
                mouseX, mouseY, 0xFF141B17, CrtGuiPrimitives.WHITE);
        addClick(lcdX + (kpW + kpGapX), row3Y, kpW, kpH, () -> {
            if (msgMode) {
                composer.pressDigit(0, System.currentTimeMillis());
            }
        });

        drawRadioKey(g, lcdX + (kpW + kpGapX) * 2, row3Y, kpW, kpH, "#", msgMode ? "SEND" : "SMS",
                mouseX, mouseY, msgMode ? 0xFF123620 : 0xFF162C38,
                msgMode ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.CYAN);
        addClick(lcdX + (kpW + kpGapX) * 2, row3Y, kpW, kpH, () -> {
            if (!currentChannel().poweredOn()) {
                return;
            }
            if (msgMode) {
                submitSms();
            } else {
                msgMode = true;
            }
        });
    }

    private void drawTopHardware(GuiGraphicsExtractor g, int bx, int by, RadioChannel ch,
                                 int mouseX, int mouseY, boolean blink) {
        // Tapered black whip antenna + brass SMA connector on top-left
        int ax = bx + 20;
        g.fill(ax - 3, by - 7, ax + 5, by, 0xFF2D3530); // base nut
        g.fill(ax - 1, by - 12, ax + 3, by - 7, 0xFF8C7A42); // SMA collar
        g.fill(ax, by - ANTENNA_H, ax + 2, by - 12, 0xFF141816); // flexible whip
        g.fill(ax, by - ANTENNA_H - 2, ax + 2, by - ANTENNA_H, 0xFF2A322E); // tip cap

        // Channel Selector Rotary Knob (middle-right)
        chKnobX = bx + BODY_W - 58;
        chKnobY = by - 14;
        chKnobW = 20;
        chKnobH = 14;
        boolean chHov = CrtGuiPrimitives.inRect(mouseX, mouseY, chKnobX, chKnobY, chKnobW, chKnobH);
        g.fill(chKnobX, chKnobY, chKnobX + chKnobW, chKnobY + chKnobH, chHov ? 0xFF3A463F : 0xFF262F2A);
        CrtGuiPrimitives.drawBorder(g, chKnobX, chKnobY, chKnobW, chKnobH, 0xFF101512);
        for (int kx = chKnobX + 3; kx < chKnobX + chKnobW - 2; kx += 4) {
            g.fill(kx, chKnobY + 2, kx + 1, chKnobY + chKnobH - 2, 0xFF141A16);
        }
        addClick(chKnobX, chKnobY, chKnobW, chKnobH, () -> sendControl(RadioControlPayload.ACTION_NEXT_CHANNEL, 0));

        // Power / Volume Rotary Knob (far-right)
        volKnobX = bx + BODY_W - 32;
        volKnobY = by - 16;
        volKnobW = 20;
        volKnobH = 16;
        boolean volHov = CrtGuiPrimitives.inRect(mouseX, mouseY, volKnobX, volKnobY, volKnobW, volKnobH);
        g.fill(volKnobX, volKnobY, volKnobX + volKnobW, volKnobY + volKnobH, volHov ? 0xFF424E47 : 0xFF2B3530);
        CrtGuiPrimitives.drawBorder(g, volKnobX, volKnobY, volKnobW, volKnobH, 0xFF101512);
        g.fill(volKnobX + 8, volKnobY + 2, volKnobX + 12, volKnobY + 4, ch.poweredOn() ? 0xFF33FF66 : 0xFFFF4848);
        addClick(volKnobX, volKnobY, volKnobW, volKnobH, () -> sendControl(RadioControlPayload.ACTION_TOGGLE_POWER, 0));
    }

    private void drawLcd(GuiGraphicsExtractor g, int x, int y, int w, int h,
                         RadioChannel ch, int mouseX, int mouseY, boolean blink) {
        // Outer recessed glass bezel
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF0B100D);
        CrtGuiPrimitives.drawBorder(g, x - 2, y - 2, w + 4, h + 4, 0xFF38483E);

        if (!hasRadio()) {
            g.fill(x, y, x + w, y + h, 0xFF080D0A);
            g.text(font, "NO RADIO FOUND", x + 28, y + 32, CrtGuiPrimitives.RED, false);
            g.text(font, "EQUIP IN COMMS SLOT", x + 16, y + 46, CrtGuiPrimitives.MUTED, false);
            return;
        }

        if (!ch.poweredOn()) {
            // Matte unlit LCD screen
            g.fill(x, y, x + w, y + h, 0xFF131915);
            g.text(font, "POWER OFF", x + 44, y + 32, 0xFF3B4D42, false);
            g.text(font, "PRESS [PWR]", x + 40, y + 46, 0xFF2D3B33, false);
            return;
        }

        if (isScrambled()) {
            CrtGuiPrimitives.drawScrambledOverlay(g, font, x, y, w, h,
                    "SCRAMBLED", "NO CARRIER");
            return;
        }

        // Backlit military phosphor-olive digital LCD
        g.fill(x, y, x + w, y + h, 0xFF08140E);
        g.fill(x, y, x + w, y + 12, 0xFF0E2418);
        g.fill(x, y + 12, x + w, y + 13, 0xFF1E4C32);

        // LCD Top status bar: Frequency + Signal Bars + Guard
        g.text(font, ch.frequencyMhz() + "MHz", x + 3, y + 2, CrtGuiPrimitives.GREEN, false);

        String teamId = ClientTeamState.teamId();
        String dimId = (minecraft != null && minecraft.level != null)
                ? minecraft.level.dimension().identifier().toString() : "minecraft:overworld";
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);
        int sig = ov != null ? ov.selfSignalPercent() : 100;
        boolean jam = ov != null && ov.selfJamDominated();

        if (jam) {
            g.text(font, "JAM!", x + w - 26, y + 2, CrtGuiPrimitives.RED, false);
        } else {
            // 4-step RF signal bars
            int bars = sig >= 75 ? 4 : sig >= 45 ? 3 : sig >= 20 ? 2 : sig >= 8 ? 1 : 0;
            for (int b = 0; b < 4; b++) {
                int bh = 2 + b * 2;
                int bxBar = x + w - 20 + b * 4;
                int byBar = y + 10 - bh;
                int col = b < bars ? (bars >= 3 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER) : 0xFF183022;
                g.fill(bxBar, byBar, bxBar + 3, y + 10, col);
            }
        }

        if (msgMode) {
            drawSmsLcdView(g, x, y + 14, w, h - 14, ch, blink);
        } else {
            drawHomeLcdView(g, x, y + 14, w, h - 14, ch, mouseX, mouseY);
        }
    }

    private void drawHomeLcdView(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                 RadioChannel ch, int mouseX, int mouseY) {
        TeamRecord team = ClientTeamState.team();
        String teamTag = team != null ? ("NET: " + team.callsign()) : "NET: SOLO";
        g.text(font, teamTag, x + 4, y + 2, CrtGuiPrimitives.CYAN, false);
        if (ch.guardChannel() > 0) {
            g.text(font, "GRD:CH" + ch.guardChannel(), x + w - 44, y + 2, CrtGuiPrimitives.AMBER, false);
        }

        // Big active channel readout
        String chHeadline = String.format("CH %02d // %s", ch.activeChannel(), ch.channelTag());
        g.text(font, chHeadline, x + 4, y + 15, CrtGuiPrimitives.WHITE, false);

        // Volume bar
        g.text(font, "VOL", x + 4, y + 29, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawHorizontalBar(g, x + 26, y + 30, w - 58, 6, ch.volumePercent(),
                ch.volumePercent() == 0 ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN);
        g.text(font, ch.volumePercent() + "%", x + w - 28, y + 29, CrtGuiPrimitives.GREEN, false);

        // Quick 1-8 channel selector pills right on the LCD
        int pillW = (w - 8 - 7 * 2) / 8;
        int py = y + 41;
        for (int i = 1; i <= 8; i++) {
            int px = x + 4 + (i - 1) * (pillW + 2);
            boolean sel = ch.activeChannel() == i;
            boolean grd = ch.guardChannel() == i;
            int bg = sel ? 0xFF1C5A34 : grd ? 0xFF4A3410 : 0xFF0E1D15;
            int fg = sel ? CrtGuiPrimitives.WHITE : grd ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM;
            g.fill(px, py, px + pillW, py + 12, bg);
            CrtGuiPrimitives.drawBorder(g, px, py, pillW, 12, sel ? CrtGuiPrimitives.GREEN : 0xFF1D402C);
            g.text(font, Integer.toString(i), px + (pillW - 5) / 2, py + 2, fg, false);
            int targetCh = i;
            addClick(px, py, pillW, 12, () -> sendControl(RadioControlPayload.ACTION_SET_CHANNEL, targetCh));
        }

        // Last received SMS preview at bottom of LCD
        g.fill(x + 2, y + h - 14, x + w - 2, y + h - 2, 0xFF0A1A12);
        ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
        if (latest != null) {
            String preview = latest.sender() + ":" + latest.text();
            if (preview.length() > 22) {
                preview = preview.substring(0, 21) + "..";
            }
            g.text(font, preview, x + 4, y + h - 12,
                    latest.jammed() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.CYAN, false);
        } else {
            g.text(font, "[V] PTT  [MSG] SMS", x + 4, y + h - 12, CrtGuiPrimitives.MUTED, false);
        }
    }

    private void drawSmsLcdView(GuiGraphicsExtractor g, int x, int y, int w, int h,
                                RadioChannel ch, boolean blink) {
        g.text(font, "SMS CH" + ch.activeChannel(), x + 3, y + 1, CrtGuiPrimitives.CYAN, false);
        g.text(font, "KB/T9 " + (composer.uppercase() ? "ABC" : "abc"), x + w - 58, y + 1, CrtGuiPrimitives.AMBER, false);

        // Recent messages log (up to 4 compact lines)
        List<ClientRadioInbox.Entry> recent = ClientRadioInbox.recent(4);
        int ly = y + 12;
        if (recent.isEmpty()) {
            g.text(font, "(no radio msgs yet)", x + 4, ly + 8, CrtGuiPrimitives.MUTED, false);
        } else {
            for (ClientRadioInbox.Entry e : recent) {
                String tag = (e.outgoing() ? ">" : e.sender().substring(0, Math.min(4, e.sender().length())))
                        + ": " + e.text();
                if (tag.length() > 22) {
                    tag = tag.substring(0, 21) + "..";
                }
                int col = e.outgoing() ? CrtGuiPrimitives.GREEN
                        : e.jammed() ? CrtGuiPrimitives.RED
                        : e.signalPercent() >= 55 ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.AMBER;
                g.text(font, tag, x + 3, ly, col, false);
                ly += 10;
            }
        }

        // Compose bar at bottom of LCD (accepts real keyboard OR T9 keypad buttons!)
        int cy = y + h - 16;
        g.fill(x + 2, cy, x + w - 2, cy + 14, 0xFF0E2318);
        CrtGuiPrimitives.drawBorder(g, x + 2, cy, w - 4, 14, CrtGuiPrimitives.GREEN);
        String draft = composer.text();
        String shown = draft.length() > 19 ? draft.substring(draft.length() - 19) : draft;
        g.text(font, ">" + shown + (blink ? "_" : ""), x + 5, cy + 3, CrtGuiPrimitives.WHITE, false);
    }

    private void drawRadioKey(GuiGraphicsExtractor g, int x, int y, int w, int h,
                              String primary, String sub, int mouseX, int mouseY, int bg, int fg) {
        boolean hov = CrtGuiPrimitives.inRect(mouseX, mouseY, x, y, w, h);
        g.fill(x, y, x + w, y + h, hov ? CrtGuiPrimitives.brighten(bg) : bg);
        CrtGuiPrimitives.drawBorder(g, x, y, w, h, hov ? CrtGuiPrimitives.WHITE : 0xFF33433A);
        if (sub == null || sub.isEmpty()) {
            int tw = font.width(primary);
            g.text(font, primary, x + (w - tw) / 2, y + (h - 7) / 2, fg, false);
        } else {
            int pw = font.width(primary);
            g.text(font, primary, x + (w - pw) / 2, y + 2, fg, false);
            int sw = font.width(sub);
            g.text(font, sub, x + (w - sw) / 2, y + 11, 0xFF7B9486, false);
        }
    }

    private void onNumericKey(int digit) {
        if (!currentChannel().poweredOn()) {
            return;
        }
        if (msgMode) {
            composer.pressDigit(digit, System.currentTimeMillis());
        } else if (digit >= RadioChannel.MIN_CHANNEL && digit <= RadioChannel.MAX_CHANNEL) {
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, digit);
        }
    }

    private void submitSms() {
        composer.commitPending();
        String msg = composer.text().trim();
        if (msg.isEmpty()) {
            return;
        }
        ClientPlayNetworking.send(new RadioControlPayload(RadioControlPayload.ACTION_SEND_TEXT, 0, msg));
        composer.clear();
        playClick(1.35f);
    }

    private void sendControl(int action, int value) {
        ClientPlayNetworking.send(new RadioControlPayload(action, value, ""));
    }

    private void playClick(float pitch) {
        if (minecraft != null && minecraft.player != null) {
            minecraft.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.25f, pitch);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return super.mouseClicked(event, doubled);
        }
        int mx = (int) event.x();
        int my = (int) event.y();

        // Check side PTT paddle press-and-hold
        if (CrtGuiPrimitives.inRect(mx, my, pttX, pttY, pttW, pttH) && currentChannel().poweredOn()) {
            if (isScrambled()) {
                playClick(0.55f);
                return true;
            }
            localPttHeld = true;
            sendControl(RadioControlPayload.ACTION_PTT_START, 0);
            playClick(1.4f);
            return true;
        }

        // Check clickable buttons/knobs/keypad
        int bx = bodyLeft();
        int by = bodyTop();
        if (CrtGuiPrimitives.inRect(mx, my, bx + BODY_W - 24, by + 4, 16, 11)) {
            onClose();
            return true;
        }
        if (isScrambled()) {
            if (!CrtGuiPrimitives.inRect(mx, my, bx - 10, by - ANTENNA_H, BODY_W + 20, BODY_H + ANTENNA_H + 6)) {
                onClose();
            } else {
                playClick(0.55f);
            }
            return true;
        }
        for (int i = clicks.size() - 1; i >= 0; i--) {
            ClickZone z = clicks.get(i);
            if (CrtGuiPrimitives.inRect(mx, my, z.x, z.y, z.w, z.h)) {
                z.action.run();
                playClick(1.15f);
                return true;
            }
        }

        // Clicking outside the radio body closes it cleanly
        if (!CrtGuiPrimitives.inRect(mx, my, bx - 10, by - ANTENNA_H, BODY_W + 20, BODY_H + ANTENNA_H + 6)) {
            onClose();
        }
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
            playClick(0.85f);
            return true;
        }
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0 || isScrambled()) {
            return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        }
        int mx = (int) mouseX;
        int my = (int) mouseY;
        // Scroll over Volume knob -> smooth volume adjustment
        if (CrtGuiPrimitives.inRect(mx, my, volKnobX - 6, volKnobY - 4, volKnobW + 12, volKnobH + 8)) {
            sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, scrollY > 0 ? 10 : -10);
            playClick(scrollY > 0 ? 1.25f : 0.95f);
            return true;
        }
        // Scroll over Channel knob or anywhere on radio -> cycle channels
        if (CrtGuiPrimitives.inRect(mx, my, chKnobX - 6, chKnobY - 4, chKnobW + 12, chKnobH + 8)
                || !msgMode) {
            sendControl(scrollY > 0
                    ? RadioControlPayload.ACTION_NEXT_CHANNEL
                    : RadioControlPayload.ACTION_PREV_CHANNEL, 0);
            playClick(1.1f);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (isScrambled() || !currentChannel().poweredOn()) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (msgMode) {
            composer.typeChar(ch);
            return true;
        }
        // In HOME mode, pressing physical keys 1-8 tunes directly to CH 1-8!
        if (ch >= '1' && ch <= '8') {
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, ch - '0');
            playClick(1.15f);
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (key == InputConstants.KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (msgMode) {
            if (key == InputConstants.KEY_BACKSPACE) {
                composer.backspace();
                return true;
            }
            if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
                submitSms();
                return true;
            }
            return true;
        }
        if (minecraft != null && (minecraft.options.keyInventory.matches(event)
                || ModernWarfareClient.TACTICAL_WORKSPACE_KEY.matches(event))) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        super.removed();
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
        }
    }
}
