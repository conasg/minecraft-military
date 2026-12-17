package com.conasg.modernwarfare.core.ui;

import com.conasg.modernengineering.core.ui.PixelFont;
import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.core.ui.TacticalChrome;
import com.conasg.modernengineering.core.ui.TacticalTheme;
import com.conasg.modernwarfare.core.comms.MultiTapKeypad;
import com.conasg.modernwarfare.core.comms.RadioChannel;

import java.util.List;

/**
 * Pure-Java interactive renderer for the ruggedized PRC-152 handheld VHF radio.
 *
 * <p>Renders the entire olive-drab chassis, corner screws, side rubber grip ribs, left-edge PTT
 * paddle, recessed backlit green-phosphor LCD (with classic stepped mobile signal bars or red
 * offline icon), acoustic speaker grille, and 3D bevelled physical keypad directly onto a
 * {@link PixelSurface}. Shared identically by Minecraft's {@code TacticalRadioPane} and the
 * standalone desktop UX sandbox.
 */
public final class TacticalRadioView {

    /** Logical canvas dimensions (includes 5px left margin for overhanging PTT paddle + 1px shadow). */
    public static final int CANVAS_W = 166;
    public static final int CANVAS_H = 258;

    private static final int BODY_X = 6;
    private static final int BODY_Y = 0;
    private static final int BODY_W = 156;
    private static final int BODY_H = 256;

    public static final String ID_PTT = "radio:ptt";
    public static final String ID_MIN = "radio:min";
    public static final String ID_CLOSE = "radio:close";
    public static final String ID_PWR = "radio:pwr";
    public static final String ID_MSG = "radio:msg";
    public static final String ID_GRD = "radio:grd";
    public static final String ID_CLR = "radio:clr";
    public static final String ID_CH_DOWN = "radio:ch_dn";
    public static final String ID_CH_UP = "radio:ch_up";
    public static final String ID_VOL_DOWN = "radio:v_dn";
    public static final String ID_VOL_UP = "radio:v_up";
    public static final String ID_STAR = "radio:star";
    public static final String ID_ZERO = "radio:0";
    public static final String ID_HASH = "radio:hash";
    public static final String PREFIX_CH_PILL = "radio:pill:";
    public static final String PREFIX_DIGIT = "radio:d:";

    public record SmsEntry(String sender, String text, boolean outgoing, int signalPercent, boolean jammed) {
    }

    public record State(
            boolean hasRadio,
            RadioChannel channel,
            String netCallsign,
            int signalPercent,
            boolean jammed,
            boolean pttHeld,
            boolean msgMode,
            String smsDraft,
            boolean uppercase,
            List<SmsEntry> recentMessages,
            boolean focused,
            boolean blinkOn,
            String headerActionLabel,
            boolean showClose,
            String hoveredId,
            String pressedId,
            boolean scrambled
    ) {
        public State(
                boolean hasRadio,
                RadioChannel channel,
                String netCallsign,
                int signalPercent,
                boolean jammed,
                boolean pttHeld,
                boolean msgMode,
                String smsDraft,
                boolean uppercase,
                List<SmsEntry> recentMessages,
                boolean focused,
                boolean blinkOn,
                String headerActionLabel,
                boolean showClose,
                String hoveredId,
                String pressedId
        ) {
            this(hasRadio, channel, netCallsign, signalPercent, jammed, pttHeld, msgMode,
                    smsDraft, uppercase, recentMessages, focused, blinkOn, headerActionLabel,
                    showClose, hoveredId, pressedId, false);
        }
    }

    private TacticalRadioView() {
    }

