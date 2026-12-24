package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** Tracks clattering round, whether or not the engine is what moves them. From {@code blender/build_track_sound.py}. */
public final class TrackSound extends AbstractTickableSoundInstance {

    /** How fast the recorded one drives, in blocks per second. */
    private static final double RECORDED = 6.0;

    private final VehicleEntity vehicle;
    private double speed;

    public TrackSound(VehicleEntity vehicle) {
        super(ModernWarfareSounds.TRACK_CLATTER, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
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
        y = vehicle.getY() + 0.5;
        z = vehicle.getZ();
        speed += ((vehicle.damage().isWreck() ? 0 : vehicle.trackSpeed()) - speed) * 0.4;
        volume = speed < 0.15 ? 0.0f : (float) Math.min(0.8, 0.15 + speed * 0.075);
        pitch = (float) Math.clamp(0.45 + 0.55 * speed / RECORDED, 0.5, 1.8);
    }
}
