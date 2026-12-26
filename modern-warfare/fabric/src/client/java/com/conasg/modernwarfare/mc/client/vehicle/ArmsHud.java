package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.MissileState;
import com.conasg.modernwarfare.core.flight.BombFall;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.NoseAim;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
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
import java.util.Objects;

/** What an aircraft's crew see of their weapons: what is chosen and left, where it would go, and what a missile has found. */
final class ArmsHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int HINT_TICKS = 200;
    /** How near the gun must be to where it should be to count as there, in degrees. */
    private static final double ON = 1.0;
    /** The same for a plane's gun and the way to lead a target, as a cosine. */
    private static final double ON_LEAD = Math.cos(Math.toRadians(1.2));
    /** A mark this close to the bottom of the screen is hidden behind what the player carries. */
    private static final int HOTBAR = 26;

    private ArmsHud() {
    }

    /** A place on the screen. */
    record Spot(int x, int y) {
    }

    /** Where something in the world is on the screen, or null if it is behind the player or off to the side. */
    @Nullable
    static Spot spot(GuiGraphicsExtractor g, Vec3 at) {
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
            Component name = Component.translatable("gui.modern_warfare.arms." + kind.name().toLowerCase(Locale.ROOT), rounds);
            g.text(mc.font, name, left, line, colour);
            if (rounds > 0 && (kind == ShellKind.BOMB || kind == ShellKind.CRUISE)) {
                WarheadKind inside = arms.nextWarhead(kind);
                g.text(mc.font, inside == null ? "INERT" : inside.shortCode(), left + mc.font.width(name) + 5, line, inside == null ? AMBER : colour);
            }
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
                case HUNTER, SEEKER -> drawMissile(g, mc, arms, chosen, seat, x, y, partialTick);
                case HARM, CRUISE -> drawPlace(g, mc, arms, chosen, seat, x, y);
                case BOMB -> drawBomb(g, mc, vehicle, x, y, partialTick);
                case FIGHTER_GUN -> drawFixedGun(g, mc, arms, seat, x, y, partialTick);
                default -> drawGun(g, mc, arms, seat, x, y, partialTick);
            }
        }
        if (AirSight.ticks() < HINT_TICKS && !VehicleKeys.isListed()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.hint", mc.options.keyAttack.getTranslatedKeyMessage(),
                    VehicleKeys.name(VehicleKeys.CHANGE_WEAPON), mc.options.keyUse.getTranslatedKeyMessage(),
                    VehicleKeys.name(VehicleKeys.DECOYS)), x, g.guiHeight() / 6 + 14, GREEN);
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

    /**
     * Where a plane's shells go now, as a cross, and round something that flies how far ahead of it to aim. The nose follows
     * the pilot's eye, so with the eye on the ring the shells and the target meet.
     */
    private static void drawFixedGun(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, int seat, int x, int y, float partialTick) {
        Entity target = mc.level == null || arms.target(seat) < 0 ? null : mc.level.getEntity(arms.target(seat));
        Spot lands = spot(g, arms.landing(seat, partialTick));
        boolean there = false;
        boolean far = false;
        if (target != null) {
            Vec3 middle = middle(target, partialTick);
            Vec3 sight = arms.sight(partialTick);
            Vec3 lead = arms.lead(middle, VehicleArms.moving(target), partialTick).way();
            far = middle.sub(sight).length() > VehicleArms.GUN_REACH;
            there = !far && lead.dot(arms.direction(partialTick)) > ON_LEAD;
            int colour = there ? GREEN : AMBER;
            Spot at = spot(g, middle);
            if (at != null) {
                corners(g, at, 8, colour);
            }
            Spot ring = far ? null : spot(g, sight.add(lead.scale(1000)));
            if (ring != null) {
                for (int i = 0; i < 24; i++) {
                    int px = ring.x + (int) Math.round(8 * Math.sin(i * Math.PI / 12));
                    int py = ring.y + (int) Math.round(8 * Math.cos(i * Math.PI / 12));
                    g.fill(px, py, px + 1, py + 1, colour);
                }
                if (at != null) {
                    dots(g, at, ring, colour);
                }
            }
            String key = far ? "gun_far" : there ? "on_lead" : lead.dot(AirSight.aimed()) > ON_LEAD ? "nose_turns" : "lead";
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms." + key), x, y - 30, colour);
        }
        if (lands != null) {
            int colour = there || target == null ? GREEN : DIM;
            g.fill(lands.x - 5, lands.y, lands.x - 1, lands.y + 1, colour);
            g.fill(lands.x + 2, lands.y, lands.x + 6, lands.y + 1, colour);
            g.fill(lands.x, lands.y - 5, lands.x + 1, lands.y - 1, colour);
            g.fill(lands.x, lands.y + 2, lands.x + 1, lands.y + 6, colour);
        }
    }

    private static Vec3 middle(Entity target, float partialTick) {
        return target instanceof VehicleEntity one ? one.state(partialTick).toWorld(one.spec().balance())
                : Conv.core(target.getPosition(partialTick)).add(0, target.getBbHeight() / 2, 0);
    }

    /** A radar that a missile hears, or the place a cruise missile is sent to. */
    private static void drawPlace(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, ShellKind kind, int seat, int x, int y) {
        int locked = arms.locked(seat);
        boolean cruise = kind == ShellKind.CRUISE;
        boolean ready = locked >= VehicleArms.LOCK_TICKS && !arms.isOutOfReach(seat);
        int colour = ready ? GREEN : AMBER;
        Spot at = locked == 0 ? null : spot(g, arms.spot(seat));
        if (at != null) {
            corners(g, at, 9 + 9 * (VehicleArms.LOCK_TICKS - locked) / VehicleArms.LOCK_TICKS, colour);
        }
        long away = Math.round(arms.spot(seat).sub(arms.sight(1)).horizontalLength());
        String key = locked == 0 ? cruise ? "no_place" : "no_radar" : arms.isOutOfReach(seat) ? away < 200 ? "too_near" : "too_far"
                : !ready ? "locking" : !cruise ? "radar" : arms.isFromMap(seat) ? "from_map" : "from_sight";
        g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms." + key, away), x, y - 30, colour);
    }

    /** Where a bomb would land if it were let go now, on a line from where the plane is going. */
    private static void drawBomb(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity vehicle, int x, int y, float partialTick) {
        VehicleArms arms = vehicle.arms();
        if (mc.level == null || arms == null) {
            return;
        }
        if (!vehicle.isFlying()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.on_ground"), x, y - 30, AMBER);
            return;
        }
        VehicleState now = vehicle.state(partialTick);
        Vec3 rack = now.toWorld(Objects.requireNonNull(arms.spec().rails().get(ShellKind.BOMB)).places().get(arms.store().rounds(ShellKind.BOMB) - 1));
        BombFall.Landing landing = BombFall.landing(new MissileState(rack, BombFall.letGo(now.rotation(), now.velocity())),
                new LevelTerrainSampler(mc.level)).orElse(null);
        Spot at = landing == null ? null : spot(g, landing.at());
        int colour = landing != null && landing.isArmed() ? GREEN : RED;
        if (at != null) {
            g.fill(at.x, at.y, at.x + 1, at.y + 1, colour);
            for (int side = -1; side <= 1; side += 2) {
                g.fill(at.x + side * 7, at.y - 3, at.x + side * 7 + 1, at.y + 4, colour);
                g.fill(at.x - 3, at.y + side * 7, at.x + 4, at.y + side * 7 + 1, colour);
                g.fill(at.x + side * 5, at.y - 5, at.x + side * 5 + 1, at.y - 4, colour);
                g.fill(at.x + side * 5, at.y + 5, at.x + side * 5 + 1, at.y + 6, colour);
            }
            Spot goes = spot(g, now.position().add(now.velocity().normalize().scale(1000)));
            if (goes != null) {
                dots(g, goes, at, colour);
            }
        }
        if (landing != null && !landing.isArmed()) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.too_low_to_drop"), x, y - 30, RED);
        } else if (at == null || at.y > g.guiHeight() - HOTBAR) {
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms.lands_unseen"), x, y - 30, AMBER);
        }
    }

    private static void dots(GuiGraphicsExtractor g, Spot from, Spot to, int colour) {
        double length = Math.hypot(to.x - from.x, to.y - from.y);
        for (double d = 10; d < length - 8; d += 4) {
            int px = (int) Math.round(from.x + (to.x - from.x) * d / length);
            int py = (int) Math.round(from.y + (to.y - from.y) * d / length);
            g.fill(px, py, px + 1, py + 1, colour);
        }
    }

    /** Which way the nose has to go, and when it is there. */
    private static void drawRockets(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, int x, int y) {
        NoseAim nose = AirSight.noseAim(arms);
        ArmsSpec.Pods pods = arms.spec().pods().orElseThrow();
        boolean on = nose.isOn(pods, Math.clamp(nose.raise(), -pods.tips(), pods.tips()));
        int shift = (int) Math.round(Math.clamp(-nose.turn() * 2, -70, 70));
        int colour = on ? GREEN : AMBER;
        // The nose as an upright bar pair that closes on the cross
        for (int side = -1; side <= 1; side += 2) {
            g.fill(x - shift + side * 9, y - 9, x - shift + side * 9 + 1, y + 10, colour);
        }
        if (!on) {
            String key = Math.abs(nose.turn()) <= pods.aside() ? nose.raise() > 0 ? "too_high" : "too_low"
                    : AirSight.isFiring() ? "turning" : "turn";
            g.centeredText(mc.font, Component.translatable("gui.modern_warfare.arms." + key, mc.options.keyAttack.getTranslatedKeyMessage()), x, y - 30, AMBER);
        }
    }

    private static void drawMissile(GuiGraphicsExtractor g, Minecraft mc, VehicleArms arms, ShellKind kind, int seat, int x, int y, float partialTick) {
        int locked = arms.locked(seat);
        boolean ready = locked >= VehicleArms.LOCK_TICKS && !arms.isOutOfReach(seat);
        Entity target = mc.level == null || arms.target(seat) < 0 ? null : mc.level.getEntity(arms.target(seat));
        Spot at = new Spot(x, y);
        if (target != null) {
            Spot seen = spot(g, middle(target, partialTick));
            at = seen == null ? at : seen;
        }
        int half = 9 + 9 * (VehicleArms.LOCK_TICKS - locked) / VehicleArms.LOCK_TICKS;
        int colour = ready ? GREEN : AMBER;
        if (locked > 0 || target != null) {
            corners(g, at, half, colour);
        }
        boolean chases = kind == ShellKind.SEEKER;
        Component text = locked == 0 && target == null ? Component.translatable(chases ? "gui.modern_warfare.arms.nothing_flies" : "gui.modern_warfare.arms.no_target")
                : chases && arms.isOutOfReach(seat) ? Component.translatable("gui.modern_warfare.arms.gets_away")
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
