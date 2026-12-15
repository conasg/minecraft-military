package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.mc.client.display.CrtGuiPrimitives;
import com.conasg.modernwarfare.core.comms.MultiTapKeypad;
import com.conasg.modernwarfare.core.comms.RadioChannel;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.ClientRadioInbox;
import com.conasg.modernwarfare.mc.client.ClientTeamState;
import com.conasg.modernwarfare.mc.client.map.ClientMapStore;
import com.conasg.modernwarfare.mc.comms.RadioControlPayload;
import com.conasg.modernwarfare.mc.comms.TacticalRadioItem;
import com.conasg.modernwarfare.mc.map.MapOverlayPayload;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable digital military handheld VHF radio pane (PRC-152 class) — clean compact rectangular
 * housing (no top whip antenna or protruding knobs), side PTT paddle, backlit olive LCD, softkeys,
 * channel/volume rockers, and 3x4 keypad with direct CH 1-8 tuning + keyboard/T9 SMS messaging.
 */
public final class TacticalRadioPane implements TacticalPane {

    private final MultiTapKeypad composer = new MultiTapKeypad(96);
    private boolean msgMode;
    private boolean localPttHeld;

    private final List<ClickZone> clicks = new ArrayList<>();
    private int bodyX, bodyY, bodyW, bodyH;
    private int pttX, pttY, pttW, pttH;
    private long lastSeenMsgMs;

    private record ClickZone(int x, int y, int w, int h, Runnable action, @org.jetbrains.annotations.Nullable String tooltip) {
    }

    @Override
    public String label() {
        return "RADIO";
    }

    @Override
    public void init() {
        clearUnreadAlert();
    }

