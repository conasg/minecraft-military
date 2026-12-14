package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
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

/** Renders the short and medium rotating radar dishes using vanilla 26.3 extract/submit. */
public final class RadarBlockRenderer
        implements BlockEntityRenderer<RadarBlockEntity, RadarBlockRenderer.RadarRenderState> {

    public static final Identifier SHORT_TEXTURE = ModernWarfare.id("textures/block/radar.png");
    public static final Identifier MEDIUM_TEXTURE = ModernWarfare.id("textures/block/radar_medium.png");

    private final RadarModel model;
    private final Identifier texture;
    private final double ticksPerRotation;

    public RadarBlockRenderer(BlockEntityRendererProvider.Context context,
                              ModelLayerLocation layer, Identifier texture, double ticksPerRotation) {
        this.model = new RadarModel(context.bakeLayer(layer));
        this.texture = texture;
        this.ticksPerRotation = ticksPerRotation;
    }

    @Override
    public RadarRenderState createRenderState() {
        return new RadarRenderState();
    }

    @Override
    public void extractRenderState(RadarBlockEntity radar, RadarRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(radar, state, crumbling);
        state.operational = radar.operational();
        double ticks = radar.getLevel() != null ? radar.getLevel().getGameTime() + partialTick : 0.0;
        state.dishYawRad = (float) ((ticks % ticksPerRotation) / ticksPerRotation * (Math.PI * 2.0));
    }

    @Override
    public void submit(RadarRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.5, 0.0, 0.5);
        poseStack.scale(1f, -1f, 1f);
        collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(texture),
                state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    public static final class RadarRenderState extends BlockEntityRenderState {
        public boolean operational;
        public float dishYawRad;
    }
}
