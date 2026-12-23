package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.EngineLayer;
import com.conasg.modernwarfare.core.vehicle.EngineNote;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * One layer of a vehicle's engine, which runs while somebody is at the wheel and rises and falls with the gears.
 * The layers are made by {@code blender/build_truck_sounds.py}.
 */
public final class VehicleSound extends AbstractTickableSoundInstance {

    private static final double IDLE = 28;
    private static final double MID = 50;
    private static final double HIGH = 88;
    /** A heavy flywheel: how quickly the revs follow the pedal. */
    private static final double FLYWHEEL = 0.16;

    private final VehicleEntity vehicle;
    private final EngineLayer layer;
    private double revs;
    private double running;

    public static void start(SoundManager sounds, VehicleEntity vehicle) {
        sounds.play(new VehicleSound(vehicle, ModernWarfareSounds.TRUCK_ENGINE_IDLE, new EngineLayer(0, IDLE, MID)));
        sounds.play(new VehicleSound(vehicle, ModernWarfareSounds.TRUCK_ENGINE_MID, new EngineLayer(IDLE, MID, HIGH)));
        sounds.play(new VehicleSound(vehicle, ModernWarfareSounds.TRUCK_ENGINE_HIGH, new EngineLayer(MID, HIGH, 0)));
    }

    private VehicleSound(VehicleEntity vehicle, SoundEvent sound, EngineLayer layer) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.layer = layer;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        follow();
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
        follow();
        VehicleState state = vehicle.state();
        boolean on = vehicle.driverSeat() != null && vehicle.damage().power() > 0;
        running += ((on ? 1 : 0) - running) * (on ? 0.12 : 0.2);
        double target = EngineNote.revs(vehicle.spec().engine(), state.forwardSpeed(), state.throttle());
        revs += (target - revs) * FLYWHEEL;
        double speed = EngineLayer.firingAt(revs * running);
        double load = 0.55 + 0.15 * revs + 0.30 * Math.abs(state.throttle());
        volume = running < 0.01 ? 0.0f : (float) (running * load * layer.gain(speed));
        pitch = (float) Math.clamp(layer.pitch(speed), 0.5, 2.0);
    }

    private void follow() {
        x = vehicle.getX();
        y = vehicle.getY() + 1.0;
        z = vehicle.getZ();
    }
}
