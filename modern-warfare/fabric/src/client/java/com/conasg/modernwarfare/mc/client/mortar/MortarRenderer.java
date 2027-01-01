package com.conasg.modernwarfare.mc.client.mortar;

import com.conasg.modernwarfare.core.mortar.MortarArc;
import com.conasg.modernwarfare.core.mortar.MortarRound;
import com.conasg.modernwarfare.core.vehicle.Filling;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.mortar.MortarEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

/** Draws a mortar as it is set now, its legs sliding with it, and a round on its way in. Its sizes match {@code build_mortar.py}. */
public final class MortarRenderer extends EntityRenderer<MortarEntity, MortarRenderer.State> {

    /** Along the tube, where the legs hold it and the sight sits. */
    static final double COLLAR = 0.80;
    private static final double FEET = 0.85;
    /** From the middle of the round to the end of its tail. */
    private static final double HALF_ROUND = 0.22;
    /** How deep it is when it is gone from sight. */
    private static final double DEEP = 0.75;

    private final ObjEntityMesh plate;
    private final ObjEntityMesh tube;
    private final ObjEntityMesh screw;
    private final ObjEntityMesh legs;
    private final ObjEntityMesh sight;
    private final Map<Filling, ObjEntityMesh> rounds = new EnumMap<>(Filling.class);
    private final RenderType paint = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/mortar.png"));

    public MortarRenderer(EntityRendererProvider.Context context) {
        super(context);
        plate = load(context, "plate");
        tube = load(context, "tube");
        screw = load(context, "screw");
        legs = load(context, "legs");
        sight = load(context, "sight");
        rounds.put(Filling.EXPLOSIVE, load(context, "round"));
        for (Filling kind : new Filling[] {Filling.INCENDIARY, Filling.SMOKE, Filling.ILLUMINATION}) {
            rounds.put(kind, load(context, kind.name().toLowerCase(Locale.ROOT) + "_round"));
        }
    }

    private static ObjEntityMesh load(EntityRendererProvider.Context context, String part) {
        return ObjEntityMesh.load(context.getResourceManager(), ModernWarfare.id("models/entity/mortar_" + part + ".obj"));
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    protected AABB getBoundingBoxForCulling(MortarEntity mortar, float partialTick) {
        return super.getBoundingBoxForCulling(mortar, partialTick).inflate(0.8);
    }

    @Override
    public void extractRenderState(MortarEntity mortar, State state, float partialTick) {
        super.extractRenderState(mortar, state, partialTick);
        state.middle = (float) mortar.middle();
        state.heading = (float) mortar.heading(partialTick);
        state.loft = (float) MortarArc.loft(mortar.distance(partialTick));
        state.dropped = mortar.dropped(partialTick);
        state.filling = mortar.filling();
        MortarStance.works(mortar);
    }

    @Override
    public void submit(State state, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        pose.pushPose();
        pose.pushPose();
        pose.rotate(Axis.YP.rotation(state.middle));
        plate.submit(pose, out, paint, state.lightCoords);
        pose.popPose();

        pose.rotate(Axis.YP.rotation(state.heading));
        double up = MortarArc.PIVOT + COLLAR * Math.sin(state.loft);
        double ahead = COLLAR * Math.cos(state.loft);
        float lean = (float) Math.atan2(ahead - FEET, up);

        pose.pushPose();
        pose.translate(0, MortarArc.PIVOT, 0);
        pose.rotate(Axis.XP.rotation(Mth.HALF_PI - state.loft));
        tube.submit(pose, out, paint, state.lightCoords);
        if (state.dropped >= 0) {
            pose.translate(0, MortarArc.TUBE + HALF_ROUND * (1 - 0.35 * Math.min(1, state.dropped / MortarRound.HELD))
                    - DEEP * MortarRound.depth(state.dropped), 0);
            pose.rotate(Axis.XP.rotation(Mth.HALF_PI)); // it is modelled nose along -Z
            rounds.getOrDefault(state.filling, ObjEntityMesh.EMPTY).submit(pose, out, paint, state.lightCoords);
        }
        pose.popPose();

        pose.pushPose();
        pose.translate(0, up, ahead);
        sight.submit(pose, out, paint, state.lightCoords);
        pose.rotate(Axis.XP.rotation(lean));
        screw.submit(pose, out, paint, state.lightCoords);
        pose.popPose();

        pose.translate(0, 0, FEET);
        pose.rotate(Axis.XP.rotation(lean));
        pose.translate(0, 0, 0.0575);
        legs.submit(pose, out, paint, state.lightCoords);
        pose.popPose();
        super.submit(state, pose, out, camera);
    }

    /** What one frame needs to know. */
    public static final class State extends EntityRenderState {
        private float middle;
        private float heading;
        private float loft;
        private float dropped = -1;
        private Filling filling = Filling.EXPLOSIVE;
    }
}
