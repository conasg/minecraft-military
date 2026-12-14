package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.JammerBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Renders the Electronic Warfare EM Jammer emitter tower with rotating quad-panel array when active. */
public final class JammerRenderer
        implements BlockEntityRenderer<JammerBlockEntity, JammerRenderer.JammerRenderState> {

    public static final Identifier TEXTURE = ModernWarfare.id("textures/block/jammer.png");

    private final JammerModel model;

    public JammerRenderer(BlockEntityRendererProvider.Context context) {
        this.model = new JammerModel(context.bakeLayer(ModernWarfareModelLayers.JAMMER));
    }

    @Override
    public JammerRenderState createRenderState() {
        return new JammerRenderState();
    }

    @Override
    public void extractRenderState(JammerBlockEntity jammer, JammerRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(jammer, state, crumbling);
        state.emitting = jammer.isEmitting();
        double ticks = jammer.getLevel() != null ? jammer.getLevel().getGameTime() + partialTick : 0.0;
        state.spinRad = state.emitting ? (float) ((ticks * 0.09) % (Math.PI * 2.0)) : 0f;
    }

    @Override
    public void submit(JammerRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.scale(1f, -1f, 1f);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(TEXTURE),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    public static final class JammerRenderState extends BlockEntityRenderState {
        public boolean emitting;
        public float spinRad;
    }
}
