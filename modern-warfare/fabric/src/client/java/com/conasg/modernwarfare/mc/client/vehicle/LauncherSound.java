package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

import java.util.function.DoubleSupplier;

/** The hydraulic whine of a launcher or a turret moving. */
public final class LauncherSound extends AbstractTickableSoundInstance {

    private final VehicleEntity vehicle;
    private final DoubleSupplier motors;
    private double effort;

    /** @param motors how hard they work, from 0 to 1 */
    public LauncherSound(VehicleEntity vehicle, DoubleSupplier motors) {
        super(ModernWarfareSounds.LAUNCHER_MOTOR, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.motors = motors;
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
        y = vehicle.getY() + 1.5;
        z = vehicle.getZ();
        effort += (motors.getAsDouble() - effort) * 0.3;
        volume = effort < 0.02 ? 0.0f : (float) (0.55 * Math.min(1, effort * 1.6));
        pitch = (float) (0.75 + 0.3 * effort);
    }
}
