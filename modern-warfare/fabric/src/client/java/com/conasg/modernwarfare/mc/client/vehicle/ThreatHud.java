package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.ThreatWatch;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;

import java.util.List;
import java.util.Locale;

/**
 * Warns an aircraft's crew of what is after them. Arrows round the middle of the view point to it: the top is where the
 * player looks, the bottom is behind them. The sounds are made by {@code blender/build_warning_sounds.py}.
 */
public final class ThreatHud {

    private static final int AMBER = 0xFFFFB428;
    private static final int RED = 0xFFFF5A46;
    private static final int RING = 58;
    /** News older than this is not shown, in ticks. */
    private static final int STALE = 15;
    private static final int LOCK_BEEP = 9;
    /** A radar is only announced again after this long without one. */
    private static final int QUIET = 100;
    private static final int LONGEST_COUNT = 9;

    private static List<Threat> threats = List.of();
    private static int age;
    private static int sinceBeep = QUIET;
    private static int sinceRadar = QUIET;

    private ThreatHud() {
    }

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ThreatWatch.Threats.TYPE, (news, ctx) -> {
            threats = news.all();
            age = 0;
        });
    }

    /** The one to worry about most, or null. */
    private static Threat worst(VehicleState state) {
        Threat worst = null;
        for (Threat one : threats) {
            if (worst == null || one.kind().compareTo(worst.kind()) > 0
                    || (one.kind() == worst.kind() && seconds(one, state) < seconds(worst, state))) {
                worst = one;
            }
        }
        return worst;
    }

    private static double seconds(Threat one, VehicleState state) {
        return one.seconds(state.position(), state.velocity());
    }

    public static void tick(Minecraft mc) {
        if (!threats.isEmpty() && (age++ > STALE || mc.player == null || !(mc.player.getVehicle() instanceof VehicleEntity))) {
            threats = List.of();
        }
        sinceBeep = Math.min(QUIET, sinceBeep + 1);
        sinceRadar = Math.min(QUIET, sinceRadar + 1);
        if (threats.isEmpty() || mc.player == null || !(mc.player.getVehicle() instanceof VehicleEntity vehicle)) {
            return;
        }
        Threat worst = worst(vehicle.state());
        switch (worst.kind()) {
            case MISSILE -> beep(mc, ModernWarfareSounds.WARNING_MISSILE, Threat.beepTicks(seconds(worst, vehicle.state())));
            case LOCK -> beep(mc, ModernWarfareSounds.WARNING_LOCK, LOCK_BEEP);
            case RADAR -> {
                if (sinceRadar == QUIET) {
                    beep(mc, ModernWarfareSounds.WARNING_RADAR, 0);
                }
            }
        }
        sinceRadar = 0;
    }

    private static void beep(Minecraft mc, SoundEvent sound, int every) {
        if (sinceBeep >= every) {
            sinceBeep = 0;
            mc.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1.0f, 0.6f));
        }
    }

    /** @return the next free line below */
    static int draw(GuiGraphicsExtractor g, Minecraft mc, VehicleEntity vehicle, int x, int y, int line, float partialTick) {
        VehicleState state = vehicle.state(partialTick);
        Threat worst = worst(state);
        if (worst == null) {
            return line;
        }
        Vec3 look = Conv.core(new net.minecraft.world.phys.Vec3(mc.gameRenderer.mainCamera().forwardVector()));
        for (Threat one : threats) {
            if (one.kind() != Threat.Kind.RADAR || worst.kind() == Threat.Kind.RADAR) {
                arrow(g, x, y, one.bearing(state.position(), look), one.kind());
            }
        }
        double seconds = seconds(worst, state);
        Line text = text(worst, seconds, vehicle);
        boolean blinks = worst.kind() == Threat.Kind.MISSILE && Threat.isTimeForDecoys(seconds) && vehicle.tickCount % 4 < 2;
        if (!blinks) {
            g.centeredText(mc.font, text.text, x, line, text.colour);
        }
        return line + 11;
    }

    private record Line(Component text, int colour) {
    }

    private static Line text(Threat worst, double seconds, VehicleEntity vehicle) {
        return switch (worst.kind()) {
            case RADAR -> new Line(Component.translatable("gui.modern_warfare.threat.radar"), AMBER);
            case LOCK -> new Line(Component.translatable("gui.modern_warfare.threat.lock"), RED);
            case MISSILE -> {
                var arms = vehicle.arms();
                boolean armed = arms != null && arms.store().decoys() > 0;
                yield new Line(Threat.isTimeForDecoys(seconds) && armed
                        ? Component.translatable("gui.modern_warfare.threat.decoys", VehicleDriver.smokeKey())
                        : seconds > LONGEST_COUNT ? Component.translatable("gui.modern_warfare.threat.missile")
                        : Component.translatable("gui.modern_warfare.threat.missile_in", String.format(Locale.ROOT, "%.0f", Math.ceil(seconds))), RED);
            }
        };
    }

    /** An arrow head on the ring, pointing outwards. */
    private static void arrow(GuiGraphicsExtractor g, int x, int y, double bearing, Threat.Kind kind) {
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x + 0.5f, y + 0.5f);
        pose.rotate((float) Math.toRadians(bearing));
        int colour = kind == Threat.Kind.RADAR ? AMBER : RED;
        int rows = kind == Threat.Kind.RADAR ? 4 : 8;
        for (int row = 0; row < rows; row++) {
            g.fill(-row, -RING + row, row + 1, -RING + row + 1, colour);
        }
        pose.popMatrix();
    }
}
