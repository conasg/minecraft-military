package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.Overpressure;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/** Custom synthesized Geiger-Müller tube sound events for realistic radiation audio feedback. */
public final class OverpressureSounds {

    public static final SoundEvent GEIGER_CLICK = registerSound("geiger_click");
    public static final SoundEvent GEIGER_CRACKLE = registerSound("geiger_crackle");

    private OverpressureSounds() {}

    public static void register() {
        // Static initializers register sound events.
    }

    private static SoundEvent registerSound(String path) {
        Identifier id = Overpressure.id(path);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }
}
