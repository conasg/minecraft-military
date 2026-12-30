package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.RotorSpec;
import com.conasg.modernwarfare.core.vehicle.RotorVoice;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

/**
 * One part of what a helicopter sounds like: the blades close by, their beat from far away, the slap, or the engines. The loops are
 * made by {@code blender/build_rotor_sounds.py}.
 */
public final class RotorSound extends AbstractTickableSoundInstance {

    private enum Part { BLADES, FAR, SLAP, TURBINE }

    /** Beyond this only the beat is left, in blocks. */
    private static final double NEAR = 45;
    private static final double FAR = 130;
    private static final float ABOARD = 0.5f;
    /** The crew sit under the slap, which is thrown away from them. */
    private static final float SLAP_ABOARD = 0.3f;

    private final VehicleEntity vehicle;
    private final Part part;

    public static void start(SoundManager sounds, VehicleEntity vehicle) {
        boolean tandem = vehicle.spec().rotor().filter(RotorSpec::tandem).isPresent();
        sounds.play(new RotorSound(vehicle, tandem ? ModernWarfareSounds.TANDEM_ROTOR_BLADES : ModernWarfareSounds.ROTOR_BLADES, Part.BLADES));
        sounds.play(new RotorSound(vehicle, tandem ? ModernWarfareSounds.TANDEM_ROTOR_FAR : ModernWarfareSounds.ROTOR_FAR, Part.FAR));
        sounds.play(new RotorSound(vehicle, tandem ? ModernWarfareSounds.TANDEM_TURBINE : ModernWarfareSounds.ROTOR_TURBINE, Part.TURBINE));
        if (tandem) {
            sounds.play(new RotorSound(vehicle, ModernWarfareSounds.TANDEM_ROTOR_SLAP, Part.SLAP));
        }
    }

    private RotorSound(VehicleEntity vehicle, SoundEvent sound, Part part) {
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
        x = vehicle.getX();
        y = vehicle.getY() + 3.0;
        z = vehicle.getZ();
        double speed = vehicle.rotorSpeed();
        VehicleState state = vehicle.state();
        // Blades biting hard, as in a turn or a stop, slap louder
        double load = Math.min(1, state.throttle() * 1.5);
        Minecraft mc = Minecraft.getInstance();
        Vec3 ears = mc.getSoundManager().getListenerTransform().position();
        double away = ears.distanceTo(vehicle.position());
        double close = Math.clamp((FAR - away) / (FAR - NEAR), 0.0, 1.0);
        double loud = switch (part) {
            case BLADES -> speed * speed * (0.45 + 0.55 * load) * close;
            case FAR -> speed * speed * (0.5 + 0.5 * load) * (1 - close);
            case SLAP -> speed * speed * speed * RotorVoice.slap(state, Conv.core(ears), load);
            case TURBINE -> Math.min(1, speed * 1.6) * 0.55 * close * (vehicle.isRunning() ? 1 : speed * 0.5);
        };
        boolean aboard = mc.player != null && mc.player.getVehicle() == vehicle && mc.options.getCameraType().isFirstPerson();
        volume = (float) (loud * (!aboard ? 1 : part == Part.SLAP ? SLAP_ABOARD : ABOARD));
        double shift = mc.player != null && mc.player.getRootVehicle() == vehicle ? 1 : RotorVoice.doppler(state.velocity(), state.position(), Conv.core(ears));
        pitch = (float) Math.clamp((part == Part.TURBINE ? 0.55 + 0.45 * speed : speed) * shift, 0.5, 1.4);
    }
}
