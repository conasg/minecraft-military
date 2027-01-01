package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * What is seen through a scope: a round picture with black round it, a cross, and below that a mark for each hundred blocks
 * to hold on something farther away. At the lower left a row of posts tells how far that is: whoever is as tall as the
 * post with a 3 stands 300 blocks away.
 */
public final class GunScope {

    /** Black with a round opening, shared with the sights of turrets. */
    private static final Identifier MASK = ModernWarfare.id("textures/gui/gunner_sight.png");
    private static final int MASK_SIZE = 512;
    /** How large the mask is drawn, as a share of the screen's height, and how large its opening then is from the middle. */
    private static final double SHARE = 0.98;
    private static final double OPENING = 0.468;
    /** How much larger the opening is at first. It closes round the picture as the eye gets there. */
    private static final double WIDER = 2.4;
    private static final int BLACK = 0xFF000000;
    private static final int LINE = 0xE0101010;
    /** Of the lines on a thermal picture, where both black and white would be lost. */
    private static final int BRIGHT = 0xFFFF9A2E;
    private static final int RED = 0xFFE8382A;
    /** Where the heavy lines begin, as a share of the opening. */
    private static final double HEAVY_FROM = 0.4;
    private static final int[] MARKS = {200, 300, 400, 500, 600};
    /** Marks closer together than this many lines can not be told apart. */
    private static final double NEAREST = 3.4;
    private static final int[] POSTS = {100, 200, 300, 400, 500};
    private static final double TALL = 1.8;
    /** Lines are one dot of the screen wide for each this many dots of its height. */
    private static final int DOTS = 700;

    private GunScope() {
    }

    public static void draw(GuiGraphicsExtractor g, float partialTick) {
        Minecraft mc = Minecraft.getInstance();
        GunKind kind = GunHands.held();
        if (kind == null) {
            return;
        }
        if (kind.huntsAir()) {
            if (GunHands.aimed(partialTick) > 0.7f && mc.options.getCameraType().isFirstPerson()) {
                GunCamera.drawOpenSight(g, mc, partialTick);
            }
            return;
        }
        float there = GunHands.atScope(partialTick);
        if (there <= 0) {
            return;
        }
        if (kind.hasThermalCamera()) {
            GunCamera.draw(g, mc, there, partialTick);
            return;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        mask(g, w, h, 1 + WIDER * (1 - there));
        if (there < 0.6f) {
            return;
        }
        // In dots of the screen, as those of the menus are too coarse for the marks
        float dot = (float) mc.getWindow().getGuiScale();
        g.pose().pushMatrix();
        g.pose().scale(1 / dot, 1 / dot);
        marks(g, mc, kind, mc.getWindow().getWidth(), mc.getWindow().getHeight());
        g.pose().popMatrix();
    }

    private static void marks(GuiGraphicsExtractor g, Minecraft mc, GunKind kind, int w, int h) {
        int x = w / 2;
        int y = h / 2;
        int edge = (int) (h * OPENING);
        int line = Math.max(1, Math.round((float) h / DOTS));
        int heavy = (int) (edge * HEAVY_FROM);
        int gap = 6 * line;
        // Heavy lines from the rim, fine ones to the middle, and a red dot there to be seen against dark things
        for (int side = -1; side <= 1; side += 2) {
            bar(g, x + side * heavy, y - 2 * line, x + side * edge, y + 3 * line);
            bar(g, x + side * gap, y, x + side * heavy, y + line);
        }
        bar(g, x, y - heavy, x + line, y - gap);
        bar(g, x - 2 * line, y - edge, x + 3 * line, y - heavy);
        bar(g, x, y + gap, x + line, y + edge);
        g.fill(x, y, x + line, y + line, RED);

        double scale = h / 2.0 / Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2);
        double between = (kind.holdOver(400) - kind.holdOver(300)) * scale;
        int every = between >= NEAREST * line ? 1 : 2;
        for (int i = every - 1; i < MARKS.length; i += every) {
            int at = y + (int) Math.round(Math.tan(kind.holdOver(MARKS[i])) * scale);
            int wide = (16 - 2 * i) * line;
            bar(g, x - wide, at, x + wide + line, at + line);
            // The numbers stand on either side in turn, as there is no room for all on one
            String name = Integer.toString(MARKS[i] / 100);
            boolean right = i / every % 2 == 0;
            text(g, mc, name, right ? x + wide + 6 * line : x - wide - 5 * line - mc.font.width(name) * line, at - 3 * line, line);
        }
        int left = x - (int) (edge * 0.62);
        int foot = y + (int) (edge * 0.52);
        int apart = 14 * line;
        bar(g, left - 6 * line, foot, left + (POSTS.length - 1) * apart + 7 * line, foot + line);
        for (int i = 0; i < POSTS.length; i++) {
            int tall = (int) Math.round(TALL / POSTS[i] * scale);
            int at = left + i * apart;
            bar(g, at, foot - tall, at + line, foot);
            bar(g, at - 3 * line, foot - tall, at + 4 * line, foot - tall + line);
            text(g, mc, Integer.toString(POSTS[i] / 100), at - 2 * line, foot + 5 * line, line);
        }
    }

    private static void text(GuiGraphicsExtractor g, Minecraft mc, String text, int x, int y, int size) {
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(size, size);
        g.text(mc.font, text, 0, 0, line(), false);
        g.pose().popMatrix();
    }

    private static int line() {
        return GunHands.isThermal() ? BRIGHT : LINE;
    }

    /** A line, whichever end comes first. */
    private static void bar(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1) {
        g.fill(Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1), line());
    }

    /** @param wider how much larger than for a scope */
    static void mask(GuiGraphicsExtractor g, int w, int h, double wider) {
        int size = (int) Math.round(h * SHARE * wider);
        int x = (w - size) / 2;
        int y = (h - size) / 2;
        g.blit(RenderPipelines.GUI_TEXTURED, MASK, x, y, 0f, 0f, size, size, MASK_SIZE, MASK_SIZE, MASK_SIZE, MASK_SIZE);
        if (x > 0) {
            g.fill(0, 0, x, h, BLACK);
            g.fill(x + size, 0, w, h, BLACK);
        }
        if (y > 0) {
            g.fill(0, 0, w, y, BLACK);
            g.fill(0, y + size, w, h, BLACK);
        }
    }
}
