package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * One part of what a jet sounds like. The whine comes out of its front and the roar out of its back. Sound takes time to
 * arrive, so a fast one is heard from where it was, higher as it comes and lower as it goes. The loops are made by
 * {@code blender/build_jet_sounds.py}.
 */
public final class JetSound extends AbstractTickableSoundInstance {

    private enum Part { ROAR, FAR, WHINE, BURNER, WIND }

    /** Blocks in a tick. */
    private static final double SOUND_GOES = 343.0 / 20;
    private static final int REMEMBERED = 48;
    /** Beyond this only the rumble is left, in blocks. */
    private static final double NEAR = 90;
    private static final double FAR = 240;
    private static final float ABOARD = 0.42f;
    private static final double FULL_WIND = 75;
    private static final double SMOOTH = 0.35;

    /** How it was at one moment. */
    private record Moment(Vec3 at, Vec3 ahead, Vec3 velocity, double revs, double burner) {
    }

    private final VehicleEntity vehicle;
    private final Part part;
    private final Moment[] past = new Moment[REMEMBERED];
    private int now = -1;

    public static void start(SoundManager sounds, VehicleEntity vehicle) {
        sounds.play(new JetSound(vehicle, ModernWarfareSounds.JET_ROAR, Part.ROAR));
        sounds.play(new JetSound(vehicle, ModernWarfareSounds.JET_FAR, Part.FAR));
        sounds.play(new JetSound(vehicle, ModernWarfareSounds.JET_WHINE, Part.WHINE));
        sounds.play(new JetSound(vehicle, ModernWarfareSounds.JET_BURNER, Part.BURNER));
        sounds.play(new JetSound(vehicle, ModernWarfareSounds.JET_WIND, Part.WIND));
    }

    private JetSound(VehicleEntity vehicle, SoundEvent sound, Part part) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.part = part;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        tick();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (vehicle.isRemoved()) {
            stop();
            return;
        }
        var state = vehicle.state();
        now = (now + 1) % REMEMBERED;
        past[now] = new Moment(vehicle.position().add(0, 1.8, 0), new Vec3(state.forward().x(), state.forward().y(), state.forward().z()),
                vehicle.getDeltaMovement(), vehicle.rotorSpeed(), vehicle.burner());

        Minecraft mc = Minecraft.getInstance();
        Vec3 ears = mc.getSoundManager().getListenerTransform().position();
        boolean aboard = mc.player != null && mc.player.getVehicle() == vehicle;
        Moment heard = aboard ? past[now] : heardAt(ears);
        x = heard.at.x;
        y = heard.at.y;
        z = heard.at.z;
        Vec3 toEars = ears.subtract(heard.at);
        double away = toEars.length();
        toEars = away < 0.5 ? Vec3.ZERO : toEars.scale(1 / away);
        double behind = aboard ? 0.3 : -toEars.dot(heard.ahead);
        double close = aboard ? 1 : Math.clamp((FAR - away) / (FAR - NEAR), 0.0, 1.0);
        double works = Math.clamp((heard.revs - 0.2) / 0.8, 0.0, 1.0);
        double loud = switch (part) {
            case ROAR -> (0.10 * Math.min(1, heard.revs * 4) + 0.9 * works * works) * (0.65 + 0.35 * behind) * close;
            case FAR -> (0.05 + 0.95 * works) * Math.min(1, heard.revs * 4) * (1 - close) * (0.75 + 0.25 * behind);
            case WHINE -> Math.min(1, heard.revs * 3) * (0.42 - 0.30 * behind) * close;
            case BURNER -> heard.burner * (0.75 + 0.25 * behind);
            case WIND -> aboard ? Math.pow(Math.min(1, heard.velocity.length() * 20 / FULL_WIND), 2) * 0.8 : 0;
        };
        boolean inside = aboard && mc.options.getCameraType().isFirstPerson();
        double coming = aboard ? 0 : toEars.dot(heard.velocity);
        double shifted = SOUND_GOES / Math.max(SOUND_GOES * 0.5, SOUND_GOES - coming);
        double turns = part == Part.WHINE ? 0.5 + 0.6 * heard.revs : part == Part.WIND ? 0.8 + 0.3 * loud : 0.8 + 0.25 * works;
        // The way it is heard from one tick to the next must not jump
        volume += (float) ((loud * (inside && part != Part.WIND ? ABOARD : 1) - volume) * SMOOTH);
        pitch += (float) ((Math.clamp(turns * shifted, 0.5, 1.9) - pitch) * SMOOTH);
    }

    /** The latest moment whose sound has got here by now. */
    private Moment heardAt(Vec3 ears) {
        Moment best = past[now];
        for (int ago = 0; ago < REMEMBERED; ago++) {
            Moment then = past[Math.floorMod(now - ago, REMEMBERED)];
            if (then == null) {
                break;
            }
            best = then;
            if (then.at.distanceTo(ears) <= SOUND_GOES * ago) {
                break;
            }
        }
        return best;
    }
}
