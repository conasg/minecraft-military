package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.GravityBombEntity;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import java.util.EnumMap;
import java.util.Map;

/**
 * Draws every missile and rocket from its Blender model: cruise missiles, SAM and ABM interceptors,
 * ballistic missiles (whole on the way up, only the warhead cone on the way down) and artillery rockets.
 */
public final class CruiseMissileRenderer<T extends CruiseMissileEntity>
        extends EntityRenderer<T, CruiseMissileRenderer.MissileRenderState> {

    /**
     * What the missile looks like. {@code lift} raises the model's centreline above the entity's feet;
     * {@code reach} is how far the nose is above the mouth of the tube as the missile appears.
     */
    enum Airframe {
        CRUISE("storm_shadow", "storm_shadow", 0.288f, 2.54f),
        SAM("sam_interceptor", "sam_interceptor", 0f, 2.24f),
        ABM("abm_interceptor", "abm_interceptor", 0f, 3.06f),
        BALLISTIC("ballistic_missile", "ballistic_missile", 0f, 2.92f),
        REENTRY("reentry_vehicle", "ballistic_missile", 0f, 0f),
        ARTILLERY("artillery_rocket", "artillery_rocket", 0f, 0f),
        INCENDIARY_ROCKET("artillery_rocket", "artillery_incendiary_rocket", 0f, 0f),
        MINE_ROCKET("artillery_rocket", "artillery_mine_rocket", 0f, 0f),
        GUIDED_ROCKET("guided_rocket", "rocket_pod", 0f, 0f),
        TACTICAL_MISSILE("tactical_missile", "rocket_pod", 0f, 0f),
        SHELL("howitzer_shell", "pzh", 0f, 0f),
        MORTAR_ROUND("mortar_round", "mortar", 0f, 0f),
        THERMITE_SHELL("howitzer_incendiary_shell", "pzh", 0f, 0f),
        MINE_SHELL("howitzer_mine_shell", "pzh", 0f, 0f),
        SMOKE_SHELL("howitzer_smoke_shell", "pzh", 0f, 0f),
        FLARE_SHELL("howitzer_illumination_shell", "pzh", 0f, 0f),
        THERMITE_ROUND("mortar_incendiary_round", "mortar", 0f, 0f),
        SMOKE_ROUND("mortar_smoke_round", "mortar", 0f, 0f),
        FLARE_ROUND("mortar_illumination_round", "mortar", 0f, 0f),
        BOMB("gravity_bomb", "gripen", 0f, 0f);

        private final Identifier mesh;
        private final RenderType renderType;
        private final float lift;
        private final float reach;

        Airframe(String mesh, String texture, float lift, float reach) {
            this.mesh = ModernWarfare.id("models/entity/" + mesh + ".obj");
            this.renderType = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + texture + ".png"));
            this.lift = lift;
            this.reach = reach;
        }

        static Airframe of(CruiseMissileEntity missile) {
            if (missile instanceof BallisticMissileEntity ballistic) {
                if (ballistic.isClientGuidedRocket()) {
                    return GUIDED_ROCKET;
                } else if (ballistic.isClientTacticalMissile()) {
                    return TACTICAL_MISSILE;
                } else if (ballistic.isClientShell()) {
                    boolean small = ballistic.isClientMortarRound();
                    return switch (ballistic.clientFilling()) {
                        case EXPLOSIVE -> small ? MORTAR_ROUND : SHELL;
                        case INCENDIARY -> small ? THERMITE_ROUND : THERMITE_SHELL;
                        case MINES -> MINE_SHELL;
                        case SMOKE -> small ? SMOKE_ROUND : SMOKE_SHELL;
                        case ILLUMINATION -> small ? FLARE_ROUND : FLARE_SHELL;
                    };
                } else if (!ballistic.isClientHeavyBallistic()) {
                    return switch (ballistic.clientFilling()) {
                        case EXPLOSIVE, SMOKE, ILLUMINATION -> ARTILLERY;
                        case INCENDIARY -> INCENDIARY_ROCKET;
                        case MINES -> MINE_ROCKET;
                    };
                }
                return ballistic.isClientReentry() ? REENTRY : BALLISTIC;
            }
            if (missile.isInterceptor()) {
                return missile.isAntiBallistic() ? ABM : SAM;
            }
            return missile instanceof GravityBombEntity ? BOMB : CRUISE;
        }
    }

    /** The longest model reaches this far from its entity, whose own box is much smaller. */
    private static final double CULLING_REACH = 2.5;

    /** The cruise missile's wing hinges, as in {@code build_cruise_missile.py}. */
    private static final float HINGE_X = 0.096f;
    private static final float HINGE_Y = 0.132f;
    private static final float HINGE_Z = -0.192f;
    /** Folded, a wing is this fraction of its chord, lies along the spine and hides inside the hull. */
    private static final float FOLDED_CHORD = 0.45f;
    private static final float WING_SWEEP = 0.57f / 1.38f;
    public static final float FOLDED_TAIL = 0.48f;

    private final Map<Airframe, ObjEntityMesh> meshes = new EnumMap<>(Airframe.class);
    private final ObjEntityMesh leftWing;
    private final ObjEntityMesh rightWing;
    private final ObjEntityMesh tail;

    public CruiseMissileRenderer(EntityRendererProvider.Context context) {
        super(context);
        for (Airframe airframe : Airframe.values()) {
            meshes.put(airframe, ObjEntityMesh.load(context.getResourceManager(), airframe.mesh));
        }
        leftWing = TurretMeshes.load("storm_shadow_wing_left");
        rightWing = TurretMeshes.load("storm_shadow_wing_right");
        tail = TurretMeshes.load("storm_shadow_tail");
    }

    @Override
    public MissileRenderState createRenderState() {
        return new MissileRenderState();
    }

    @Override
    protected AABB getBoundingBoxForCulling(T missile, float partialTick) {
        return super.getBoundingBoxForCulling(missile, partialTick).inflate(CULLING_REACH);
    }

    @Override
    public void extractRenderState(T missile, MissileRenderState state, float partialTick) {
        super.extractRenderState(missile, state, partialTick);
        state.yaw = Mth.rotLerp(partialTick, missile.yRotO, missile.getYRot());
        state.pitch = Mth.lerp(partialTick, missile.xRotO, missile.getXRot());
        state.airframe = Airframe.of(missile);
        state.unfolded = missile.unfolded(partialTick);
        state.sunk = missile.emerging(partialTick) * state.airframe.reach;
    }

    @Override
    public void submit(MissileRenderState state, PoseStack poseStack,
                       SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.translate(0.0f, state.airframe.lift - state.sunk, 0.0f);
        poseStack.rotate(Axis.YP.rotationDegrees(180f + state.yaw));
        poseStack.rotate(Axis.XP.rotationDegrees(state.pitch));
        if (state.airframe == Airframe.BOMB) { // modelled nose first, like everything on a vehicle
            poseStack.rotate(Axis.YP.rotationDegrees(180f));
        }
        RenderType renderType = state.airframe.renderType;
        meshes.get(state.airframe).submit(poseStack, collector, renderType, state.lightCoords);
        if (state.airframe == Airframe.CRUISE) {
            float open = Mth.smoothstep(state.unfolded);
            submitWing(rightWing, 1.0f, open, poseStack, collector, renderType, state.lightCoords);
            submitWing(leftWing, -1.0f, open, poseStack, collector, renderType, state.lightCoords);
            float spread = Mth.lerp(open, FOLDED_TAIL, 1.0f);
            poseStack.scale(spread, spread, 1.0f);
            tail.submit(poseStack, collector, renderType, state.lightCoords);
        }
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    private static void submitWing(ObjEntityMesh wing, float side, float open, PoseStack poseStack,
                                   SubmitNodeCollector collector, RenderType renderType, int light) {
        float chord = Mth.lerp(open, FOLDED_CHORD, 1.0f);
        float folded = Mth.HALF_PI - (float) Math.atan(WING_SWEEP * chord);
        poseStack.pushPose();
        poseStack.translate(side * HINGE_X, HINGE_Y, HINGE_Z);
        poseStack.rotate(Axis.YP.rotation(-side * folded * (1.0f - open)));
        poseStack.scale(1.0f, 1.0f, chord);
        wing.submit(poseStack, collector, renderType, light);
        poseStack.popPose();
    }

    public static class MissileRenderState extends EntityRenderState {
        public float yaw;
        public float pitch;
        public float propSpinRad;
        Airframe airframe = Airframe.CRUISE;
        private float unfolded = 1.0f;
        private float sunk;
    }
}