    public static void render(PixelSurface s, State st) {
        s.beginFrame(0x00000000);

        RadioChannel ch = st.channel() != null ? st.channel() : RadioChannel.DEFAULT;
        boolean on = st.hasRadio() && ch.poweredOn();

        // 1. Rugged olive-drab body, screws, side rubber grips, PTT paddle, and top-right hardware buttons
        TacticalChrome.drawRadioBody(
                s, BODY_X, BODY_Y, BODY_W, BODY_H,
                st.focused(),
                st.pttHeld(), ID_PTT.equals(st.hoveredId()),
                st.headerActionLabel() != null ? ID_MIN : null,
                st.headerActionLabel(),
                "+".equals(st.headerActionLabel()) ? "Restore EUD Tablet Pane" : "Minimise Radio Pane",
                st.showClose() ? ID_CLOSE : null,
                "Close Tactical Workspace",
                st.hoveredId(), st.pressedId());

        // Tiny subtle status LED beside top-left screw (no clutter)
        int ledCol = !on ? 0xFF202A23
                : st.scrambled() ? (st.blinkOn() ? TacticalTheme.RED : 0xFF5A1616)
                : st.pttHeld() ? (st.blinkOn() ? TacticalTheme.RED : 0xFF881E1E)
                : TacticalTheme.GREEN;
        s.fillRect(BODY_X + 14, BODY_Y + 6, 4, 4, TacticalTheme.OUTLINE);
        s.fillRect(BODY_X + 15, BODY_Y + 7, 2, 2, ledCol);

        // 2. Recessed Phosphor LCD Screen Well
        int pad = 10;
        int lcdX = BODY_X + pad;
        int lcdY = BODY_Y + 18;
        int lcdW = BODY_W - pad * 2;
        int lcdH = 70;
        TacticalChrome.drawScreenWell(s, lcdX - 2, lcdY - 2, lcdW + 4, lcdH + 4);
        drawLcd(s, lcdX, lcdY, lcdW, lcdH, ch, st, on);

        // 3. Acoustic Speaker Grille (3 crisp recessed horizontal slits flanked by mid-body screws)
        int spkY = lcdY + lcdH + 6;
        TacticalChrome.drawSpeakerGrille(s, BODY_X + 20, spkY, BODY_W - 40, 3);

        // 4. Softkeys Row (PWR / MSG / GRD / CLR)
        int skY = spkY + 16;
        int skGap = 4;
        int skW = (lcdW - skGap * 3) / 4;
        int skH = 16;

        TacticalChrome.drawHardwareKey(s, ID_PWR, lcdX, skY, skW, skH,
                "PWR", null,
                on ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK,
                on ? 0 : TacticalTheme.RED,
                ID_PWR.equals(st.hoveredId()), ID_PWR.equals(st.pressedId()),
                on ? "Power Off Radio\nDisables IFF squawk & audio"
                        : "Power On Radio\nEnables IFF squawk & audio");

        TacticalChrome.drawHardwareKey(s, ID_MSG, lcdX + (skW + skGap), skY, skW, skH,
                st.msgMode() ? "NET" : "MSG", null,
                st.msgMode() ? TacticalTheme.KeyStyle.CYAN_LIT : TacticalTheme.KeyStyle.DARK,
                0,
                ID_MSG.equals(st.hoveredId()), ID_MSG.equals(st.pressedId()),
                st.msgMode() ? "Return to Net View" : "Open Digital SMS Messaging\nType on keyboard or T9 keypad");

        boolean guardOn = on && ch.guardChannel() > 0;
        TacticalChrome.drawHardwareKey(s, ID_GRD, lcdX + (skW + skGap) * 2, skY, skW, skH,
                "GRD", null,
                guardOn ? TacticalTheme.KeyStyle.AMBER_LIT : TacticalTheme.KeyStyle.DARK,
                guardOn ? 0 : TacticalTheme.MUTED,
                ID_GRD.equals(st.hoveredId()), ID_GRD.equals(st.pressedId()),
                guardOn ? "Disable Dual-Watch Guard (CH01)" : "Enable Dual-Watch Guard\nAlso monitors CH01 CMD");

        TacticalChrome.drawHardwareKey(s, ID_CLR, lcdX + (skW + skGap) * 3, skY, skW, skH,
                "CLR", null,
                TacticalTheme.KeyStyle.CRIMSON,
                0,
                ID_CLR.equals(st.hoveredId()), ID_CLR.equals(st.pressedId()),
                "Backspace / Clear Character");

        // 5. Channel & Volume Rocker Row (CH- / CH+ / V- / V+)
        int rkY = skY + skH + 4;
        int rkH = 14;
        TacticalChrome.drawHardwareKey(s, ID_CH_DOWN, lcdX, rkY, skW, rkH,
                "CH-", null, TacticalTheme.KeyStyle.DARK, TacticalTheme.CYAN,
                ID_CH_DOWN.equals(st.hoveredId()), ID_CH_DOWN.equals(st.pressedId()),
                "Previous VHF Channel");

        TacticalChrome.drawHardwareKey(s, ID_CH_UP, lcdX + (skW + skGap), rkY, skW, rkH,
                "CH+", null, TacticalTheme.KeyStyle.DARK, TacticalTheme.CYAN,
                ID_CH_UP.equals(st.hoveredId()), ID_CH_UP.equals(st.pressedId()),
                "Next VHF Channel");

        TacticalChrome.drawHardwareKey(s, ID_VOL_DOWN, lcdX + (skW + skGap) * 2, rkY, skW, rkH,
                "V-", null, TacticalTheme.KeyStyle.DARK, TacticalTheme.CYAN,
                ID_VOL_DOWN.equals(st.hoveredId()), ID_VOL_DOWN.equals(st.pressedId()),
                "Decrease Radio Volume (-10%)");

        TacticalChrome.drawHardwareKey(s, ID_VOL_UP, lcdX + (skW + skGap) * 3, rkY, skW, rkH,
                "V+", null, TacticalTheme.KeyStyle.DARK, TacticalTheme.CYAN,
                ID_VOL_UP.equals(st.hoveredId()), ID_VOL_UP.equals(st.pressedId()),
                "Increase Radio Volume (+10%)");

        // 6. Full 3x4 Physical Bevelled Numeric Keypad with mobile-phone T9 letters on every key
        int kpY = rkY + rkH + 6;
        int kpGapX = 5;
        int kpGapY = 4;
        int kpW = (lcdW - kpGapX * 2) / 3;
        int kpH = 22;

        for (int i = 0; i < 9; i++) {
            int col = i % 3;
            int row = i / 3;
            int kx = lcdX + col * (kpW + kpGapX);
            int ky = kpY + row * (kpH + kpGapY);
            int digit = i + 1;
            boolean activeCh = !st.msgMode() && on && ch.activeChannel() == digit;
            String id = PREFIX_DIGIT + digit;
            String legend = MultiTapKeypad.legendFor(digit);
            String tip = st.msgMode()
                    ? ("T9 Key " + digit + " (" + legend + ")")
                    : (digit <= 8 ? ("Tune to Channel " + digit + " / T9 " + legend) : ("T9 " + legend));

            TacticalChrome.drawHardwareKey(s, id, kx, ky, kpW, kpH,
                    Integer.toString(digit), legend,
                    activeCh ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.DARK,
                    0,
                    id.equals(st.hoveredId()), id.equals(st.pressedId()),
                    tip);
        }

        int row3Y = kpY + 3 * (kpH + kpGapY);
        TacticalChrome.drawHardwareKey(s, ID_STAR, lcdX, row3Y, kpW, kpH,
                "*", st.msgMode() ? (st.uppercase() ? "CAPS" : "LOW") : "GRD",
                TacticalTheme.KeyStyle.DARK, TacticalTheme.AMBER,
                ID_STAR.equals(st.hoveredId()), ID_STAR.equals(st.pressedId()),
                st.msgMode() ? "Toggle Upper / Lower Case" : "Toggle Dual-Watch Guard");

        TacticalChrome.drawHardwareKey(s, ID_ZERO, lcdX + (kpW + kpGapX), row3Y, kpW, kpH,
                "0", "SPC", TacticalTheme.KeyStyle.DARK, 0,
                ID_ZERO.equals(st.hoveredId()), ID_ZERO.equals(st.pressedId()),
                st.msgMode() ? "Insert Space" : "Space (in SMS mode)");

        TacticalChrome.drawHardwareKey(s, ID_HASH, lcdX + (kpW + kpGapX) * 2, row3Y, kpW, kpH,
                "#", st.msgMode() ? "SEND" : "SMS",
                st.msgMode() ? TacticalTheme.KeyStyle.GREEN_LIT : TacticalTheme.KeyStyle.SLATE_BLUE,
                0,
                ID_HASH.equals(st.hoveredId()), ID_HASH.equals(st.pressedId()),
                st.msgMode() ? "Transmit Radio SMS (Enter)" : "Open SMS Messaging");
    }

