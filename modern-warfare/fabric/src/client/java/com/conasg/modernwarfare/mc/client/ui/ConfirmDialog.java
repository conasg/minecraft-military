package com.conasg.modernwarfare.mc.client.ui;

import com.conasg.modernengineering.core.ui.PixelSurface;
import com.conasg.modernengineering.mc.client.display.CrtPixelFont;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Asks before something that is hard to take back. It lies over the whole screen of a device, and nothing under it can be
 * clicked meanwhile.
 *
 * @param yes    what the button that does it says
 * @param accent the colour of the frame and of that button
 */
public record ConfirmDialog(String title, String text, String yes, int accent, Runnable job, long openedMs) {
    public static final String BTN_YES = "dlg:yes";
    public static final String BTN_NO = "dlg:no";
    private static final String BEHIND = "dlg:behind";

    private static final int WIDTH = 270;
    private static final int LINE = 11;
    /** The second click of a double click must not answer a question nobody has read. */
    private static final long TOO_SOON_MS = 400;

    public ConfirmDialog(String title, String text, String yes, int accent, Runnable job) {
        this(title, text, yes, accent, job, System.currentTimeMillis());
    }

    /** Draws it in the middle of the given screen. */
    public void draw(PixelSurface c, int x, int y, int w, int h, @Nullable String hovered) {
        c.fillRect(x, y, w, h, 0xC0020504);
        c.registerHit(BEHIND, x, y, w, h);
        List<String> lines = lines();
        int tall = 62 + lines.size() * LINE;
        int left = x + (w - WIDTH) / 2;
        int top = y + (h - tall) / 2;
        c.fillRect(left, top, WIDTH, tall, PixelSurface.BG_PANEL);
        c.drawRect(left, top, WIDTH, tall, accent);
        c.fillRect(left + 1, top + 1, WIDTH - 2, 16, PixelSurface.BG_HEADER);
        c.drawText(left + 10, top + 6, CrtPixelFont.truncate(title.toUpperCase(Locale.ROOT), WIDTH - 20, 1), accent, 1);
        for (int i = 0; i < lines.size(); i++) {
            c.drawText(left + 10, top + 25 + i * LINE, lines.get(i), PixelSurface.WHITE, 1);
        }
        int buttonY = top + tall - 26;
        int buttonW = (WIDTH - 28) / 2;
        c.button(BTN_NO, left + 10, buttonY, buttonW, 16, "CANCEL", PixelSurface.GREEN, true, BTN_NO.equals(hovered), 1);
        c.button(BTN_YES, left + 18 + buttonW, buttonY, buttonW, 16, yes, accent, true, BTN_YES.equals(hovered), 1);
    }

    /** Takes a click on the screen it lies over. Returns whether the question has been answered. */
    public boolean click(@Nullable String hit) {
        if (BTN_NO.equals(hit)) {
            return true;
        }
        if (!BTN_YES.equals(hit) || System.currentTimeMillis() - openedMs < TOO_SOON_MS) {
            return false;
        }
        job.run();
        return true;
    }

    private List<String> lines() {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\n")) {
            StringBuilder line = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                if (!line.isEmpty() && CrtPixelFont.measure(line + " " + word, 1) > WIDTH - 20) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                line.append(line.isEmpty() ? "" : " ").append(word);
            }
            lines.add(line.toString());
        }
        return lines;
    }
}
