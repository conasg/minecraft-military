package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernwarfare.mc.vehicle.VehicleLauncher;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** The hydraulic whine of a launcher turning, rising, or going up on its jacks. */
public final class LauncherSound extends AbstractTickableSoundInstance {

    private final VehicleEntity vehicle;
    private final VehicleLauncher launcher;
    private double effort;

    public LauncherSound(VehicleEntity vehicle, VehicleLauncher launcher) {
        super(ModernWarfareSounds.LAUNCHER_MOTOR, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.launcher = launcher;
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
        effort += (launcher.effort() - effort) * 0.3;
        volume = effort < 0.02 ? 0.0f : (float) (0.55 * Math.min(1, effort * 1.6));
        pitch = (float) (0.75 + 0.3 * effort);
    }
}
