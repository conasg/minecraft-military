package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

/**
 * A drone's fan, close by or from far away. On its wings it hardly has to work, so once it has tipped over it is much
 * quieter. The loops are made by {@code blender/build_fan_sounds.py}.
 */
public final class FanSound extends AbstractTickableSoundInstance {

    private enum Part { NEAR, FAR, WHINE }

    /** The turbines, beside the propellers they drive. They are what is left to hear while the engines run down. */
    private static final double WHINES = 0.4;
    /** Between these distances, in blocks, one loop gives way to the other. */
    private static final double NEAR = 18;
    private static final double FAR = 60;

    private final VehicleEntity vehicle;
    private final Part part;
    private double works;

    public static void start(SoundManager sounds, VehicleEntity vehicle) {
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.FAN_NEAR, Part.NEAR));
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.FAN_FAR, Part.FAR));
    }

    /** For a drone with a propeller in the open. Its loops come from {@code blender/build_propeller_sounds.py}. */
    public static void startPropeller(SoundManager sounds, VehicleEntity vehicle) {
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.PROPELLER_NEAR, Part.NEAR));
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.PROPELLER_FAR, Part.FAR));
    }

    /** For a big plane with several of them. {@code blender/build_propeller_sounds.py} makes these as well. */
    public static void startTurboprops(SoundManager sounds, VehicleEntity vehicle) {
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.TURBOPROP_NEAR, Part.NEAR));
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.TURBOPROP_FAR, Part.FAR));
        sounds.play(new FanSound(vehicle, ModernWarfareSounds.TANDEM_TURBINE, Part.WHINE));
    }

    private FanSound(VehicleEntity vehicle, SoundEvent loop, Part part) {
        super(loop, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.part = part;
        this.looping = true;
        this.delay = 0;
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
        double speed = vehicle.rotorSpeed();
        works += (Math.min(1, vehicle.state().throttle() * 1.5) - works) * 0.12;
        double away = Minecraft.getInstance().getSoundManager().getListenerTransform().position().distanceTo(vehicle.position());
        double close = Math.clamp((FAR - away) / (FAR - NEAR), 0.0, 1.0);
        if (part == Part.WHINE) {
            volume = (float) (Math.min(1, speed * 3) * WHINES * (1 - 0.5 * works));
            pitch = (float) (0.5 + 0.6 * speed);
            return;
        }
        volume = (float) (speed * speed * (0.35 + 0.65 * works) * (part == Part.NEAR ? close : (1 - close * 0.6) * 0.8));
        pitch = (float) Math.clamp(speed * (0.78 + 0.3 * works), 0.5, 1.4);
    }
}
