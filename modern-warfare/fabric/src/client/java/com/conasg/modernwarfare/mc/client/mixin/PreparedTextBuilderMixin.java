package com.conasg.modernwarfare.mc.client.mixin;

import com.conasg.modernwarfare.mc.client.RankTag;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** The background of a text reaches one dot further left than its letters. A rank's patch covers that dot instead of moving it. */
@Mixin(targets = "net.minecraft.client.gui.Font$PreparedTextBuilder")
public abstract class PreparedTextBuilderMixin {

    @WrapWithCondition(method = "accept(ILnet/minecraft/network/chat/Style;Lnet/minecraft/client/gui/font/glyphs/BakedGlyph;)Z",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font$PreparedTextBuilder;markBackground(FFF)V"))
    private boolean modernWarfare$patchToTheEdge(@Coerce Object text, float x, float y, float advance, @Local(argsOnly = true) Style style) {
        return !RankTag.FONT.equals(style.getFont());
    }
}
