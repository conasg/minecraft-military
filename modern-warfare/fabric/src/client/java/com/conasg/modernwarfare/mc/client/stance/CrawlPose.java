package com.conasg.modernwarfare.mc.client.stance;

import com.conasg.modernwarfare.mc.stance.Lying;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Somebody on the ground as others see them. The game lays the whole model on its belly, so that what was up now points
 * ahead. Head and hands still have to go where that person looks.
 */
public final class CrawlPose {

    /** How fast they take turns, for the way crawled: a pull of each arm for a little over a block. */
    private static final float STEPS = 1.25f;
    /** From this pace on they move as far as they can. Slower than the slowest crawl, so that it never looks half-hearted. */
    private static final float PACE = 0.10f;
    /** Feet and hands rest on the ground, which is a little below the middle of the body. */
    private static final float SINKS = 0.08f;
    /** How far the legs lie apart, and how far a thigh swings out as its knee comes up beside the hip. */
    private static final float SPREAD = 0.10f;
    private static final float KNEE = 0.42f;
    /** How far the hip follows the knee, in sixteenths of a block. */
    private static final float DRAWN = 4.0f;
    /** An arm that reaches points ahead and a little inwards. One that has pulled lies with its elbow out. */
    private static final float INWARDS = -0.15f;
    private static final float ELBOW = 0.47f;
    private static final float REACH = 3.2f;
    private static final float LIFTS = 0.30f;
    /** The shoulder of the arm that reaches comes up, and the spine bends from side to side. */
    private static final float ROLL = 0.24f;
    private static final float BEND = 0.13f;
    private static final float SHOULDER = 5;
    private static final float SPINE = 12;

    /** How far the feet come up behind somebody in the air, and the one a little before the other. */
    private static final float KICKS = 0.42f;
    private static final float APART = 0.14f;
    /** Ticks in which a dive shows, or is forgotten again. */
    private static final float COMES = 4;
    private static final float GOES = 6;

    /** From 0 to 1: how much of a dive there is, and how much of it is in the air. */
    private record Dives(float much, float air, float at) {
    }

    private static final RenderStateDataKey<Dives> DIVES = RenderStateDataKey.create(() -> "modern_warfare dive");
    private static final Dives NONE = new Dives(0, 0, 0);
    private static final Map<Avatar, Dives> ALL = new WeakHashMap<>();

    private CrawlPose() {
    }

    public static void mark(Avatar avatar, AvatarRenderState state, float partialTick) {
        boolean dives = avatar instanceof Player player && Lying.isDiving(player);
        Dives was = ALL.get(avatar);
        if (!dives && was == null) {
            state.setData(DIVES, NONE);
            return;
        }
        float now = avatar.tickCount + partialTick;
        float passed = was == null ? 0 : Math.clamp(now - was.at, 0, GOES);
        float much = was == null ? 0 : was.much;
        float air = was == null ? 0 : was.air;
        Dives is = new Dives(toward(much, dives, passed), toward(air, dives && !avatar.onGround(), passed), now);
        if (dives || is.much > 0) {
            ALL.put(avatar, is);
        } else {
            ALL.remove(avatar);
        }
        state.setData(DIVES, is);
    }

    private static float toward(float value, boolean there, float passed) {
        return Math.clamp(value + (there ? passed / COMES : -passed / GOES), 0, 1);
    }

    private static Dives dives(AvatarRenderState state) {
        return state.getDataOrDefault(DIVES, NONE);
    }

    /**
     * Moves somebody back as they go down, so that their middle stays where they are. The game does that in an instant, with
     * their feet a block below the ground.
     */
    public static void settle(PoseStack pose, AvatarRenderState state) {
        float flat = flat(state);
        float turn = Mth.HALF_PI * flat;
        pose.translate(0, flat * (0.3f * Mth.cos(turn) - Mth.sin(turn)), flat * (0.3f * Mth.sin(turn) + Mth.cos(turn)));
    }

    /** How far somebody has got to the ground: 1 on their belly. */
    public static float flat(AvatarRenderState state) {
        return state.isInWater || state.isFallFlying ? 0 : state.swimAmount;
    }

    /** Lifts the head to look ahead. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        float flat = flat(state);
        if (flat > 0) {
            model.head.xRot = state.xRot * Mth.DEG_TO_RAD;
            model.head.yRot = state.yRot * Mth.DEG_TO_RAD;
            lay(model.head, flat);
            crawl(model, state, flat);
        }
    }

    /** From 0 for somebody who lies still to 1 for somebody who crawls. */
    public static float moving(AvatarRenderState state) {
        return Mth.smoothstep(Math.min(1, state.walkAnimationSpeed / PACE)) * flat(state) * (1 - dives(state).much);
    }