    private static void drawLcd(PixelSurface s, int x, int y, int w, int h,
                                RadioChannel ch, State st, boolean on) {
        if (!st.hasRadio()) {
            s.fillRect(x, y, w, h, 0xFF09100D);
            s.drawCenteredText(x + w / 2, y + h / 2 - 9, "NO RADIO", TacticalTheme.RED, 1);
            s.drawCenteredText(x + w / 2, y + h / 2 + 2, "EQUIP COMMS", TacticalTheme.MUTED, 1);
            s.applyScanlines(x, y, w, h);
            return;
        }
        if (!on) {
            s.fillRect(x, y, w, h, 0xFF101714);
            s.drawCenteredText(x + w / 2, y + h / 2 - 9, "POWER OFF", 0xFF3E5047, 1);
            s.drawCenteredText(x + w / 2, y + h / 2 + 2, "PRESS [PWR]", 0xFF2B3A33, 1);
            s.applyScanlines(x, y, w, h);
            return;
        }
        if (st.scrambled()) {
            s.drawScrambledStatic(x, y, w, h, "SCRAMBLED", "NO CARRIER", System.currentTimeMillis());
            return;
        }

        // Lit phosphor display background
        s.fillRect(x, y, w, h, TacticalTheme.SCREEN_BG);

        // Top frequency + classic mobile signal bars header bar
        s.fillRect(x, y, w, 13, TacticalTheme.SCREEN_HEADER);
        s.drawHLine(x, y + 13, w, TacticalTheme.SCREEN_BORDER_DIM);
        s.drawText(x + 4, y + 3, ch.frequencyMhz() + "MHZ", TacticalTheme.GREEN, 1);

        // Classic 5-bar stepped mobile signal icon (or classic red mobile offline icon)
        TacticalChrome.drawSignalIcon(s, x + w - 4, y + 11, 9, 5, st.signalPercent(), st.jammed());

        if (st.msgMode()) {
            drawSmsLcdView(s, x, y + 15, w, h - 15, ch, st);
        } else {
            drawHomeLcdView(s, x, y + 15, w, h - 15, ch, st);
        }

        // Subtle phosphor scanlines only across the glass LCD
        s.applyScanlines(x, y, w, h);
    }

