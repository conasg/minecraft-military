package com.conasg.modernwarfare.mc.client.mortar;

import com.conasg.modernwarfare.core.mortar.MortarLay;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.conasg.modernwarfare.mc.mortar.MortarEntity.Report;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/**
 * What the player at a mortar's sight reads: how far it is set to, how far it is turned, what the tablet wants, and where the
 * last round fell. The marks to each side of the middle are ten blocks apart at the distance it is set to.
 */
public final class MortarHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xC0559C5F;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFB8BDC0;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int SHADE = 0x90000000;
    private static final int APART = 10;
    private static final int MOST_MARKS = 8;
    /** How near each wheel has to be for the tablet to call it set. */
    private static final double TURNED = 0.25;
    private static final double SET = 1.5;

    private MortarHud() {
    }

    public static void draw(GuiGraphicsExtractor g, float partialTick) {
        MortarEntity mortar = MortarSight.mortar();
        Minecraft mc = Minecraft.getInstance();
        if (mortar == null) {
            return;
        }
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2;
        double distance = mortar.distance(partialTick);
        if (mc.options.getCameraType().isFirstPerson()) {
            drawMarks(g, mc, x, y, distance);
        }

        Font font = mc.font;
        int line = y + 18; // well above the place for the game's own messages
        Component set = Component.translatable("gui.modern_warfare.mortar.distance", Math.round(distance));
        text(g, font, set, x, line, WHITE);
        double turned = Math.toDegrees(mortar.turned());
        Component way = Math.abs(turned) < 0.05 ? Component.translatable("gui.modern_warfare.mortar.turned_none")
                : Component.translatable("gui.modern_warfare.mortar.turned_" + (turned > 0 ? "left" : "right"), degrees(turned));
        boolean end = Math.abs(mortar.turned()) > MortarLay.TURNS - 1e-3;
        text(g, font, end ? Component.translatable("gui.modern_warfare.mortar.end", way) : way, x, line + 11, end ? AMBER : GREY);
        drawReport(g, font, mortar, x, line + 22);
        if (!Double.isNaN(mortar.bearing())) {
            drawTarget(g, font, mortar, distance, partialTick, x, y - 62);
        }
        if (!mortar.isFirm()) {
            text(g, font, Component.translatable("gui.modern_warfare.mortar.loose"), x, line + (mortar.report() == Report.NONE ? 22 : 33), AMBER);
        }
        if (MortarSight.showsKeys()) {
            drawKeys(g, mc, 8, 8);
        }
    }

    private static String degrees(double angle) {
        return String.format(Locale.ROOT, "%.1f", Math.abs(angle));
    }

    private static void text(GuiGraphicsExtractor g, Font font, Component what, int middle, int y, int colour) {
        int wide = font.width(what);
        g.fill(middle - wide / 2 - 3, y - 1, middle + wide / 2 + 3, y + 10, SHADE);
        g.text(font, what, middle - wide / 2, y, colour, true);
    }

    private static void drawMarks(GuiGraphicsExtractor g, Minecraft mc, int x, int y, double distance) {
        g.fill(x, y - 40, x + 1, y - 5, GREEN);
        g.fill(x, y + 5, x + 1, y + 13, GREEN);
        double fov = Math.toRadians(mc.gameRenderer.mainCamera().getFov());
        double apart = g.guiHeight() / 2.0 / Math.tan(fov / 2) * APART / distance;
        for (int i = 1; i <= MOST_MARKS && apart * i < g.guiWidth() * 0.42; i++) {
            int out = (int) Math.round(apart * i);
            int tall = i % 5 == 0 ? 7 : 4;
            g.fill(x - out, y - tall, x - out + 1, y + tall, i % 5 == 0 ? GREEN : DIM);
            g.fill(x + out, y - tall, x + out + 1, y + tall, i % 5 == 0 ? GREEN : DIM);
        }
        int reach = (int) Math.min(g.guiWidth() * 0.42, apart * MOST_MARKS);
        g.fill(x - reach, y, x - 5, y + 1, DIM);
        g.fill(x + 6, y, x + reach, y + 1, DIM);
    }

    private static void drawReport(GuiGraphicsExtractor g, Font font, MortarEntity mortar, int x, int y) {
        Report report = mortar.report();
        if (report == Report.NONE) {
            return;
        }
        text(g, font, switch (report) {
            case FLYING -> Component.translatable("gui.modern_warfare.mortar.flying");
            case SEEN -> MortarEntity.told(mortar.landing());
            default -> Component.translatable("gui.modern_warfare.mortar.unseen");
        }, x, y, report == Report.SEEN ? GREEN : report == Report.FLYING ? AMBER : GREY);
    }

    /** What the tablet says to do. The player still has to turn the wheels. */
    private static void drawTarget(GuiGraphicsExtractor g, Font font, MortarEntity mortar, double distance, float partialTick, int x, int y) {
        double turn = MortarLay.toTurn(mortar.heading(partialTick), mortar.bearing());
        if (!MortarLay.reaches(mortar.middle(), mortar.bearing())) {
            text(g, font, Component.translatable("gui.modern_warfare.mortar.beyond"), x, y, RED);
            return;
        }
        double off = Math.toDegrees(turn);
        boolean turned = Math.abs(off) < TURNED;
        Component way = turned ? Component.translatable("gui.modern_warfare.mortar.turn_done")
                : Component.translatable("gui.modern_warfare.mortar.turn_" + (off > 0 ? "left" : "right"), degrees(off));
        text(g, font, way, x, y, turned ? GREEN : AMBER);
        double dial = mortar.dial();
        boolean known = !Double.isNaN(dial);
        boolean set = known && Math.abs(dial - distance) < SET;
        text(g, font, !known ? Component.translatable("gui.modern_warfare.mortar.out_of_range") : set ? Component.translatable("gui.modern_warfare.mortar.set_done")
                : Component.translatable("gui.modern_warfare.mortar.set", Math.round(dial)), x, y + 12, !known ? RED : set ? GREEN : AMBER);
    }

    private static void drawKeys(GuiGraphicsExtractor g, Minecraft mc, int x, int y) {
        var keys = mc.options;
        String[] names = {keys.keyLeft.getTranslatedKeyMessage().getString() + " " + keys.keyRight.getTranslatedKeyMessage().getString(),
                keys.keyUp.getTranslatedKeyMessage().getString() + " " + keys.keyDown.getTranslatedKeyMessage().getString(),
                Component.translatable("gui.modern_warfare.keys.wheel").getString(), keys.keyUse.getTranslatedKeyMessage().getString()};
        String[] jobs = {"turn", "distance", "zoom", "leave"};
        int wide = 0;
        for (String name : names) {
            wide = Math.max(wide, mc.font.width(name));
        }
        g.fill(x - 4, y - 4, x + wide + 70, y + names.length * 12 + 1, SHADE);
        for (int i = 0; i < names.length; i++) {
            g.text(mc.font, names[i], x, y + i * 12, WHITE, true);
            g.text(mc.font, Component.translatable("gui.modern_warfare.mortar.key." + jobs[i]), x + wide + 8, y + i * 12, GREY, true);
        }
    }
}
