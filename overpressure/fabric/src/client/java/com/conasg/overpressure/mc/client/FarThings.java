package com.conasg.overpressure.mc.client;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

/**
 * Lets another mod draw things that are farther away than the game draws anything, such as aircraft, in the right order
 * with the clouds of explosions: those behind a cloud first, those in front of it after it.
 */
public final class FarThings {

    /**
     * What is needed to draw one frame.
     *
     * @param screen    the finished picture, without the player's hands
     * @param solid     its depth without anything see-through
     * @param far       how many blocks away land drawn by another mod is; below 1 there is none
     * @param zeroToOne whether depth on the screen runs from 0 to 1, or from -1
     * @param sunX      the way to the sun or moon, as sunY and sunZ
     * @param dayLight  1 at noon
     * @param thermal   whether the alpha of the picture says how warm things are
     */
    public record Frame(Matrix4f projection, Matrix4f viewRot, Vec3 eye, float partialTick, boolean zeroToOne, int width, int height,
                        GpuTextureView screen, GpuTextureView solid, GpuTextureView far,
                        float sunX, float sunY, float sunZ, float dayLight, boolean thermal) {}

    /**
     * Where the player or a camera looks from, and by which light.
     *
     * @param dot how large a dot on the screen is, seen one block away
     */
    public record View(Vec3 eye, float partialTick, double dot, float sunX, float sunY, float sunZ, float dayLight) {}

    /** Whoever draws them. */
    public interface Painter {
        /** @return whether there is anything to draw in this frame */
        boolean prepare(View view);

        boolean isAnyBetween(double from, double to);

        /** Draws what is farther than {@code from} blocks and no farther than {@code to}. */
        void draw(Frame frame, double from, double to);
    }

    @Nullable
    private static Painter painter;
    private static boolean wanted;
    private static boolean wantedByPlayer;
    private static boolean wantedByCamera;

    private FarThings() {}

    public static void setPainter(Painter one) {
        painter = one;
    }

    /** @param remote for a camera's screen, not for the player's own eyes */
    static boolean prepare(boolean remote, View view) {
        Painter one = painter;
        wanted = one != null && one.prepare(view);
        if (remote) {
            wantedByCamera = wanted;
        } else {
            wantedByPlayer = wanted;
        }
        return wanted;
    }

    /** Whether there is something in the picture that is being drawn. */
    static boolean isWanted() {
        return wanted;
    }

    /** Whether there was something in any of the last pictures. */
    static boolean isWantedAnywhere() {
        return wantedByPlayer || wantedByCamera;
    }

    static boolean isAnyBetween(double from, double to) {
        Painter one = painter;
        return wanted && one != null && one.isAnyBetween(from, to);
    }

    static void draw(Frame frame, double from, double to) {
        Painter one = painter;
        if (wanted && one != null && from < to && one.isAnyBetween(from, to)) {
            one.draw(frame, from, to);
        }
    }
}
