package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.EngineLayer;
import com.conasg.modernwarfare.core.vehicle.EngineRunner;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * One layer of a vehicle's engine, which runs while somebody is at the wheel and rises and falls with the gears.
 * The layers are made by {@code blender/build_truck_sounds.py}.
 */
public final class VehicleSound extends AbstractTickableSoundInstance {

    /** It must not hold on to the vehicle itself, or none would ever be forgotten. */
    private static final Map<VehicleEntity, Engine> ENGINES = new WeakHashMap<>();

    private final VehicleEntity vehicle;
    private final EngineLayer layer;
    private final boolean pulling;

    public static void start(SoundManager sounds, VehicleEntity vehicle) {
        List<SoundEvent> loops = ModernWarfareSounds.ENGINES.getOrDefault(vehicle.spec().voice().recordings(), List.of());
        ENGINES.remove(vehicle); // the game uses the same numbers again in another world, and tells vehicles apart by them
        List<EngineLayer> layers = vehicle.spec().voice().layers();
        for (int i = 0; i < loops.size(); i++) {
            sounds.play(new VehicleSound(vehicle, loops.get(i), layers.get(i % layers.size()), i < layers.size()));
        }
    }

    private VehicleSound(VehicleEntity vehicle, SoundEvent sound, EngineLayer layer, boolean pulling) {
        super(sound, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.vehicle = vehicle;
        this.layer = layer;
        this.pulling = pulling;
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
        EngineRunner runner = engine(vehicle);
        double speed = runner.firing();
        double share = pulling ? runner.power() : 1 - runner.power();
        volume = (float) (runner.loudness() * layer.gain(speed) * share);
        pitch = (float) Math.clamp(layer.pitch(speed), 0.5, 2.0);
    }

    private void follow() {
        x = vehicle.getX();
        y = vehicle.getY() + 1.0;
        z = vehicle.getZ();
    }

    /** A vehicle's engine as it is heard now, and as its dials show it. */
    static EngineRunner engine(VehicleEntity vehicle) {
        return ENGINES.computeIfAbsent(vehicle, v -> new Engine(new EngineRunner(v.spec()))).now(vehicle);
    }

    /** The one engine that all the layers of a vehicle listen to. Whichever asks first in a tick moves it on. */
    private static final class Engine {

        private final EngineRunner runner;
        private int age = -1;

        Engine(EngineRunner runner) {
            this.runner = runner;
        }

        EngineRunner now(VehicleEntity vehicle) {
            if (vehicle.tickCount != age) {
                age = vehicle.tickCount;
                VehicleState state = vehicle.state();
                runner.tick(vehicle.isRunning(), state.forwardSpeed(), state.throttle());
            }
            return runner;
        }
    }
}
