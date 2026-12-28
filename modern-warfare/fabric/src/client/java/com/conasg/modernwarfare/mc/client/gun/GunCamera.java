package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.SeekerLock;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.SightMarks;
import com.conasg.modernwarfare.mc.gun.GunSeeker;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** What is seen and heard through a locking launcher sight: Javelin's thermal eyepiece and Stinger's open ring sight. */
final class GunCamera {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    /** How large the opening is, measured in those of a scope, and how much larger it is at first. */
    private static final double OPENING = 1.3;
    private static final double WIDER = 2.0;
    private static final int GAP = 6;
    private static final int LINE = 26;
    /** Lines of text are this share of the screen's height above and below the middle. */
    private static final double TEXT = 0.36;
    private static final float SEEKER_VOLUME = 0.38f;

    private static GunSeeker.Lock lock = GunSeeker.Lock.EMPTY;
    private static final Player PLAYER = new Player();

    private GunCamera() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(GunSeeker.Lock.TYPE, (payload, ctx) -> lock = payload);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) -> reset());
    }

    static boolean isLocked() {
        return lock.status() == GunSeeker.Status.LOCKED;
    }

    static void reset() {
        lock = GunSeeker.Lock.EMPTY;
        PLAYER.play(null);
    }

    /** Plays the Stinger's IR seeker growl while acquiring an aircraft and steady high tone once locked. */
    static void tickAudio() {
        PLAYER.play(wantedTone());
    }

    @Nullable
    private static SoundEvent wantedTone() {
        GunKind kind = GunHands.held();
        if (kind == null || !kind.huntsAir() || !GunHands.isLoaded() || GunHands.isReloading() || GunHands.aimed(1.0f) < 0.9f) {
            return null;
        }
        return switch (lock.status()) {
            case SEEKING -> ModernWarfareSounds.SEEKER_SEARCH;
            case LOCKED -> ModernWarfareSounds.SEEKER_LOCKED;
            default -> null;
        };
    }

    /** Javelin thermal eyepiece HUD. */
    static void draw(GuiGraphicsExtractor g, Minecraft mc, float there, float partialTick) {
        int w = g.guiWidth();
        int h = g.guiHeight();
        GunScope.mask(g, w, h, OPENING + WIDER * (1 - there));
        if (there < 0.6f) {
            return;
        }
        int x = w / 2;
        int y = h / 2;
        for (int side = -1; side <= 1; side += 2) {
            g.fill(Math.min(x + side * GAP, x + side * LINE), y, Math.max(x + side * GAP, x + side * LINE) + 1, y + 1, GREEN);
            g.fill(x, Math.min(y + side * GAP, y + side * LINE), x + 1, Math.max(y + side * GAP, y + side * LINE) + 1, GREEN);
        }
        if (GunHands.isLoaded() && !GunHands.isReloading()) {
            drawLock(g, mc, x, y, partialTick, false);
        }
        int off = (int) (h * TEXT);
        boolean topAttack = mc.player == null || mc.player.getMainHandItem().getOrDefault(ModernWarfareRegistries.GUN_AUTOMATIC, true);
        Component mode = Component.translatable("gui.modern_warfare.gun." + (topAttack ? "top_attack" : "direct_attack"));
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.thermal")
                .append("  " + (int) GunHands.zoom() + "×  ").append(mode), x, y - off, GREEN);
        String trouble = GunHands.trouble();
        String state = GunHands.isReloading() ? "reloading" : trouble != null ? trouble : GunHands.isLoaded() ? "tube_on" : "no_tube";
        int colour = GunHands.isReloading() || trouble != null ? AMBER : GunHands.isLoaded() ? GREEN : RED;
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.gun." + state), x, y + off - 8, colour);
    }

    /** Stinger open-ring sight overlay: target brackets and seeker status without masking the screen. */
    static void drawOpenSight(GuiGraphicsExtractor g, Minecraft mc, float partialTick) {
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2;
        if (GunHands.isLoaded() && !GunHands.isReloading()) {
            drawLock(g, mc, x, y, partialTick, true);
        } else {
            String state = GunHands.isReloading() ? "reloading" : "no_tube";
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.gun." + state), x, y - 30,
                    GunHands.isReloading() ? AMBER : RED);
        }
        String trouble = GunHands.trouble();
        if (trouble != null) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.gun." + trouble), x, y + 26, AMBER);
        }
    }

    private static void drawLock(GuiGraphicsExtractor g, Minecraft mc, int x, int y, float partialTick, boolean airOnly) {
        GunSeeker.Lock current = lock;
        Entity target = mc.level == null || current.targetId() < 0 ? null : mc.level.getEntity(current.targetId());
        boolean ready = current.status() == GunSeeker.Status.LOCKED;
        int colour = ready ? GREEN : current.status() == GunSeeker.Status.SMOKE || current.status() == GunSeeker.Status.TOO_CLOSE ? RED : AMBER;
        if (current.held() > 0 || target != null) {
            SightMarks.Spot at = new SightMarks.Spot(x, y);
            if (target != null) {
                SightMarks.Spot seen = SightMarks.spot(g, SightMarks.middle(target, partialTick));
                if (seen != null) {
                    at = seen;
                }
            }
            int half = 9 + 9 * (SeekerLock.TAKES - current.held()) / SeekerLock.TAKES;
            SightMarks.corners(g, at, half, colour);
        }
        Component text = switch (current.status()) {
            case NONE -> Component.translatable(airOnly ? "gui.modern_warfare.gun.no_aircraft" : "gui.modern_warfare.gun.no_target");
            case SEEKING -> Component.translatable("gui.modern_warfare.gun.locking");
            case LOCKED -> target != null
                    ? Component.translatable("gui.modern_warfare.gun.locked", target.getDisplayName())
                    : Component.translatable("gui.modern_warfare.gun.locked_far");
            case SMOKE -> Component.translatable("gui.modern_warfare.gun.smoke");
            case TOO_CLOSE -> Component.translatable("gui.modern_warfare.gun.too_close");
        };
        g.centeredText(mc.font, text, x, y - 30, colour);
    }

    /** Keeps one tone going, or none. */
    private static final class Player {

        @Nullable
        private SeekerTone tone;

        void play(@Nullable SoundEvent wanted) {
            if (tone != null && (wanted == null || tone.isStopped() || tone.tune != wanted)) {
                tone.silence();
                tone = null;
            }
            if (tone == null && wanted != null) {
                tone = new SeekerTone(wanted);
                Minecraft.getInstance().getSoundManager().play(tone);
            }
        }
    }

    private static final class SeekerTone extends AbstractTickableSoundInstance {

        final SoundEvent tune;

        SeekerTone(SoundEvent sound) {
            super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            tune = sound;
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = SEEKER_VOLUME;
        }

        void silence() {
            stop();
        }

        @Override
        public void tick() {
            if (wantedTone() != tune) {
                stop();
            }
        }
    }
}
