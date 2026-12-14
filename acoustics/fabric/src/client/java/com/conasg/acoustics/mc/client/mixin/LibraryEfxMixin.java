package com.conasg.acoustics.mc.client.mixin;

import com.conasg.acoustics.mc.client.OpenAlEfxManager;
import com.mojang.blaze3d.audio.DeviceList;
import com.mojang.blaze3d.audio.Library;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ties {@link OpenAlEfxManager}'s OpenAL Soft EFX object lifecycle cleanly to Minecraft's
 * {@link Library#init} and {@link Library#cleanup}, ensuring all EFX filters/effects/aux-slots
 * are created on a live context and destroyed BEFORE {@code alcDestroyContext}.
 */
@Mixin(Library.class)
public abstract class LibraryEfxMixin {

    @Inject(method = "init(Ljava/lang/String;Lcom/mojang/blaze3d/audio/DeviceList;Z)V", at = @At("TAIL"))
    private void acoustics$onLibraryInit(String deviceName, DeviceList deviceList, boolean enableHrtf, CallbackInfo ci) {
        OpenAlEfxManager.onLibraryInit();
    }

    @Inject(method = "cleanup()V", at = @At("HEAD"))
    private void acoustics$onLibraryCleanup(CallbackInfo ci) {
        OpenAlEfxManager.onLibraryCleanup();
    }
}
