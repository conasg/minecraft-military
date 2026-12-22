package com.conasg.modernengineering.mc.client.display;

import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.util.function.Function;

/**
 * Shared generic {@link BlockEntityRenderer} for all multi-block wall displays across Modern
 * Engineering and Modern Warfare. Non-master tiles skip rendering so every merged {@code W×H}
 * display draws as a single crisp, bezel-less, full-bright quad.
 */
public final class WallDisplayRenderer<T extends BlockEntity & WallDisplayTile, S>
        implements BlockEntityRenderer<T, WallDisplayRenderer.DisplayRenderState> {

    private static final float BEZEL_MARGIN = 0.04f;
    // Wall monitor slice is 3/16 blocks deep from rear wall: -0.5 + 3/16 + 0.004 = -0.3085
    private static final float SCREEN_Z = -0.3085f;

    private static final int SHADER_PACK_PICTURE_SHADE = 150;

    private final WallDisplayCache<T, S> cache;
    private final Function<T, @Nullable Identifier> livePicture;

    public WallDisplayRenderer(BlockEntityRendererProvider.Context context, WallDisplayCache<T, S> cache) {
        this(context, cache, tile -> null);
    }

    /**
     * @param livePicture texture of a picture rendered on the graphics card to show in place of the
     *                    display's normal contents, or null when there is none
     */
    public WallDisplayRenderer(BlockEntityRendererProvider.Context context, WallDisplayCache<T, S> cache,
                               Function<T, @Nullable Identifier> livePicture) {
        this.cache = cache;
        this.livePicture = livePicture;
    }

    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public DisplayRenderState createRenderState() {
        return new DisplayRenderState();
    }

    @Override
    public void extractRenderState(T tile, DisplayRenderState state, float partialTick,
                                   Vec3 cameraPos, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(tile, state, crumbling);
        state.isMaster = tile.isMaster();
        if (!state.isMaster) {
            state.textureId = null;
            return;
        }
        state.facing = tile.getBlockState().getValue(HorizontalDirectionalBlock.FACING);
        state.width = tile.displayWidth();
        state.height = tile.displayHeight();
        state.textureId = livePicture.apply(tile);
        state.bottomUp = state.textureId != null;
        if (state.bottomUp) {
            return;
        }
        double gameTime = tile.getLevel() != null ? tile.getLevel().getGameTime() + partialTick : 0.0;
        WallDisplayCache.Surface<S> surface = cache.getOrRender(tile, gameTime, false);
        state.textureId = surface.textureId;
    }

    @Override
    public void submit(DisplayRenderState state, PoseStack pose,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        if (!state.isMaster || state.textureId == null || IrisRenderGuard.isShadowPass()) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.rotate(Axis.YP.rotationDegrees(-state.facing.toYRot()));

        float x1 = -0.5f + BEZEL_MARGIN;
        float x2 = -0.5f + state.width - BEZEL_MARGIN;
        float y1 = -0.5f + BEZEL_MARGIN;
        float y2 = -0.5f + state.height - BEZEL_MARGIN;
        int light = LightCoordsUtil.FULL_BRIGHT;

        collector.submitCustomGeometry(pose, RenderTypes.text(state.textureId), (entry, vc) ->
                quad(entry.pose(), vc, x1, y1, x2, y2, SCREEN_Z, state.bottomUp, light));
        pose.popPose();
    }

    private static void quad(Matrix4f m, VertexConsumer vc, float x1, float y1, float x2, float y2, float z,
                             boolean bottomUp, int light) {
        float top = bottomUp ? 1f : 0f;
        // Shader packs treat a bright screen as a lamp and bleach a full-colour picture, so hand it over darker.
        int shade = bottomUp && IrisRenderGuard.isShaderPackInUse() ? SHADER_PACK_PICTURE_SHADE : 255;
        vc.addVertex(m, x1, y1, z).setColor(shade, shade, shade, 255).setUv(0f, 1f - top).setLight(light);
        vc.addVertex(m, x2, y1, z).setColor(shade, shade, shade, 255).setUv(1f, 1f - top).setLight(light);
        vc.addVertex(m, x2, y2, z).setColor(shade, shade, shade, 255).setUv(1f, top).setLight(light);
        vc.addVertex(m, x1, y2, z).setColor(shade, shade, shade, 255).setUv(0f, top).setLight(light);
    }

    public static final class DisplayRenderState extends BlockEntityRenderState {
        public boolean isMaster;
        public Direction facing = Direction.NORTH;
        public int width = 1;
        public int height = 1;
        /** Pictures drawn on the graphics card start at the bottom row; ordinary images start at the top. */
        public boolean bottomUp;
        @Nullable
        public Identifier textureId;
    }
}
