package com.conasg.modernwarfare.mc.client.jammer;

import com.conasg.modernwarfare.core.jammer.JammerBeam;
import com.conasg.modernwarfare.mc.client.SightMarks;
import com.conasg.modernwarfare.mc.jammer.DroneJamming;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** What somebody with a drone jammer reads while it is on: how wide the beam is, and how far a drone's link is worn down. */
public final class JammerHud {

    private static final int GREY = 0xFFB8BDC0;
    private static final int AMBER = 0xFFFFD24A;
    private static final int GREEN = 0xFF8FE07A;
    private static final int SHADE = 0x80101214;
    private static final int BAR = 80;

    /** A drone that has lost its link soon sinks out of the beam, so for this many ticks it is still said. */
    private static final int SAID_FOR = 40;

    private static DroneJamming.News news = DroneJamming.News.NOTHING;
    private static int lostAt = -SAID_FOR;

    private JammerHud() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(DroneJamming.News.TYPE, (payload, ctx) -> news = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> news = DroneJamming.News.NOTHING);
    }

    /** @param on whether it is transmitting */
    public static void draw(GuiGraphicsExtractor g, boolean on, float aimed) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.options.getCameraType().isFirstPerson() || (!on && aimed < 0.9f)) {
            return;
        }
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2;
        int now = mc.player == null ? 0 : mc.player.tickCount;
        if (news.percent() >= 100) {
            lostAt = now;
        }
        boolean lost = news.percent() >= 100 || (news.drones() == 0 && now - lostAt < SAID_FOR && now >= lostAt);
        int colour = !on || (news.drones() == 0 && !lost) ? GREY : lost ? GREEN : AMBER;
        double scale = g.guiHeight() / 2.0 / Math.tan(Math.toRadians(mc.gameRenderer.mainCamera().getFov()) / 2);
        // The corners of a square lie further out than its sides
        int half = (int) Math.round(Math.tan(Math.toRadians(JammerBeam.EDGE)) * scale / Math.sqrt(2));
        SightMarks.corners(g, new SightMarks.Spot(x, y), half, colour);
        if (!on) {
            return;
        }
        Component text = lost ? Component.translatable("gui.modern_warfare.jammer.lost")
                : news.drones() == 0 ? Component.translatable("gui.modern_warfare.jammer.nothing")
                : Component.translatable("gui.modern_warfare.jammer.jamming", news.percent());
        // Above the beam, as the jammer itself is below
        int top = y - half - 11;
        if (news.drones() > 0 || lost) {
            g.fill(x - BAR / 2 - 1, top, x + BAR / 2 + 1, top + 5, SHADE);
            g.fill(x - BAR / 2, top + 1, x - BAR / 2 + BAR * (lost ? 100 : news.percent()) / 100, top + 4, colour);
        }
        g.centeredText(mc.font, text, x, top - 11, colour);
    }
}
