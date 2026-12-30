package com.conasg.overpressure.mc.client.mixin;

import com.conasg.overpressure.mc.client.BlastPostEffect;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionsToRender;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;
import java.util.OptionalDouble;

/** Copies the depth picture after everything solid is drawn and before anything see-through is. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {

    @WrapOperation(
            method = "lambda$addMainPass$0",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/renderer/LevelRenderer;executeClassicTransparency(Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/renderpearl/api/commands/RenderPass;)V"
            )
    )
    private void overpressure$keepSolidDepth(LevelRenderer renderer, ChunkSectionsToRender chunks,
                                             FeatureRenderDispatcher.PreparedFrame frame, RenderPass pass,
                                             Operation<Void> original, @Local LocalRef<RenderPass> current) {
        RenderTarget main = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        if (!BlastPostEffect.wantsSolidDepth() || main.getColorTextureView() == null) {
            original.call(renderer, chunks, frame, pass);
            return;
        }
        // Nothing can be copied during a pass, so end this one and go on in another
        pass.close();
        BlastPostEffect.keepSolidDepth(main, false);
        try (RenderPass rest = RenderSystem.getDevice().createCommandEncoder().createRenderPass(
                () -> "Overpressure See-through", main.getColorTextureView(), Optional.empty(),
                main.getDepthTextureView(), OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(rest);
            current.set(rest); // Iris before 1.12 looks for the pass there, ends it and leaves its own
            original.call(renderer, chunks, frame, rest);
        }
    }
}