    private RadioChannel currentChannel() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return RadioChannel.DEFAULT;
        }
        ItemStack radio = TacticalRadioItem.findAccessibleRadio(mc.player);
        return radio.isEmpty() ? RadioChannel.DEFAULT : TacticalRadioItem.channelOf(radio);
    }

    private boolean hasRadio() {
        Minecraft mc = Minecraft.getInstance();
        return mc.player != null && !TacticalRadioItem.findAccessibleRadio(mc.player).isEmpty();
    }

    private void addClick(int x, int y, int w, int h, Runnable action, @org.jetbrains.annotations.Nullable String tooltip) {
        clicks.add(new ClickZone(x, y, w, h, action, tooltip));
    }

    @Override
    public void render(GuiGraphicsExtractor g, Font font,
                       int x, int y, int w, int h,
                       int mouseX, int mouseY, float partialTick,
                       boolean focused,
                       String headerActionLabel,
                       Runnable onHeaderAction,
                       Runnable onCloseRequest) {
        clicks.clear();
        clearUnreadAlert();

        bodyW = Math.min(166, Math.max(132, w));
        bodyH = Math.min(266, Math.max(216, h));
        bodyX = x + (w - bodyW) / 2;
        bodyY = y + (h - bodyH) / 2;

        int bx = bodyX;
        int by = bodyY;
        RadioChannel ch = currentChannel();
        boolean on = ch.poweredOn();
        boolean blink = ((System.currentTimeMillis() / 420L) & 1L) == 0L;

        // 1. Left-Edge Tactile PTT Paddle
        pttX = bx - 6;
        pttY = by + 30;
        pttW = 6;
        pttH = 42;
        boolean pttHov = CrtGuiPrimitives.inRect(mouseX, mouseY, pttX, pttY, pttW, pttH);
        int pttCol = localPttHeld ? 0xFFD83838 : pttHov ? 0xFF70322A : 0xFF3E2622;
        g.fill(pttX, pttY, pttX + pttW, pttY + pttH, pttCol);
        CrtGuiPrimitives.drawBorder(g, pttX, pttY, pttW, pttH, 0xFF141816);
        for (int ry = pttY + 6; ry < pttY + pttH - 5; ry += 5) {
            g.fill(pttX + 1, ry, pttX + pttW - 1, ry + 1, 0x66000000);
        }

        // 2. Clean Molded Rugged Polymer Handheld Body (no antenna / top knobs)
        g.fill(bx - 2, by + 2, bx + bodyW + 2, by + bodyH - 2, 0xFF181E1A);
        g.fill(bx, by, bx + bodyW, by + bodyH, 0xFF212924);
        int topBevel = focused ? 0xFF4B6A58 : 0xFF3D4B42;
        g.fill(bx, by, bx + bodyW, by + 2, topBevel);
        g.fill(bx, by + bodyH - 2, bx + bodyW, by + bodyH, 0xFF0E1310);
        g.fill(bx, by, bx + 2, by + bodyH, 0xFF35423A);
        g.fill(bx + bodyW - 2, by, bx + bodyW, by + bodyH, 0xFF101512);
        // Side grip ribs
        for (int ry = by + 112; ry < by + bodyH - 14; ry += 8) {
            g.fill(bx - 2, ry, bx + 2, ry + 3, 0xFF101412);
            g.fill(bx + bodyW - 2, ry, bx + bodyW + 2, ry + 3, 0xFF101412);
        }

        // 3. Top Faceplate Header: Status LED + Brand + Optional Minimise + Close
        int ledCol = !on ? 0xFF1A221D : localPttHeld ? (blink ? 0xFFFF3838 : 0xFF991818) : 0xFF33FF66;
        g.fill(bx + 8, by + 6, bx + 13, by + 11, ledCol);
        CrtGuiPrimitives.drawBorder(g, bx + 7, by + 5, 7, 7, 0xFF0E1310);
        g.text(font, "PRC-152", bx + 18, by + 5, 0xFF8AA494, false);

        int ctrlX = bx + bodyW - 20;
        if (onCloseRequest != null) {
            CrtGuiPrimitives.drawButton(g, font, ctrlX, by + 4, 14, 11, "X",
                    mouseX, mouseY, 0xFF2A1818, 0xFF5A3030, 0xFFD08080);
            addClick(ctrlX, by + 4, 14, 11, onCloseRequest, "Close Tactical Workspace");
            ctrlX -= 18;
        }
        if (headerActionLabel != null && onHeaderAction != null) {
            CrtGuiPrimitives.drawButton(g, font, ctrlX, by + 4, 16, 11, headerActionLabel,
                    mouseX, mouseY, 0xFF182A22, 0xFF3A624C, CrtGuiPrimitives.CYAN);
            addClick(ctrlX, by + 4, 16, 11, onHeaderAction, "Shift Layout Left\nHide Radio / Restore Tablet");
        }

        // 4. Recessed Backlit Digital LCD Screen
        int pad = 9;
        int lcdX = bx + pad;
        int lcdY = by + 18;
        int lcdW = bodyW - pad * 2;
        int lcdH = Math.max(70, bodyH - 178);
        drawLcd(g, font, lcdX, lcdY, lcdW, lcdH, ch, blink);

        // 5. Acoustic Speaker Grille
        int spkY = lcdY + lcdH + 5;
        int spkRows = bodyH >= 248 ? 4 : 3;
        for (int i = 0; i < spkRows; i++) {
            int gy = spkY + i * 4;
            g.fill(bx + 22, gy, bx + bodyW - 22, gy + 2, 0xFF0F1411);
            g.fill(bx + 22, gy + 2, bx + bodyW - 22, gy + 3, 0xFF2E3832);
        }

        // 6. Softkeys Row (PWR / MSG / GRD / CLR)
        int skY = spkY + spkRows * 4 + 3;
        int skGap = 3;
        int skW = (lcdW - skGap * 3) / 4;
        drawRadioKey(g, font, lcdX, skY, skW, 15, "PWR", "",
                mouseX, mouseY, on ? 0xFF143420 : 0xFF341616, on ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.RED);
        addClick(lcdX, skY, skW, 15, () -> sendControl(RadioControlPayload.ACTION_TOGGLE_POWER, 0),
                on ? "Power Off Radio\nDisables IFF squawk & audio" : "Power On Radio\nEnables IFF squawk & audio");

        drawRadioKey(g, font, lcdX + (skW + skGap), skY, skW, 15, msgMode ? "NET" : "MSG", "",
                mouseX, mouseY, msgMode ? 0xFF163240 : 0xFF19221E, msgMode ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.WHITE);
        addClick(lcdX + (skW + skGap), skY, skW, 15, () -> {
            if (currentChannel().poweredOn()) {
                msgMode = !msgMode;
                composer.commitPending();
            }
        }, msgMode ? "Return to Net View" : "Open Digital SMS Messaging\nType on keyboard or T9 keypad");

        boolean guardOn = ch.guardChannel() > 0;
        drawRadioKey(g, font, lcdX + (skW + skGap) * 2, skY, skW, 15, "GRD", "",
                mouseX, mouseY, guardOn ? 0xFF382910 : 0xFF19221E, guardOn ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM);
        addClick(lcdX + (skW + skGap) * 2, skY, skW, 15, () -> sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0),
                guardOn ? "Disable Dual-Watch Guard (CH01)" : "Enable Dual-Watch Guard\nAlso monitors CH01 CMD");

        drawRadioKey(g, font, lcdX + (skW + skGap) * 3, skY, skW, 15, "CLR", "",
                mouseX, mouseY, 0xFF2A1818, CrtGuiPrimitives.RED);
        addClick(lcdX + (skW + skGap) * 3, skY, skW, 15, () -> {
            if (msgMode) {
                composer.backspace();
            }
        }, "Backspace / Clear Character");

        // 7. Channel & Volume Rocker Row (CH- / CH+ / V- / V+)
        int rkY = skY + 18;
        drawRadioKey(g, font, lcdX, rkY, skW, 14, "CH-", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.GREEN);
        addClick(lcdX, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_PREV_CHANNEL, 0), "Previous VHF Channel");

        drawRadioKey(g, font, lcdX + (skW + skGap), rkY, skW, 14, "CH+", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.GREEN);
        addClick(lcdX + (skW + skGap), rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_NEXT_CHANNEL, 0), "Next VHF Channel");

        drawRadioKey(g, font, lcdX + (skW + skGap) * 2, rkY, skW, 14, "V-", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.CYAN);
        addClick(lcdX + (skW + skGap) * 2, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, -10), "Decrease Radio Volume (-10%)");

        drawRadioKey(g, font, lcdX + (skW + skGap) * 3, rkY, skW, 14, "V+", "", mouseX, mouseY, 0xFF17211C, CrtGuiPrimitives.CYAN);
        addClick(lcdX + (skW + skGap) * 3, rkY, skW, 14, () -> sendControl(RadioControlPayload.ACTION_ADJUST_VOLUME, 10), "Increase Radio Volume (+10%)");

        // 8. Full 3x4 Numeric Keypad
        int kpY = rkY + 18;
        int kpGapX = 4;
        int kpGapY = 3;
        int kpW = (lcdW - kpGapX * 2) / 3;
        int availKpH = (by + bodyH - 8) - kpY;
        int kpH = Math.max(16, Math.min(21, (availKpH - kpGapY * 3) / 4));

        for (int i = 0; i < 9; i++) {
            int col = i % 3;
            int row = i / 3;
            int kx = lcdX + col * (kpW + kpGapX);
            int ky = kpY + row * (kpH + kpGapY);
            int digit = i + 1;
            String sub = kpH >= 19
                    ? (msgMode ? MultiTapKeypad.legendFor(digit) : (digit <= 8 ? "CH" + digit : ""))
                    : "";
            boolean activeCh = !msgMode && on && ch.activeChannel() == digit;
            drawRadioKey(g, font, kx, ky, kpW, kpH, Integer.toString(digit), sub,
                    mouseX, mouseY, activeCh ? 0xFF163826 : 0xFF141B17,
                    activeCh ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.WHITE);
            String keyTip = msgMode
                    ? ("T9 Key " + digit + " (" + MultiTapKeypad.legendFor(digit) + ")")
                    : (digit <= 8 ? ("Tune to Channel " + digit) : null);
            addClick(kx, ky, kpW, kpH, () -> onNumericKey(digit), keyTip);
        }

        int row3Y = kpY + 3 * (kpH + kpGapY);
        drawRadioKey(g, font, lcdX, row3Y, kpW, kpH, "*",
                kpH >= 19 ? (msgMode ? (composer.uppercase() ? "ABC" : "abc") : "GRD") : "",
                mouseX, mouseY, 0xFF141B17, CrtGuiPrimitives.AMBER);
        addClick(lcdX, row3Y, kpW, kpH, () -> {
            if (msgMode) {
                composer.toggleCase();
            } else {
                sendControl(RadioControlPayload.ACTION_TOGGLE_GUARD, 0);
            }
        }, msgMode ? "Toggle Upper / Lower Case" : "Toggle Dual-Watch Guard");

        drawRadioKey(g, font, lcdX + (kpW + kpGapX), row3Y, kpW, kpH, "0",
                kpH >= 19 && msgMode ? "SPC" : "",
                mouseX, mouseY, 0xFF141B17, CrtGuiPrimitives.WHITE);
        addClick(lcdX + (kpW + kpGapX), row3Y, kpW, kpH, () -> {
            if (msgMode) {
                composer.pressDigit(0, System.currentTimeMillis());
            }
        }, msgMode ? "Insert Space" : null);

        drawRadioKey(g, font, lcdX + (kpW + kpGapX) * 2, row3Y, kpW, kpH, "#",
                kpH >= 19 ? (msgMode ? "SEND" : "SMS") : "",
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
        }, msgMode ? "Transmit Radio SMS (Enter)" : "Open SMS Messaging");
    }

    private void drawLcd(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                         RadioChannel ch, boolean blink) {
        g.fill(x - 2, y - 2, x + w + 2, y + h + 2, 0xFF0B100D);
        CrtGuiPrimitives.drawBorder(g, x - 2, y - 2, w + 4, h + 4, 0xFF38483E);

        if (!hasRadio()) {
            g.fill(x, y, x + w, y + h, 0xFF080D0A);
            g.text(font, "NO RADIO", x + (w - font.width("NO RADIO")) / 2, y + h / 2 - 9, CrtGuiPrimitives.RED, false);
            g.text(font, "EQUIP COMMS", x + (w - font.width("EQUIP COMMS")) / 2, y + h / 2 + 3, CrtGuiPrimitives.MUTED, false);
            return;
        }

        if (!ch.poweredOn()) {
            g.fill(x, y, x + w, y + h, 0xFF131915);
            g.text(font, "POWER OFF", x + (w - font.width("POWER OFF")) / 2, y + h / 2 - 9, 0xFF3B4D42, false);
            g.text(font, "PRESS [PWR]", x + (w - font.width("PRESS [PWR]")) / 2, y + h / 2 + 3, 0xFF2D3B33, false);
            return;
        }

        g.fill(x, y, x + w, y + h, 0xFF08140E);
        g.fill(x, y, x + w, y + 12, 0xFF0E2418);
        g.fill(x, y + 12, x + w, y + 13, 0xFF1E4C32);

        g.text(font, ch.frequencyMhz() + "MHz", x + 3, y + 2, CrtGuiPrimitives.GREEN, false);

        Minecraft mc = Minecraft.getInstance();
        String teamId = ClientTeamState.teamId();
        String dimId = mc.level != null ? mc.level.dimension().identifier().toString() : "minecraft:overworld";
        MapOverlayPayload ov = ClientMapStore.overlay(teamId, dimId);
        int sig = ov != null ? ov.selfSignalPercent() : 100;
        boolean jam = ov != null && ov.selfJamDominated();

        if (jam) {
            g.text(font, "JAM!", x + w - 25, y + 2, CrtGuiPrimitives.RED, false);
        } else {
            int bars = sig >= 75 ? 4 : sig >= 45 ? 3 : sig >= 20 ? 2 : sig >= 8 ? 1 : 0;
            for (int b = 0; b < 4; b++) {
                int bh = 2 + b * 2;
                int bxBar = x + w - 19 + b * 4;
                int byBar = y + 10 - bh;
                int col = b < bars ? (bars >= 3 ? CrtGuiPrimitives.GREEN : CrtGuiPrimitives.AMBER) : 0xFF183022;
                g.fill(bxBar, byBar, bxBar + 3, y + 10, col);
            }
        }

        if (msgMode) {
            drawSmsLcdView(g, font, x, y + 14, w, h - 14, ch, blink);
        } else {
            drawHomeLcdView(g, font, x, y + 14, w, h - 14, ch);
        }
    }

    private void drawHomeLcdView(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h, RadioChannel ch) {
        TeamRecord team = ClientTeamState.team();
        String teamTag = (team != null && !team.solo()) ? ("NET: " + team.callsign()) : "NET: SOLO";
        g.text(font, teamTag, x + 4, y + 2, CrtGuiPrimitives.CYAN, false);
        if (ch.guardChannel() > 0) {
            String grd = "G:CH" + ch.guardChannel();
            g.text(font, grd, x + w - font.width(grd) - 3, y + 2, CrtGuiPrimitives.AMBER, false);
        }

        String chHeadline = String.format("CH %02d // %s", ch.activeChannel(), ch.channelTag());
        g.text(font, chHeadline, x + 4, y + 14, CrtGuiPrimitives.WHITE, false);

        g.text(font, "VOL", x + 4, y + 27, CrtGuiPrimitives.DIM, false);
        CrtGuiPrimitives.drawHorizontalBar(g, x + 26, y + 28, Math.max(24, w - 56), 6, ch.volumePercent(),
                ch.volumePercent() == 0 ? CrtGuiPrimitives.RED : CrtGuiPrimitives.GREEN);
        String pct = ch.volumePercent() + "%";
        g.text(font, pct, x + w - font.width(pct) - 3, y + 27, CrtGuiPrimitives.GREEN, false);

        // Quick 1-8 channel selector pills right on the LCD
        int pillGap = 2;
        int pillW = Math.max(10, (w - 8 - 7 * pillGap) / 8);
        int py = y + 39;
        for (int i = 1; i <= 8; i++) {
            int px = x + 4 + (i - 1) * (pillW + pillGap);
            boolean sel = ch.activeChannel() == i;
            boolean grd = ch.guardChannel() == i;
            int bg = sel ? 0xFF1C5A34 : grd ? 0xFF4A3410 : 0xFF0E1D15;
            int fg = sel ? CrtGuiPrimitives.WHITE : grd ? CrtGuiPrimitives.AMBER : CrtGuiPrimitives.DIM;
            g.fill(px, py, px + pillW, py + 12, bg);
            CrtGuiPrimitives.drawBorder(g, px, py, pillW, 12, sel ? CrtGuiPrimitives.GREEN : 0xFF1D402C);
            String num = Integer.toString(i);
            g.text(font, num, px + (pillW - font.width(num)) / 2, py + 2, fg, false);
            int targetCh = i;
            addClick(px, py, pillW, 12, () -> sendControl(RadioControlPayload.ACTION_SET_CHANNEL, targetCh),
                    "Tune to Channel " + targetCh);
        }

        // Last received SMS preview
        if (h >= 64) {
            g.fill(x + 2, y + h - 13, x + w - 2, y + h - 2, 0xFF0A1A12);
            ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
            if (latest != null) {
                String preview = latest.sender() + ":" + latest.text();
                int maxChars = Math.max(12, (w - 10) / 6);
                if (preview.length() > maxChars) {
                    preview = preview.substring(0, maxChars - 2) + "..";
                }
                g.text(font, preview, x + 4, y + h - 11,
                        latest.jammed() ? CrtGuiPrimitives.RED : CrtGuiPrimitives.CYAN, false);
            } else {
                g.text(font, "[V] PTT  [MSG] SMS", x + 4, y + h - 11, CrtGuiPrimitives.MUTED, false);
            }
        }
    }

    private void drawSmsLcdView(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
                                RadioChannel ch, boolean blink) {
        g.text(font, "SMS CH" + ch.activeChannel(), x + 3, y + 1, CrtGuiPrimitives.CYAN, false);
        String kbTag = composer.uppercase() ? "ABC" : "abc";
        g.text(font, kbTag, x + w - font.width(kbTag) - 3, y + 1, CrtGuiPrimitives.AMBER, false);

        int maxLines = Math.max(1, (h - 28) / 10);
        List<ClientRadioInbox.Entry> recent = ClientRadioInbox.recent(maxLines);
        int ly = y + 12;
        if (recent.isEmpty()) {
            g.text(font, "(no radio msgs)", x + 4, ly + 4, CrtGuiPrimitives.MUTED, false);
        } else {
            int maxChars = Math.max(12, (w - 8) / 6);
            for (ClientRadioInbox.Entry e : recent) {
                String senderShort = e.sender().substring(0, Math.min(4, e.sender().length()));
                String tag = (e.outgoing() ? ">" : senderShort) + ":" + e.text();
                if (tag.length() > maxChars) {
                    tag = tag.substring(0, maxChars - 2) + "..";
                }
                int col = e.outgoing() ? CrtGuiPrimitives.GREEN
                        : e.jammed() ? CrtGuiPrimitives.RED
                        : e.signalPercent() >= 55 ? CrtGuiPrimitives.CYAN : CrtGuiPrimitives.AMBER;
                g.text(font, tag, x + 3, ly, col, false);
                ly += 10;
            }
        }

        int cy = y + h - 15;
        g.fill(x + 2, cy, x + w - 2, cy + 13, 0xFF0E2318);
        CrtGuiPrimitives.drawBorder(g, x + 2, cy, w - 4, 13, CrtGuiPrimitives.GREEN);
        String draft = composer.text();
        int maxDraft = Math.max(10, (w - 14) / 6);
        String shown = draft.length() > maxDraft ? draft.substring(draft.length() - maxDraft) : draft;
        g.text(font, ">" + shown + (blink ? "_" : ""), x + 5, cy + 3, CrtGuiPrimitives.WHITE, false);
    }

    private void drawRadioKey(GuiGraphicsExtractor g, Font font, int x, int y, int w, int h,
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            mc.player.playSound(ModernWarfareSounds.CONSOLE_CLICK, 0.25f, pitch);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubled) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        int mx = (int) Math.round(event.x());
        int my = (int) Math.round(event.y());

        if (CrtGuiPrimitives.inRect(mx, my, pttX, pttY, pttW, pttH) && currentChannel().poweredOn()) {
            localPttHeld = true;
            sendControl(RadioControlPayload.ACTION_PTT_START, 0);
            playClick(1.4f);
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
        return CrtGuiPrimitives.inRect(mx, my, bodyX - 6, bodyY, bodyW + 8, bodyH);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
            playClick(0.85f);
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (scrollY == 0.0) {
            return false;
        }
        if (!msgMode && CrtGuiPrimitives.inRect((int) mouseX, (int) mouseY, bodyX, bodyY, bodyW, bodyH)) {
            sendControl(scrollY > 0
                    ? RadioControlPayload.ACTION_NEXT_CHANNEL
                    : RadioControlPayload.ACTION_PREV_CHANNEL, 0);
            playClick(1.1f);
            return true;
        }
        return false;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (!currentChannel().poweredOn()) {
            return false;
        }
        char ch = (char) event.codepoint();
        if (msgMode) {
            composer.typeChar(ch);
            return true;
        }
        if (ch >= '1' && ch <= '8') {
            sendControl(RadioControlPayload.ACTION_SET_CHANNEL, ch - '0');
            playClick(1.15f);
            return true;
        }
        return false;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();
        if (msgMode) {
            if (key == InputConstants.KEY_ESCAPE) {
                msgMode = false;
                return true;
            }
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
        return false;
    }

    @Override
    public boolean isCapturingTextInput() {
        return msgMode;
    }

    @Override
    @org.jetbrains.annotations.Nullable
    public String hoveredTooltip(int mouseX, int mouseY) {
        if (CrtGuiPrimitives.inRect(mouseX, mouseY, pttX, pttY, pttW, pttH)) {
            return "Push-To-Talk Paddle\nHold to transmit voice (or press [V])";
        }
        for (int i = clicks.size() - 1; i >= 0; i--) {
            ClickZone z = clicks.get(i);
            if (CrtGuiPrimitives.inRect(mouseX, mouseY, z.x, z.y, z.w, z.h)) {
                return z.tooltip;
            }
        }
        return null;
    }

    @Override
    public boolean hasUnreadAlert() {
        ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
        return latest != null && !latest.outgoing() && latest.receivedAtMs() > lastSeenMsgMs;
    }

    @Override
    public void clearUnreadAlert() {
        ClientRadioInbox.Entry latest = ClientRadioInbox.latest();
        if (latest != null) {
            lastSeenMsgMs = Math.max(lastSeenMsgMs, latest.receivedAtMs());
        }
    }

    @Override
    public void dispose() {
        if (localPttHeld) {
            localPttHeld = false;
            sendControl(RadioControlPayload.ACTION_PTT_STOP, 0);
        }
    }
}
