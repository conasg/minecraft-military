package com.conasg.modernwarfare.mc.client.medic;

import com.conasg.modernwarfare.core.medic.LastMoments;
import com.conasg.modernwarfare.mc.medic.Wounds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/** The player lies there wounded: it slowly goes black and quiet, their heart beats slower, and all they can still do is give up. */
public final class LastView {

    private static final int BAR = 90;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFB8BDC0;
    private static final int RED = 0xFFFF5A46;
    /** Ticks in which the sight comes back to somebody who was saved. */
    private static final float COMES_BACK = 30;

    private static float dark;
    private static float darkBefore;
    private static int held;
    private static boolean letGo;
    private static boolean asked;
    private static int beat;
    @Nullable
    private static SoundInstance heart;

    private LastView() {
    }

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(LastView::tick);
    }

    /** Whether the player themself is wounded. */
    public static boolean isOn() {
        return Wounds.is(Minecraft.getInstance().player);
    }

    private static void tick(Minecraft mc) {
        LocalPlayer player = mc.player;
        darkBefore = dark;
        if (player == null || mc.level == null) {
            dark = 0;
            return;
        }
        Wounds.Time time = Wounds.time(player);
        if (time == null) {
            held = 0;
            letGo = false;
            asked = false;
            beat = 0;
            if (player.isAlive()) { // whoever died goes on seeing what they saw last
                dark = player.tickCount < 2 ? 0 : Math.max(0, dark - 1 / COMES_BACK);
            }
            return;
        }
        double left = time.left((double) mc.level.getGameTime());
        dark = Mth.lerp(0.2f, dark, (float) LastMoments.darkness(left));
        if (mc.gui.screen() != null && !(mc.gui.screen() instanceof PauseScreen) && !(mc.gui.screen() instanceof ChatScreen)) {
            mc.gui.setScreen(null);
        }
        if (--beat <= 0) {
            beat = LastMoments.beat(left);
            heart = SimpleSoundInstance.forUI(SoundEvents.WARDEN_HEARTBEAT, 1.0f, (float) LastMoments.beatLoudness(left));
            mc.getSoundManager().play(heart);
        }
        // They may have been firing when they were hit, so the button counts only from the next press
        boolean down = mc.options.keyAttack.isDown() && mc.gui.screen() == null;
        letGo |= !down;
        held = down && letGo ? held + 1 : 0;
        if (held >= LastMoments.GIVES_UP && !asked) {
            asked = true;
            ClientPlayNetworking.send(Wounds.GiveUp.INSTANCE);
        }
    }

    /** How much of a sound is left to be heard, from 0 to 1. */
    public static float hears(SoundInstance sound) {
        return sound == heart ? 1 : 1 - deafness();
    }

    public static float deafness() {
        Minecraft mc = Minecraft.getInstance();
        Wounds.Time time = mc.player == null || mc.level == null ? null : Wounds.time(mc.player);
        return time == null ? 0 : (float) LastMoments.deafness(time.left((double) mc.level.getGameTime()));
    }

    /** @return whether nothing else belongs on the screen */
    public static boolean draw(GuiGraphicsExtractor g, float partial) {
        float black = Mth.lerp(partial, darkBefore, dark);
        if (black <= 0.004f) {
            return false;
        }
        int w = g.guiWidth();
        int h = g.guiHeight();
        g.fill(0, 0, w, h, Mth.ceil(255 * black) << 24);
        // It closes in from the edges
        int reach = (int) (Math.min(w, h) * (0.20f + 0.35f * black));
        int edge = Mth.ceil(255 * Math.min(1, black * 1.6f)) << 24;
        g.fillGradient(0, 0, w, reach, edge, 0);
        g.fillGradient(0, h - reach, w, h, 0, edge);
        for (int i = 0; i < reach; i += 2) {
            int shade = (int) ((edge >>> 24) * Mth.square(1 - i / (float) reach)) << 24;
            g.fill(i, 0, i + 2, h, shade);
            g.fill(w - i - 2, 0, w - i, h, shade);
        }
        Minecraft mc = Minecraft.getInstance();
        Wounds.Time time = mc.player == null || mc.level == null ? null : Wounds.time(mc.player);
        if (time == null) {
            return mc.player != null && !mc.player.isAlive();
        }
        int y = h * 2 / 3;
        int seconds = Mth.ceil((time.until() - mc.level.getGameTime()) / 20.0);
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.wounded"), w / 2, y, RED);
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.wounded.seconds", Math.max(0, seconds)), w / 2, y + 12, WHITE);
        g.fill(w / 2 - BAR / 2, y + 26, w / 2 + BAR / 2, y + 28, 0x60FFFFFF);
        g.fill(w / 2 - BAR / 2, y + 26, w / 2 - BAR / 2 + (int) (BAR * time.left(mc.level.getGameTime() + partial)), y + 28, RED);
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.wounded.give_up", mc.options.keyAttack.getTranslatedKeyMessage()), w / 2, y + 36, GREY);
        if (held > 0) {
            int done = (int) (BAR * Math.min(1, (held + partial) / LastMoments.GIVES_UP));
            g.fill(w / 2 - BAR / 2, y + 48, w / 2 + BAR / 2, y + 50, 0x60FFFFFF);
            g.fill(w / 2 - BAR / 2, y + 48, w / 2 - BAR / 2 + done, y + 50, WHITE);
        }
        return true;
    }
}
