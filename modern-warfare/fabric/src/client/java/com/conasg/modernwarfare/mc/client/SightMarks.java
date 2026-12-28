package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** Shared screen-projection and target-frame helpers for aircraft sights and shoulder-launched seekers. */
public final class SightMarks {

    private SightMarks() {
    }

    /** A place on the screen. */
    public record Spot(int x, int y) {
    }

    /** Where something in the world is on the screen, or null if it is behind the player or off to the side. */
    @Nullable
    public static Spot spot(GuiGraphicsExtractor g, Vec3 at) {
        Camera camera = Minecraft.getInstance().gameRenderer.mainCamera();
        Vec3 to = at.sub(Conv.core(camera.position()));
        double ahead = dot(to, camera.forwardVector());
        if (ahead <= 0.1) {
            return null;
        }
        double scale = g.guiHeight() / 2.0 / Math.tan(Math.toRadians(camera.getFov()) / 2) / ahead;
        int x = g.guiWidth() / 2 - (int) Math.round(dot(to, camera.leftVector()) * scale);
        int y = g.guiHeight() / 2 - (int) Math.round(dot(to, camera.upVector()) * scale);
        return x < 8 || y < 8 || x > g.guiWidth() - 8 || y > g.guiHeight() - 8 ? null : new Spot(x, y);
    }

    private static double dot(Vec3 a, org.joml.Vector3fc b) {
        return a.x() * b.x() + a.y() * b.y() + a.z() * b.z();
    }

    /** The visual centre of a target entity at this partial tick. */
    public static Vec3 middle(Entity target, float partialTick) {
        return target instanceof VehicleEntity one ? one.state(partialTick).toWorld(one.spec().balance())
                : Conv.core(target.getPosition(partialTick)).add(0, target.getBbHeight() / 2, 0);
    }

    /** Four corner brackets around a target on screen. */
    public static void corners(GuiGraphicsExtractor g, Spot at, int half, int colour) {
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                int cx = at.x + sx * half;
                int cy = at.y + sy * half;
                g.fill(Math.min(cx, cx - sx * 5), cy, Math.max(cx, cx - sx * 5) + 1, cy + 1, colour);
                g.fill(cx, Math.min(cy, cy - sy * 5), cx + 1, Math.max(cy, cy - sy * 5) + 1, colour);
            }
        }
    }
}
