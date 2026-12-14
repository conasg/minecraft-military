package com.conasg.acoustics.mc.client.mixin;

import net.fabricmc.loader.api.FabricLoader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Conditional mixin plugin for Acoustics: enables {@code SprCoexistMixin} strictly when
 * Sound Physics Remastered ({@code sound_physics_remastered}) is loaded alongside Acoustics.
 */
public final class AcousticsMixinPlugin implements IMixinConfigPlugin {

    private static final String SPR_MIXIN = "com.conasg.acoustics.mc.client.mixin.SprCoexistMixin";
    private boolean sprLoaded;

    @Override
    public void onLoad(String mixinPackage) {
        this.sprLoaded = FabricLoader.getInstance().isModLoaded("sound_physics_remastered");
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (SPR_MIXIN.equals(mixinClassName)) {
            return sprLoaded;
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
