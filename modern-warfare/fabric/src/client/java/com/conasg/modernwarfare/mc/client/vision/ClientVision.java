package com.conasg.modernwarfare.mc.client.vision;

import com.conasg.modernwarfare.core.vision.VisionProfile;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Decides which night-vision or thermal device, if any, the player is looking through.
 *
 * <p>Each kind of device registers one {@link Source}. Everything that draws or lights the view asks
 * {@link #active()} and reads only the {@link VisionProfile}, so it never needs to know which device
 * is in use. To add a device (a weapon sight, a camera), register a source for it.
 */
public final class ClientVision {

    /** One kind of vision device. Called several times a frame, so keep it cheap. */
    @FunctionalInterface
    public interface Source {
        /** The device's current settings, or null while the player is not looking through it. */
        @Nullable
        VisionProfile current(Minecraft mc);
    }

    private static final List<Source> SOURCES = new CopyOnWriteArrayList<>();

    private ClientVision() {
    }

    /** Adds a device. When several are in use at once, the one registered first is shown. */
    public static void register(Source source) {
        SOURCES.add(source);
    }

    @Nullable
    public static VisionProfile active() {
        Minecraft mc = Minecraft.getInstance();
        for (Source source : SOURCES) {
            VisionProfile profile = source.current(mc);
            if (profile != null) {
                return profile;
            }
        }
        return null;
    }

    public static boolean isActive() {
        return active() != null;
    }

    /** Whether the active device intensifies light, so dark places should be rendered lit. */
    public static boolean amplifiesLight() {
        VisionProfile profile = active();
        return profile != null && profile.sensor().amplifiesLight();
    }

    /** Whether the view is through the player's own eyes, and not a drone or other camera. */
    public static boolean throughOwnEyes(Minecraft mc) {
        return mc.player != null && mc.getCameraEntity() == mc.player;
    }
}
