package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Entity-attached FPV rotor buzz with motor spool-up/down and airspeed/Doppler pitch modulation. */
public class DroneSoundInstance extends AbstractTickableSoundInstance {

    private final DroneEntity drone;

    public DroneSoundInstance(DroneEntity drone) {
        super(ModernWarfareSounds.DRONE_ROTOR, SoundSource.NEUTRAL, SoundInstance.createUnseededRandom());
        this.drone = drone;
        this.looping = true;
        this.delay = 0;
        this.volume = 0.0f;
        this.x = drone.getX();
        this.y = drone.getY();
        this.z = drone.getZ();
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (drone.isRemoved()) {
            stop();
            return;
        }
        this.x = drone.getX();
        this.y = drone.getY();
        this.z = drone.getZ();

        float spool = drone.spool();
        this.volume = ModernWarfareSounds.DRONE_ROTOR_VOLUME * spool;
        if (spool <= 0.0f) {
            this.pitch = ModernWarfareSounds.DRONE_ROTOR_IDLE_PITCH;
            return;
        }

        Vec3 velocity = drone.velocityPerTick().scale(20.0);
        double speed = velocity.length();
        double idle = ModernWarfareSounds.DRONE_ROTOR_IDLE_PITCH;
        double base = idle + spool * (1.0 - idle) + speed * ModernWarfareSounds.DRONE_ROTOR_PITCH_PER_SPEED;
        this.pitch = (float) Mth.clamp(base * doppler(velocity), 0.5, 2.0);
    }

    private double doppler(Vec3 velocity) {
        Minecraft mc = Minecraft.getInstance();
        Vec3 listener = mc.gameRenderer.mainCamera().position();
        Vec3 toListener = listener.subtract(drone.position());
        double distance = toListener.length();
        if (distance < 1.0e-3) {
            return 1.0;
        }
        double closing = velocity.dot(toListener.scale(1.0 / distance));
        double vs = ModernWarfareSounds.DOPPLER_SPEED_OF_SOUND;
        closing = Mth.clamp(closing, -0.8 * vs, 0.8 * vs);
        return vs / (vs - closing);
    }
}