    private static void drawHomeLcdView(PixelSurface s, int x, int y, int w, int h,
                                        RadioChannel ch, State st) {
        String netTag = (st.netCallsign() != null && !st.netCallsign().isBlank())
                ? ("NET: " + st.netCallsign())
                : "NET: SOLO";
        s.drawText(x + 4, y + 2, PixelFont.truncate(netTag, w - 38, 1), TacticalTheme.CYAN, 1);
        if (ch.guardChannel() > 0) {
            s.drawRightText(x + w - 4, y + 2, "G:CH" + ch.guardChannel(), TacticalTheme.AMBER, 1);
        }

        String chLine = String.format("CH %02d // %s", ch.activeChannel(), ch.channelTag());
        s.drawText(x + 4, y + 13, PixelFont.truncate(chLine, w - 8, 1), TacticalTheme.WHITE, 1);

        // Volume readout + recessed progress bar
        int volY = y + 25;
        s.drawText(x + 4, volY, "VOL", TacticalTheme.MUTED, 1);
        String pct = ch.volumePercent() + "%";
        s.drawRightText(x + w - 4, volY, pct,
                ch.volumePercent() == 0 ? TacticalTheme.RED : TacticalTheme.GREEN, 1);
        int barX = x + 26;
        int barW = Math.max(24, w - 58);
        s.drawBar(barX, volY + 1, barW, 6, ch.volumePercent() / 100f,
                ch.volumePercent() == 0 ? TacticalTheme.RED : TacticalTheme.GREEN,
                0xFF07100D, TacticalTheme.SCREEN_BORDER_DIM);

        // 8 crisp channel selector boxes (matching Prototype 1!)
        int pillGap = 2;
        int pillW = (w - 8 - pillGap * 7) / 8;
        int pillH = 13;
        int py = y + 37;
        for (int i = 1; i <= 8; i++) {
            int px = x + 4 + (i - 1) * (pillW + pillGap);
            boolean sel = ch.activeChannel() == i;
            boolean grd = ch.guardChannel() == i;
            String pillId = PREFIX_CH_PILL + i;
            boolean hov = pillId.equals(st.hoveredId());

            if (sel) {
                // Subtle outer phosphor glow around active channel box
                s.fillRect(px - 1, py - 1, pillW + 2, pillH + 2, 0x333CF26E);
            }
            int bg = sel ? 0xFF1A5A32 : hov ? 0xFF193228 : grd ? 0xFF422E10 : 0xFF0C1A15;
            int border = sel ? TacticalTheme.GREEN : hov ? TacticalTheme.WHITE
                    : grd ? TacticalTheme.AMBER : TacticalTheme.SCREEN_BORDER_DIM;
            int fg = sel ? TacticalTheme.WHITE : grd ? TacticalTheme.AMBER : TacticalTheme.MUTED;

            s.fillRect(px, py, pillW, pillH, bg);
            s.drawRect(px, py, pillW, pillH, border);
            s.drawCenteredText(px + pillW / 2, py + 3, Integer.toString(i), fg, 1);
            s.registerHit(pillId, px, py, pillW, pillH, "Tune to Channel " + i);
        }
    }

