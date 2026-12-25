package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.NoseAim;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.Sightline;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** What an aircraft's crew see of their weapons: what is chosen and left, where it would go, and what a missile has found. */
final class ArmsHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int HINT_TICKS = 200;
    /** How near the gun must be to where it should be to count as there, in degrees. */
    private static final double ON = 1.0;

    private ArmsHud() {
    }

    /** A place on the screen. */
    private record Spot(int x, int y) {
    }

    /** Where something in the world is on the screen, or null if it is behind the player or off to the side. */
    @Nullable
    private static Spot spot(GuiGraphicsExtractor g, Vec3 at) {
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

    static void draw(GuiGraphicsExtractor g, LocalPlayer player, VehicleEntity vehicle, int left, int right, int top, float partialTick) {
        VehicleArms arms = vehicle.arms();
        int seat = vehicle.seatOf(player);
        if (arms == null || seat < 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        int x = g.guiWidth() / 2;
        int y = g.guiHeight() / 2;
        ShellKind chosen = AirSight.kind();
        int line = top;
        for (ShellKind kind : arms.choices(seat)) {
            int rounds = arms.store().rounds(kind);
            int colour = rounds == 0 ? RED : kind == chosen ? GREEN : DIM;
            if (kind == chosen) {
                g.fill(left - 5, line + 1, left - 3, line + 7, colour);
            }
            g.text(mc.font, Component.translatable("gui.modern_warfare.arms." + kind.name().toLowerCase(Locale.ROOT), rounds), left, line, colour);
            line += 11;
        }
        int decoys = arms.store().decoys();
        g.text(mc.font, Component.translatable("gui.modern_warfare.arms.decoys", decoys), left, line, decoys == 0 ? RED : DIM);

        double range = arms.range(seat);
        g.text(mc.font, range < Sightline.FURTHEST ? Component.translatable("gui.modern_warfare.sight.range", String.format(Locale.ROOT, "%03d", Math.round(range)))
                : Component.translatable("gui.modern_warfare.sight.no_range"), right, top, DIM);
        if (AirSight.isOn()) {
            g.text(mc.font, Component.translatable("gui.modern_warfare.sight.zoom", (int) AirSight.magnification()), right, top + 11, GREEN);
            g.text(mc.font, Component.translatable(AirSight.isThermal() ? "gui.modern_warfare.sight.thermal" : "gui.modern_warfare.sight.day"), right, top + 22, GREEN);
            drawCross(g, x, y);
        } else if (!mc.options.getCameraType().isFirstPerson()) {
            g.fill(x - 5, y, x + 6, y + 1, GREEN);
            g.fill(x, y - 5, x + 1, y + 6, GREEN);
        }

        if (arms.store().rounds(chosen) == 0) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.empty"), x, y - 30, RED);
        } else {
            switch (chosen) {
                case ROCKET -> drawRockets(g, mc, arms, x, y);
                case HUNTER -> drawMissile(g, mc, arms, seat, x, y, partialTick);
                default -> drawGun(g, mc, arms, seat, x, y, partialTick);
            }
        }
        if (AirSight.ticks() < HINT_TICKS) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.hint", mc.options.keyAttack.getTranslatedKeyMessage(),
                    GunnerSight.CHANGE_SHELLS.getTranslatedKeyMessage(), mc.options.keyUse.getTranslatedKeyMessage(),
                    VehicleDriver.smokeKey()), x, g.guiHeight() / 6 + 14, GREEN);
        }
    }

    private static void drawCross(GuiGraphicsExtractor g, int x, int y) {
        g.fill(x - 34, y, x - 7, y + 1, GREEN);
        g.fill(x + 8, y, x + 35, y + 1, GREEN);
        g.fill(x, y - 20, x + 1, y - 7, GREEN);
        g.fill(x, y + 8, x + 1, y + 21, GREEN);
    }

    /** A small ring of ticks where the gun really points, as it takes a moment to follow the eye. */
    private static void drawGun(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, int seat, int x, int y, float partialTick) {
        Vec3 sight = arms.sight(partialTick);
        Vec3 landing = arms.landing(seat, partialTick);
        double off = Math.toDegrees(Math.acos(Math.clamp(landing.sub(sight).normalize().dot(AirSight.aimed()), -1, 1)));
        boolean there = off < ON + 60 / Math.max(10, arms.range(seat));
        Spot at = spot(g, landing);
        if (at != null) {
            int colour = there ? GREEN : AMBER;
            for (int side = -1; side <= 1; side += 2) {
                g.fill(at.x + side * 6, at.y - 2, at.x + side * 6 + 1, at.y + 3, colour);
                g.fill(at.x - 2, at.y + side * 6, at.x + 3, at.y + side * 6 + 1, colour);
            }
        }
        if (!there && Math.abs(arms.turn(1) - arms.turn(0)) < 0.2 && off > 5) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.sight.stop"), x, y - 30, AMBER);
        }
    }

    /** Which way the nose has to go, and when it is there. */
    private static void drawRockets(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, int x, int y) {
        NoseAim nose = AirSight.noseAim(arms);
        boolean on = nose.isOn(arms.spec().pods(), Math.clamp(nose.raise(), -arms.spec().pods().tips(), arms.spec().pods().tips()));
        int shift = (int) Math.round(Math.clamp(-nose.turn() * 2, -70, 70));
        int colour = on ? GREEN : AMBER;
        // The nose as an upright bar pair that closes on the cross
        for (int side = -1; side <= 1; side += 2) {
            g.fill(x - shift + side * 9, y - 9, x - shift + side * 9 + 1, y + 10, colour);
        }
        if (!on) {
            String key = Math.abs(nose.turn()) <= arms.spec().pods().aside() ? nose.raise() > 0 ? "too_high" : "too_low"
                    : AirSight.isFiring() ? "turning" : "turn";
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms." + key, mc.options.keyAttack.getTranslatedKeyMessage()), x, y - 30, AMBER);
        }
    }

    private static void drawMissile(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, int seat, int x, int y, float partialTick) {
        int locked = arms.locked(seat);
        boolean ready = locked >= VehicleArms.LOCK_TICKS;
        Entity target = mc.level == null || arms.target(seat) < 0 ? null : mc.level.getEntity(arms.target(seat));
        Spot at = new Spot(x, y);
        if (target != null) {
            Vec3 middle = target instanceof VehicleEntity one ? one.state(partialTick).toWorld(one.spec().balance())
                    : Conv.core(target.getPosition(partialTick)).add(0, target.getBbHeight() / 2, 0);
            Spot seen = spot(g, middle);
            at = seen == null ? at : seen;
        }
        int half = 9 + 9 * (VehicleArms.LOCK_TICKS - locked) / VehicleArms.LOCK_TICKS;
        int colour = ready ? GREEN : AMBER;
        if (locked > 0 || target != null) {
            corners(g, at, half, colour);
        }
        Component text = locked == 0 && target == null ? Component.translatable("gui.modern_warfare.arms.no_target")
                : !ready ? Component.translatable("gui.modern_warfare.arms.locking")
                : target == null ? Component.translatable("gui.modern_warfare.arms.locked_ground")
                : Component.translatable("gui.modern_warfare.arms.locked", target.getDisplayName());
        g.centeredText(mc.font, text, x, y - 30, colour);
    }

    private static void corners(GuiGraphicsExtractor g, Spot at, int half, int colour) {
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
