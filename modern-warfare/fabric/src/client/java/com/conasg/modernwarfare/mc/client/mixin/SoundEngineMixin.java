package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.PilotEars;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Camera;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEngine;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Keeps a drone pilot's ears on their own head instead of on the drone. */
@Mixin(SoundEngine.class)
public abstract class SoundEngineMixin {

    @ModifyVariable(method = "updateSource", at = @At("HEAD"), argsOnly = true)
    private Camera modernWarfare$hearFromBody(Camera view) {
        Camera ears = PilotEars.camera();
        return ears != null ? ears : view;
    }

    @WrapMethod(method = "tick")
    private void modernWarfare$tickFromBody(boolean paused, Operation<Void> original) {
        PilotEars.soundIsAsking(true);
        try {
            original.call(paused);
        } finally {
            PilotEars.soundIsAsking(false);
        }
    }

    @WrapMethod(method = "play")
    private SoundEngine.PlayResult modernWarfare$playFromBody(SoundInstance sound,
                                                             Operation<SoundEngine.PlayResult> original) {
        PilotEars.soundIsAsking(true);
        try {
            return original.call(sound);
        } finally {
            PilotEars.soundIsAsking(false);
        }
    }
}
