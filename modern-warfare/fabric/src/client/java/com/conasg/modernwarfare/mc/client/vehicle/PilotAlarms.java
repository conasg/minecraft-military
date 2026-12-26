package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.Alarms;
import com.conasg.modernwarfare.core.vehicle.GroundAhead;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.core.vehicle.Threat;
import com.conasg.modernwarfare.core.vehicle.VehicleDamage;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

/** An aircraft's warnings, as its crew hear them. {@link Alarms} decides what sounds when. */
final class PilotAlarms {

    private static final float VOICE = 0.9f;
    private static final float TONE = 0.45f;
    private static final float SEEKER = 0.22f;
    /** With less than this left of the aircraft the voice asks for a look at the lamps. */
    private static final double WORN = 0.6;
    /** With less than this it is close to falling apart. */
    private static final double WRECKED = 0.25;
    /** A rotor turning slower than this no longer carries the helicopter well. */
    private static final double ROTOR_SLOW = 0.85;

    private static @Nullable Alarms alarms;
    private static int aircraft;
    private static @Nullable Seeker seeker;
    /** The word or long tone being heard, which a more urgent one cuts off. */
    private static final List<SoundInstance> HEARD = new ArrayList<>();

    private PilotAlarms() {
    }

    static boolean isPullingUp() {
        Alarms now = alarms;
        return now != null && now.isPullingUp();
    }

    static void tick(Minecraft mc) {
        if (mc.isPaused()) {
            return;
        }
        VehicleEntity ridden = flown(mc.player);
        if (ridden == null || mc.player == null) {
            alarms = null;
            return;
        }
        int seat = ridden.seatOf(mc.player);
        Alarms now = alarms;
        if (now == null || aircraft != ridden.getId()) {
            now = new Alarms(ridden.spec().wing().isPresent() ? Alarms.PLANE : Alarms.HELICOPTER);
            alarms = now;
            aircraft = ridden.getId();
        }
        boolean before = now.isPullingUp();
        for (Alarms.Sound sound : now.tick(state(ridden, seat))) {
            if (!before && now.isPullingUp()) {
                HEARD.forEach(mc.getSoundManager()::stop);
                HEARD.clear();
            }
            SoundInstance playing = SimpleSoundInstance.forUI(tune(sound, ridden), 1, sound.isWord() ? VOICE : TONE);
            mc.getSoundManager().play(playing);
            if (sound.ticks > 0) {
                HEARD.removeIf(one -> !mc.getSoundManager().isActive(one));
                HEARD.add(playing);
            }
        }
        SoundEvent hum = hum(ridden, seat);
        Seeker playing = seeker;
        boolean goesOn = playing != null && !playing.isStopped() && playing.tune == hum;
        if (hum != null && !goesOn) {
            Seeker next = new Seeker(ridden, hum);
            seeker = next;
            mc.getSoundManager().play(next);
        }
    }

    /** A helicopter has tones of its own for missiles. */
    private static SoundEvent tune(Alarms.Sound sound, VehicleEntity ridden) {
        boolean plane = ridden.spec().wing().isPresent();
        return !plane && sound == Alarms.Sound.AIMED_AT ? ModernWarfareSounds.WARNING_LOCK
                : !plane && sound == Alarms.Sound.NEARING ? ModernWarfareSounds.WARNING_MISSILE : ModernWarfareSounds.ALARMS.get(sound);
    }

    private static @Nullable VehicleEntity flown(@Nullable LocalPlayer player) {
        return player != null && player.getVehicle() instanceof VehicleEntity vehicle && vehicle.spec().flies()
                && vehicle.seatOf(player) >= 0 && !vehicle.damage().isWreck() ? vehicle : null;
    }

    private static Alarms.State state(VehicleEntity ridden, int seat) {
        VehicleState now = ridden.state();
        VehicleDamage damage = ridden.damage();
        double height = FlightHud.height(ridden);
        boolean flying = ridden.isFlying();
        boolean plane = ridden.spec().wing().isPresent();
        Threat worst = ThreatHud.worst(now);
        VehicleArms arms = ridden.arms();
        return new Alarms.State(
                !flying ? GroundAhead.CLEAR : plane ? PlaneHud.ground(ridden, now, height) : GroundAhead.helicopter(now, FlightHud.land(ridden)),
                flying && (plane ? PlaneHud.isSlow(ridden, now, height) : ridden.rotorSpeed() < ROTOR_SLOW),
                damage.isBurning(),
                flying && (!ridden.isRunning() || isEngineDead(ridden)),
                damage.isWingLost(true) || damage.isWingLost(false) || damage.isLost(PartSpec.Kind.ROTOR) || damage.isLost(PartSpec.Kind.TAIL_ROTOR)
                        || damage.health() < WRECKED,
                damage.health() < WORN || damage.isLeaking() || (flying && plane && PlaneHud.forgotWheels(ridden, now, height)),
                ridden.fuel().share(),
                flying && arms != null && finds(arms.kind(seat)) && arms.locked(seat) >= VehicleArms.LOCK_TICKS,
                worst != null && worst.kind() == Threat.Kind.LOCK,
                ThreatHud.missiles(),
                worst == null ? Double.POSITIVE_INFINITY : ThreatHud.seconds(worst, now),
                arms == null ? 0 : arms.store().decoys());
    }

    /** Whether a weapon goes after its target by itself. */
    private static boolean finds(ShellKind kind) {
        return kind == ShellKind.SEEKER || kind == ShellKind.HARM || kind == ShellKind.HUNTER;
    }

    /** One of a helicopter's two is enough. */
    private static boolean isEngineDead(VehicleEntity ridden) {
        List<PartSpec> parts = ridden.spec().parts();
        return IntStream.range(0, parts.size()).anyMatch(i -> parts.get(i).kind() == PartSpec.Kind.ENGINE && ridden.damage().isBroken(i));
    }

    /** What the chosen heat-seeking missile hears, or null. It growls only once it has caught something, or it would do so all day. */
    private static @Nullable SoundEvent hum(VehicleEntity ridden, int seat) {
        VehicleArms arms = ridden.arms();
        if (arms == null || !ridden.isFlying() || seat < 0 || isPullingUp() || arms.kind(seat) != ShellKind.SEEKER || arms.store().rounds(ShellKind.SEEKER) == 0) {
            return null;
        }
        int locked = arms.locked(seat);
        return locked == 0 ? null : locked >= VehicleArms.LOCK_TICKS ? ModernWarfareSounds.SEEKER_LOCKED : ModernWarfareSounds.SEEKER_SEARCH;
    }

    private static final class Seeker extends AbstractTickableSoundInstance {

        private final VehicleEntity ridden;
        private final SoundEvent tune;

        private Seeker(VehicleEntity ridden, SoundEvent sound) {
            super(sound, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.ridden = ridden;
            tune = sound;
            looping = true;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = SEEKER;
        }

        @Override
        public void tick() {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player == null || flown(player) != ridden || hum(ridden, ridden.seatOf(player)) != tune) {
                stop();
            }
        }
    }
}
