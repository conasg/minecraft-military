package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;

/** The water rushing along a boat's hull. Made by {@code blender/build_boat_sounds.py}. */
public final class BoatSound extends AbstractTickableSoundInstance {

    private static final float LOUDEST = 0.75f;

    private final VehicleEntity boat;

    public BoatSound(VehicleEntity boat) {
        super(ModernWarfareSounds.BOAT_WASH, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.boat = boat;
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
        if (boat.isRemoved()) {
            stop();
            return;
        }
        x = boat.getX();
        y = boat.getY();
        z = boat.getZ();
        float share = (float) Math.clamp(boat.state().velocity().horizontalLength() / boat.spec().engine().topSpeed(), 0.0, 1.0);
        float wanted = boat.isInWater() ? LOUDEST * (float) Math.pow(share, 1.2) : 0;
        volume += (wanted - volume) * 0.25f;
        pitch = 0.75f + 0.4f * share;
    }
}
