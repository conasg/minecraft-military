package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.FlakAim;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.client.SightMarks;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.AirSensors;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * What the pilot sees of the plane's radar and of other radars that it hears. Things the radar sees get a small box, or a
 * circle if they answer as friends, and radars a diamond: hollow while only the direction is known, with a distance once the place is.
 */
public final class SensorHud {

    private static final int GREEN = 0xFF7DFF8C;
    private static final int DIM = 0xB0559C5F;
    private static final int AMBER = 0xFFFFB428;
    private static final int FADED = 0x90B08A3C;
    private static final int CYAN = 0xFF7FD8FF;
    /** Things out of view are dots on this ring, inside the one with the warnings. */
    private static final int RING = 48;
    private static final int STALE = 30;

    private static AirSensors.@Nullable Picture picture;
    private static int age;
    private static final Set<Long> KNOWN = new HashSet<>();

    private SensorHud() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(AirSensors.Picture.TYPE, (news, ctx) -> {
            if (picture == null || picture.vehicle() != news.vehicle()) {
                KNOWN.clear();
            }
            picture = news;
            age = 0;
            Set<Long> now = new HashSet<>();
            boolean air = false;
            boolean ground = false;
            boolean seen = false;
            for (AirSensors.Heard one : news.heard()) {
                now.add(one.id());
                boolean fresh = !one.friendly() && !one.quiet() && !KNOWN.contains(one.id());
                air |= fresh && one.flies();
                ground |= fresh && !one.flies();
            }
            for (AirSensors.Contact one : news.contacts()) {
                now.add(one.id());
                seen |= !one.friendly() && !KNOWN.contains(one.id());
            }
            KNOWN.clear();
            KNOWN.addAll(now);
            if (air || ground) {
                ctx.client().getSoundManager().play(SimpleSoundInstance.forUI(air ? ModernWarfareSounds.JET_NEW_AIR : ModernWarfareSounds.JET_NEW_GROUND, 1, 0.5f));
            }
            if (seen) {
                ctx.client().getSoundManager().play(SimpleSoundInstance.forUI(ModernWarfareSounds.JET_CONTACT, 1, 0.6f));
            }
        });
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (picture != null && (mc.player == null || age++ > STALE)) {
                picture = null;
                KNOWN.clear();
            }
        });
    }

    /** What a plane's sensors know, if this player is told, or null. */
    static AirSensors.@Nullable Picture of(int vehicle) {
        AirSensors.Picture now = picture;
        return now != null && now.vehicle() == vehicle ? now : null;
    }

    static boolean isOn(int vehicle) {
        AirSensors.Picture now = of(vehicle);
        return now != null && now.on();
    }

    /** The same for the plane the player sits in, while they have a screen open such as the tablet. */
    public static AirSensors.@Nullable Picture aboard() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        return player != null && mc.gui.screen() != null && player.getVehicle() instanceof VehicleEntity plane ? of(plane.getId()) : null;
    }

    /** Whatever the radar of a turret sees, either its own side or all the others, where it should be by now. Excludes coasting/lost tracks. */
    static List<FlakAim.Target> targets(VehicleEntity gun, boolean friendly, float partialTick) {
        AirSensors.Picture now = of(gun.getId());
        return now == null ? List.of() : now.contacts().stream().filter(one -> !one.coasting() && one.friendly() == friendly)
                .map(one -> new FlakAim.Target(one.id(), Conv.core(now(one, partialTick)), moving(one))).toList();
    }

    /** Whatever this computer can see itself is known better than from the radar, whose news is a little old and only of its feet. */
    @Nullable
    private static Entity known(AirSensors.Contact one) {
        var level = Minecraft.getInstance().level;
        return level == null || one.id() < 0 ? null : level.getEntity((int) one.id());
    }

    private static com.conasg.modernwarfare.core.math.Vec3 moving(AirSensors.Contact one) {
        Entity known = known(one);
        return known == null ? Conv.core(one.velocity()) : VehicleArms.moving(known);
    }

    private static Vec3 now(AirSensors.Contact one, float partialTick) {
        Entity known = known(one);
        if (known != null) {
            return Conv.mc(SightMarks.middle(known, partialTick));
        }
        return one.at().add(one.velocity().scale((age + partialTick) / 20.0));
    }

    /** What a turret's radar sees, marked in its sight. Those out of view are dots on a ring this wide. */
    static void drawInSight(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity gun, int x, int y, int ring, float partialTick) {
        AirSensors.Picture now = of(gun.getId());
        if (now != null) {
            drawContacts(g, mc, gun, now, -1, x, y, ring, partialTick);
        }
    }

    private static void drawContacts(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity plane, AirSensors.Picture now, int locked, int x, int y, int ring, float partialTick) {
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        for (AirSensors.Contact one : now.contacts()) {
            if (one.id() == locked) {
                continue; // the weapon's own mark is round it
            }
            Vec3 at = now(one, partialTick);
            int colour = one.coasting()
                    ? (one.friendly() ? 0x805AB8FF : 0x8080A080)
                    : (one.friendly() ? CYAN : GREEN);
            SightMarks.Spot spot = SightMarks.spot(g, Conv.core(at));
            if (spot == null) {
                if (!one.coasting()) {
                    offside(g, plane, x, y, ring, at, colour);
                }
                continue;
            }
            if (one.friendly()) {
                circle(g, spot, colour);
                g.centeredText(mc.font, Component.translatable("gui.modern_warfare.air.friend"), spot.x(), spot.y() - 16, colour);
            } else {
                box(g, spot, colour);
            }
            String label = one.coasting() ? "CST" : String.valueOf(Math.round(at.distanceTo(eye)));
            g.centeredText(mc.font, label, spot.x(), spot.y() + 7, colour);
        }
    }

    static void draw(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity plane, int x, int y, int right, int line, float partialTick) {
        AirSensors.Picture now = of(plane.getId());
        VehicleArms arms = plane.arms();
        if (now == null || arms == null) {
            return;
        }
        g.text(mc.font, Component.translatable(now.on() ? "gui.modern_warfare.air.radar_on" : "gui.modern_warfare.air.radar_off"), right, line, now.on() ? AMBER : DIM);
        int seat = mc.player == null ? -1 : plane.seatOf(mc.player);
        int locked = seat < 0 ? -1 : arms.target(seat);
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        if (now.on()) {
            line += 11;
            g.text(mc.font, Component.translatable("gui.modern_warfare.air.contacts", now.contacts().size()), right, line, now.contacts().isEmpty() ? DIM : GREEN);
        }
        int hostile = 0;
        for (AirSensors.Heard one : now.heard()) {
            hostile += one.friendly() || one.quiet() ? 0 : 1;
        }
        line += 11;
        g.text(mc.font, Component.translatable("gui.modern_warfare.air.heard", hostile), right, line, hostile == 0 ? DIM : AMBER);

        drawContacts(g, mc, plane, now, locked, x, y, RING, partialTick);
        for (AirSensors.Heard one : now.heard()) {
            int colour = one.friendly() ? CYAN : one.quiet() ? FADED : AMBER;
            Vec3 at = one.place().orElse(eye.add(one.way().scale(1000)));
            SightMarks.Spot spot = SightMarks.spot(g, Conv.core(at));
            if (spot == null) {
                offside(g, plane, x, y, RING, at, colour);
                continue;
            }
            diamond(g, spot, colour, one.place().isPresent());
            if (one.place().isPresent()) {
                g.centeredText(mc.font, String.valueOf(Math.round(at.distanceTo(eye))), spot.x(), spot.y() + 8, colour);
            }
        }
    }

    private static void offside(GuiGraphicsExtractor g, VehicleEntity plane, int x, int y, int ring, Vec3 at, int colour) {
        var look = Minecraft.getInstance().gameRenderer.mainCamera().forwardVector();
        double bearing = Math.toRadians(new Threat(Threat.Kind.RADAR, Conv.core(at), Conv.core(Vec3.ZERO))
                .bearing(plane.state().position(), Conv.core(new Vec3(look))));
        int px = x + (int) Math.round(Math.sin(bearing) * ring);
        int py = y - (int) Math.round(Math.cos(bearing) * ring);
        g.fill(px - 1, py - 1, px + 2, py + 2, colour);
    }

    private static void box(GuiGraphicsExtractor g, SightMarks.Spot at, int colour) {
        g.fill(at.x() - 5, at.y() - 5, at.x() + 6, at.y() - 4, colour);
        g.fill(at.x() - 5, at.y() + 5, at.x() + 6, at.y() + 6, colour);
        g.fill(at.x() - 5, at.y() - 4, at.x() - 4, at.y() + 5, colour);
        g.fill(at.x() + 5, at.y() - 4, at.x() + 6, at.y() + 5, colour);
    }

    private static void circle(GuiGraphicsExtractor g, SightMarks.Spot at, int colour) {
        for (int i = 0; i < 40; i++) {
            int x = at.x() + (int) Math.round(6 * Math.sin(i * Math.PI / 20));
            int y = at.y() + (int) Math.round(6 * Math.cos(i * Math.PI / 20));
            g.fill(x, y, x + 1, y + 1, colour);
        }
    }

    private static void diamond(GuiGraphicsExtractor g, SightMarks.Spot at, int colour, boolean full) {
        for (int i = -5; i <= 5; i++) {
            int wide = 5 - Math.abs(i);
            g.fill(at.x() - wide, at.y() + i, at.x() - wide + 1, at.y() + i + 1, colour);
            g.fill(at.x() + wide, at.y() + i, at.x() + wide + 1, at.y() + i + 1, colour);
            if (full && Math.abs(i) <= 1) {
                g.fill(at.x() - 1, at.y() + i, at.x() + 2, at.y() + i + 1, colour);
            }
        }
    }
}
