package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Renders offensive Storm Shadow / SCALP-EG cruise missiles (via Blender-exported {@link ObjEntityMesh}),
 * slim SAM/ABM interceptor rockets (via {@link MissileModel}), and ballistic missiles using vanilla 26.3
 * extract/submit rendering with smooth {@link Mth#rotLerp} attitude interpolation.
 */
public final class CruiseMissileRenderer<T extends CruiseMissileEntity>
        extends EntityRenderer<T, CruiseMissileRenderer.MissileRenderState> {

    public static final Identifier CRUISE_TEXTURE = ModernWarfare.id("textures/entity/cruise_missile.png");
    public static final Identifier STORM_SHADOW_TEXTURE = ModernWarfare.id("textures/entity/storm_shadow.png");
    public static final Identifier STORM_SHADOW_OBJ = ModernWarfare.id("models/entity/storm_shadow.obj");
    public static final Identifier BALLISTIC_TEXTURE = ModernWarfare.id("textures/entity/ballistic_missile.png");
    public static final Identifier OWA_TEXTURE = ModernWarfare.id("textures/entity/owa_drone.png");

    /** Optional uniform runtime scale for Storm Shadow (1.0 = exported 80% scale: 4.08 x 2.40 x 0.70 blocks). */
    public static final float STORM_SHADOW_SCALE = 1.0f;
    /** Centers Storm Shadow Y span [-0.292, +0.416] (mid +0.062) inside 0.70-tall hitbox (mid +0.350). */
    private static final float STORM_SHADOW_Y_OFFSET = 0.288f;
    private static final float PROP_SPIN_REV_PER_TICK = 1.15f;

    private final MissileModel model;
    private final Identifier texture;
    @Nullable
    private final ObjEntityMesh stormShadowMesh;

    public CruiseMissileRenderer(EntityRendererProvider.Context context,
                                 ModelLayerLocation layer, Identifier texture,
                                 boolean useStormShadowMesh) {
        super(context);
        this.model = new MissileModel(context.bakeLayer(layer));
        this.texture = texture;
        this.stormShadowMesh = useStormShadowMesh
                ? ObjEntityMesh.load(context.getResourceManager(), STORM_SHADOW_OBJ)
                : null;
    }

    public static CruiseMissileRenderer<CruiseMissileEntity> cruise(EntityRendererProvider.Context ctx) {
        return new CruiseMissileRenderer<>(ctx, ModernWarfareModelLayers.CRUISE_MISSILE, CRUISE_TEXTURE, true);
    }

    public static <T extends CruiseMissileEntity> CruiseMissileRenderer<T> forVariant(
            EntityRendererProvider.Context ctx, ModelLayerLocation layer, Identifier texture) {
        return new CruiseMissileRenderer<>(ctx, layer, texture, false);
    }

    @Override
    public MissileRenderState createRenderState() {
        return new MissileRenderState();
    }

    @Override
    public void extractRenderState(T missile, MissileRenderState state, float partialTick) {
        super.extractRenderState(missile, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, missile.yRotO, missile.getYRot());
        state.pitch = Mth.lerp(partialTick, missile.xRotO, missile.getXRot());
        state.propSpinRad = (float) ((missile.tickCount + partialTick) * PROP_SPIN_REV_PER_TICK * Math.PI * 2.0);
        state.isInterceptor = missile.isInterceptor();
    }

    @Override
    public void submit(MissileRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        if (stormShadowMesh != null && !stormShadowMesh.isEmpty() && !state.isInterceptor) {
            RenderType renderType = RenderTypes.entityCutoutCull(STORM_SHADOW_TEXTURE);
            int light = state.lightCoords;
            poseStack.translate(0.0f, STORM_SHADOW_Y_OFFSET, 0.0f);
            poseStack.rotate(Axis.YP.rotationDegrees(180f + state.yaw));
            poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
            if (STORM_SHADOW_SCALE != 1.0f) {
                poseStack.scale(STORM_SHADOW_SCALE, STORM_SHADOW_SCALE, STORM_SHADOW_SCALE);
            }
            collector.submitCustomGeometry(poseStack, renderType,
                    (pose, vc) -> stormShadowMesh.render(pose, vc, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF));
        } else {
            poseStack.rotate(Axis.YP.rotationDegrees(180f + state.yaw));
            poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
            poseStack.scale(1f, -1f, 1f);
            collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(texture),
                    state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
        }
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    public static final class MissileRenderState extends EntityRenderState {
        public float yaw;
        public float pitch;
        public float propSpinRad;
        public boolean isInterceptor;
    }
}