    /**
     * An arm reaches ahead while the knee on the other side comes up; then that arm pulls and that leg pushes, and the other
     * two come forward. Nobody has elbows or knees here, so shoulders and hips slide to make up for them. The game would
     * have them swim, with the feet kicking in the air.
     */
    private static void crawl(PlayerModel model, AvatarRenderState state, float flat) {
        float moves = moving(state);
        float phase = state.walkAnimationPos * STEPS;
        float right = Mth.sin(phase) * moves;
        float comes = Mth.cos(phase) * moves;
        model.body.yRot += ROLL * right;
        model.body.zRot += BEND * right;
        leg(model.rightLeg, flat, 1, (moves - right) / 2);
        leg(model.leftLeg, flat, -1, (moves + right) / 2);
        float kicks = Mth.smoothstep(dives(state).air) * flat;
        model.rightLeg.xRot += KICKS * kicks;
        model.leftLeg.xRot += (KICKS - APART) * kicks;
        for (ModelPart leg : new ModelPart[] {model.rightLeg, model.leftLeg}) {
            leg.x -= SPINE * Mth.sin(BEND * right);
        }
        if (state.swingAnimation <= 0) {
            arm(model.rightArm, flat, 1, right, moves, Math.max(0, comes));
            arm(model.leftArm, flat, -1, -right, moves, Math.max(0, -comes));
        }
        model.rightArm.z += SHOULDER * Mth.sin(ROLL * right);
        model.leftArm.z -= SHOULDER * Mth.sin(ROLL * right);
    }

    /** @param drawn from 0, stretched out behind, to 1 with the knee beside the hip */
    private static void leg(ModelPart leg, float flat, int side, float drawn) {
        leg.setRotation(Mth.lerp(flat, leg.xRot, -SINKS), Mth.lerp(flat, leg.yRot, 0), Mth.lerp(flat, leg.zRot, side * (SPREAD + KNEE * drawn)));
        leg.y -= DRAWN * drawn;
    }

    /**
     * @param reach from -1 at the end of a pull to 1 stretched out ahead
     * @param comes how fast it is on its way forward, off the ground
     */
    private static void arm(ModelPart arm, float flat, int side, float reach, float moves, float comes) {
        float pulled = (moves - reach) / 2;
        arm.setRotation(Mth.lerp(flat, arm.xRot, SINKS - Mth.HALF_PI - LIFTS * comes), Mth.lerp(flat, arm.yRot, side * Mth.lerp(pulled, INWARDS, ELBOW)), Mth.lerp(flat, arm.zRot, 0));
        lay(arm, flat);
        arm.y -= REACH * reach;
    }

    /** Puts a limb between a pose it was given before and the one it has now: 0 leaves it, 1 puts it back. */
    public static void back(ModelPart part, PartPose before, float much) {
        if (much <= 0) {
            return;
        }
        Quaternionf now = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot);
        Vector3f turned = now.slerp(new Quaternionf().rotationZYX(before.zRot(), before.yRot(), before.xRot()), much).getEulerAnglesZYX(new Vector3f());
        part.setRotation(turned.x, turned.y, turned.z);
    }

    /** Takes a shoulder back to where it is on somebody who does not crawl. */
    public static void settle(ModelPart part, float much) {
        PartPose at = part.getInitialPose();
        part.setPos(Mth.lerp(much, part.x, at.x()), Mth.lerp(much, part.y, at.y()), Mth.lerp(much, part.z, at.z()));
    }

    /** Keeps a limb pointing where it would on somebody upright, while the body under it lies down. */
    public static void lay(ModelPart part, float flat) {
        if (flat > 0) {
            Vector3f turned = new Matrix3f().rotationX(-Mth.HALF_PI * flat).rotateZYX(part.zRot, part.yRot, part.xRot).getEulerAnglesZYX(new Vector3f());
            part.setRotation(turned.x, turned.y, turned.z);
        }
    }

    /** A place on the body that lies down, as seen from limbs that {@link #lay} has yet to turn. */
    public static Vector3f raise(Vector3f place, float flat) {
        return new Vector3f(place).rotateX(Mth.HALF_PI * flat);
    }
}