    private static void drawSmsLcdView(PixelSurface s, int x, int y, int w, int h,
                                       RadioChannel ch, State st) {
        s.drawText(x + 4, y + 1, "SMS CH" + ch.activeChannel(), TacticalTheme.CYAN, 1);
        s.drawRightText(x + w - 4, y + 1, st.uppercase() ? "CAPS" : "LOW", TacticalTheme.AMBER, 1);

        int listH = h - 26;
        int maxLines = Math.max(1, listH / 9);
        List<SmsEntry> msgs = st.recentMessages();
        int ly = y + 10;
        if (msgs == null || msgs.isEmpty()) {
            s.drawText(x + 4, ly + 4, "(NO RADIO MSGS)", TacticalTheme.MUTED, 1);
        } else {
            int start = Math.max(0, msgs.size() - maxLines);
            for (int i = start; i < msgs.size(); i++) {
                SmsEntry e = msgs.get(i);
                String who = e.outgoing() ? ">" : e.sender().substring(0, Math.min(4, e.sender().length()));
                String line = PixelFont.truncate(who + ":" + e.text(), w - 8, 1);
                int col = e.outgoing() ? TacticalTheme.GREEN
                        : e.jammed() ? TacticalTheme.RED
                        : e.signalPercent() >= 50 ? TacticalTheme.CYAN : TacticalTheme.AMBER;
                s.drawText(x + 4, ly, line, col, 1);
                ly += 9;
            }
        }

        // Draft compose bar at bottom of LCD
        int cy = y + h - 14;
        s.fillRect(x + 3, cy, w - 6, 12, 0xFF0E231A);
        s.drawRect(x + 3, cy, w - 6, 12, TacticalTheme.GREEN);
        String draft = st.smsDraft() != null ? st.smsDraft() : "";
        int maxChars = Math.max(8, (w - 16) / PixelFont.ADVANCE);
        String shown = draft.length() > maxChars ? draft.substring(draft.length() - maxChars) : draft;
        s.drawText(x + 5, cy + 3, ">" + shown + (st.blinkOn() ? "_" : ""), TacticalTheme.WHITE, 1);
    }

    /** Returns true if {@code x, y} falls inside the handheld radio body or PTT paddle. */
    public static boolean containsBody(int x, int y) {
        boolean inMain = x >= BODY_X && x < BODY_X + BODY_W && y >= BODY_Y && y < BODY_Y + BODY_H;
        boolean inPtt = x >= 0 && x < BODY_X && y >= BODY_Y + 26 && y < BODY_Y + 68;
        return inMain || inPtt;
    }
}
