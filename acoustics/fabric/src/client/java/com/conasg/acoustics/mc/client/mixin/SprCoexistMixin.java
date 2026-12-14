package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.Acoustics;
import com.conasg.acoustics.mc.client.OpenAlEfxManager;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clean coexistence hook for Sound Physics Remastered: skips SPR's straight-line occlusion,
 * sound repositioning, and 128-ray environment evaluation on Acoustics-managed explosions and
 * terrain slap-back reflections (which compute their own Stokes-Kirchhoff low-pass, diffraction
 * bass-carry, and directional cliff echoes), while leaving every vanilla and third-party sound
 * 100% untouched for SPR's full raytraced reverb and occlusion.
 */
@Pseudo
@Mixin(targets = "com.sonicether.soundphysics.SoundPhysics", remap = false)
public abstract class SprCoexistMixin {

    @Inject(
            method = "processSound(IDDDLnet/minecraft/sounds/SoundSource;Lnet/minecraft/resources/Identifier;F)Lnet/minecraft/world/phys/Vec3;",
            at = @At("HEAD"),
            cancellable = true,
            require = 0
    )
    private static void acoustics$skipSprOnManagedSources(
            int source, double posX, double posY, double posZ,
            SoundSource category, Identifier sound, float directCutoffMultiplier,
            CallbackInfoReturnable<Vec3> cir) {
        if (OpenAlEfxManager.isManagedPlayingSource(source)
                || (sound != null && Acoustics.MOD_ID.equals(sound.getNamespace()))) {
            cir.setReturnValue(null);
        }
    }
}
