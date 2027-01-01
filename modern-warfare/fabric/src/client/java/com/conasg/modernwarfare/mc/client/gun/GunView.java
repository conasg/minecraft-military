package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.core.gun.GunFittings;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.GunMotion;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.core.gun.GunSway;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.uniform.UniformLook;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The gun as its owner sees it, with both hands on it. Where the sight of a rifle or machine gun
 * is follows from what is fitted to it ({@link GunFittings}); those of the launchers must match {@code build_anti_tank_launcher.py},
 * {@code build_javelin.py} and {@code build_stinger.py}. The drone jammer has the rifle's sight in the same place. The red
 * dot is where the line from the eye along the barrel crosses the glass, so it stays true however the gun moves.
 */
public final class GunView {

    private static final RenderType GLOW = RenderTypes.eyes(ModernWarfare.id("textures/entity/white.png"));

    private static final float GLASS = 0.0168f;
    /** How far the glass is from the eye. */
    private static final float RELIEF = 0.175f;
    private static final float DOT = 0.00062f;

    private static final Vector3f RIGHT_ELBOW = new Vector3f(0.34f, -0.62f, 0.86f);
    private static final Vector3f ELBOW_OUT = new Vector3f(0.95f, -0.50f, 0.62f);
    private static final Vector3f LEFT_ELBOW = new Vector3f(-0.40f, -0.62f, 0.74f);
    private static final Vector3f LEFT_ELBOW_OUT = new Vector3f(-0.80f, -0.72f, 0.50f);
    private static final float ARM = 0.40f;
    private static final float ARM_LONG = 1.05f;

    /** How much of the swing of each step is left down the sight. */
    private static final float STEPS = 0.06f;

    private static final Matrix4f STILL = new Matrix4f();
    /** How much of looking the gun over is shown, and the last moment of it, so that breaking it off is no jump. */
    private static float looks;
    private static double seen;

    private GunView() {
    }

    /** Where the sight is: to the right, up and back, and where the gun is held at the hip. */
    private record Hold(float sightX, float sight, float sightZ, Vector3f atHip) {
        static final Hold RIFLE = new Hold(0, 0.120f, -0.035f, new Vector3f(0.165f, -0.205f, -0.42f));
        static final Vector3f MACHINE_GUN = new Vector3f(0.175f, -0.225f, -0.42f);
        static final Vector3f MARKSMAN = new Vector3f(0.170f, -0.215f, -0.42f);

        /** Beside the head. The eye is to the left of the tube. */
        static final Hold LAUNCHER = new Hold(-0.095f, 0.190f, -0.060f, new Vector3f(0.215f, -0.330f, -0.34f));

        /** The eyepiece is to the left of the tube too. */
        static final Hold JAVELIN = new Hold(-0.070f, 0.075f, 0.110f, new Vector3f(0.200f, -0.255f, -0.42f));

        /** Open folding ring sight on the left of the tube: matches {@code build_stinger.py}. */
        static final Hold STINGER = new Hold(-0.068f, 0.148f, -0.065f, new Vector3f(0.195f, -0.265f, -0.38f));

        private static Hold fitted(GunSetup gun, Vector3f atHip) {
            return new Hold(0, (float) GunFittings.sightHeight(gun), (float) GunFittings.sightAt(gun), atHip);
        }

        static Hold of(GunSetup gun) {
            return switch (gun.kind()) {
                case DRONE_JAMMER -> RIFLE;
                case ASSAULT_RIFLE -> fitted(gun, RIFLE.atHip);
                case LIGHT_MACHINE_GUN -> fitted(gun, MACHINE_GUN);
                case MARKSMAN_RIFLE -> fitted(gun, MARKSMAN);
                case ANTI_TANK_LAUNCHER -> LAUNCHER;
                case JAVELIN -> JAVELIN;
                case STINGER -> STINGER;
            };
        }
    }

    /** Draws one of the player's bare or sleeved arms, hand at the bottom. */
    public interface Arms {
        void draw(PoseStack pose, HumanoidArm arm);
    }

    /**
     * Remembers where the hands would be if they did not lag behind the eyes, nor swing from side to side with each step:
     * so close to the eye, that would throw the sight right off what it is aimed at.
     */
    public static void remember(PoseStack pose) {
        STILL.set(pose.last().pose());
        STILL.setTranslation(STILL.m30() * STEPS, STILL.m31() * STEPS, STILL.m32() * STEPS);
    }

    /** @param lowered from 0 in place to 1 out of sight, while it is being taken out */
    public static void submit(PoseStack pose, SubmitNodeCollector out, int light, float lowered, Arms arms) {
        GunKind kind = GunHands.held();
        if (kind == null) {
            return;
        }
        if (GunHands.atScope(Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true)) > 0) {
            return; // the eye is behind the scope: see GunScope
        }
        GunMotion motion = GunMotion.of(kind);
        GunSetup setup = GunHands.setup();
        Hold hold = Hold.of(setup);
        float partial = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float aim = GunHands.aimed(partial);
        float run = GunHands.running(partial);
        float hip = 1 - aim;
        double twist = GunHands.recoil().twist();
        float shove = (float) GunHands.recoil().shove();
        float reload = GunHands.reloaded(partial);
        boolean empty = GunHands.wasEmpty();
        // The steps are shares of the short reload
        double share = reload < 0 ? 0 : reload * setup.reloadTicks(empty) / (double) setup.reloadTicks(false);
        double drawn = GunHands.drawn(partial);

        pose.pushPose();
        // Down the sight the gun must point exactly where the eye does
        // While running the swing of the gun itself is enough
        pose.last().pose().lerp(STILL, Math.max(aim, 0.6f * run));
        // Until it is drawn the game still puts away what was held before
        boolean coming = drawn < motion.draw().end();
        pose.translate(Mth.lerp(aim, hold.atHip.x, -hold.sightX), Mth.lerp(aim, hold.atHip.y, -hold.sight) - (coming ? 0 : 0.55f * lowered),
                Mth.lerp(aim, hold.atHip.z, -RELIEF - hold.sightZ));
        // Down the sight its size makes no difference: what is larger is further away
        float size = Mth.lerp(hip, 1, GunMeshes.SIZE);
        pose.scale(size, size, size);
        sway(pose, GunHands.sway(), partial, run, hip);
        pose.rotate(Axis.YP.rotationDegrees(3.0f * hip));
        if (coming) {
            move(pose, motion.draw().at(drawn), hip);
        }
        if (reload >= 0) {
            move(pose, motion.reload(share, empty), 1);
        }
        looks = Mth.lerp(0.25f, looks, GunHands.inspected(partial) > 0 ? 1 : 0);
        if (looks > 0.01f) {
            seen = GunHands.inspected(partial) > 0 ? GunHands.inspected(partial) : seen;
            move(pose, motion.inspect().at(seen), looks * hip);
        }
        pose.translate(0, 0.004f * shove * hip, shove * Mth.lerp(aim, 0.048f, 0.018f));
        pose.rotate(Axis.XP.rotationDegrees(shove * Mth.lerp(aim, 3.2f, 0.35f)));
        pose.rotate(Axis.ZP.rotationDegrees((float) twist * Mth.lerp(aim, 4.5f, 0.5f)));
        pose.rotate(Axis.YP.rotationDegrees((float) twist * 1.2f * hip));

        GunMeshes meshes = GunMeshes.of(kind);
        meshes.submitGun(setup, pose, out, light, (float) motion.cover(share), GunHands.rested(partial));
        if (GunHands.isTransmitting()) {
            meshes.submitLamps(pose, out);
        }
        Vector3f left = vector(reload < 0 ? motion.front() : motion.hand(share, empty));
        float reloads = reload < 0 ? 0 : Mth.smoothstep(Math.clamp(Math.min(reload / 0.14f, (1 - reload) / 0.14f), 0, 1));
        left.y += (float) Mth.lerp(reloads, GunFittings.frontHand(setup), GunFittings.magazineHand(setup));
        pose.pushPose();
        if (reload >= 0) {
            carry(pose, motion.carried(share, empty));
        }
        if (kind.locksOn() ? GunHands.hasTube(share) : !kind.isThrownAway() || GunHands.isLoaded()) {
            meshes.submitMagazine(setup, pose, out, light);
        }
        pose.popPose();
        if (aim > 0.5f && setup.hasRedDot()) {
            redDot(pose, out, hold);
        }
        // The elbow goes out to the side while there is something to see behind it
        float busy = reload < 0 ? looks * hip : reloads;
        reach(pose, arms, HumanoidArm.RIGHT, vector(motion.grip(share, reload >= 0 && empty)), new Vector3f(RIGHT_ELBOW).lerp(ELBOW_OUT, busy), 1 / size);
        // Reaching over the gun it comes from the side, or it would hide what it does
        if (!UniformLook.isHandBusy()) {
            reach(pose, arms, HumanoidArm.LEFT, left, new Vector3f(LEFT_ELBOW).lerp(LEFT_ELBOW_OUT, Mth.smoothstep(Math.clamp(left.y / 0.09f, 0, 1))), 1 / size);
        }
        pose.popPose();
    }

    /** How far the gun in the player's hands points away from where they look: up and to the left, in degrees. */
    static double[] turned(float partial) {
        GunKind kind = GunHands.held();
        if (kind == null) {
            return new double[2];
        }
        GunMotion motion = GunMotion.of(kind);
        GunSetup setup = GunHands.setup();
        float hip = 1 - GunHands.aimed(partial);
        float run = GunHands.running(partial);
        double up = -14 * run;
        double left = 34 * run;
        double drawn = GunHands.drawn(partial);
        float reload = GunHands.reloaded(partial);
        if (drawn < motion.draw().end()) {
            up += motion.draw().at(drawn)[3] * hip;
            left += motion.draw().at(drawn)[4] * hip;
        }
        if (reload >= 0) {
            double[] at = motion.reload(reload * setup.reloadTicks(GunHands.wasEmpty()) / (double) setup.reloadTicks(false), GunHands.wasEmpty());
            up += at[3];
            left += at[4];
        }
        if (looks > 0.01f) {
            up += motion.inspect().at(seen)[3] * looks * hip;
            left += motion.inspect().at(seen)[4] * looks * hip;
        }
        return new double[] {up, left};
    }

    /** Moves a magazine or tube to where {@link GunMotion#carried} says it is. */
    static void carry(PoseStack pose, double[] by) {
        pose.translate(by[0], by[1], by[2]);
        pose.rotate(Axis.XP.rotationDegrees((float) by[3]));
    }

    private static Vector3f vector(double[] at) {
        return new Vector3f((float) at[0], (float) at[1], (float) at[2]);
    }

    /** What the body does to the gun: steps, landings and sidesteps. */
    private static void sway(PoseStack pose, GunSway sway, float partial, float run, float hip) {
        float lean = (float) sway.lean(partial);
        float sink = (float) sway.sink(partial);
        double stride = sway.stride(partial);
        float side = (float) Math.sin(stride);
        float bounce = (float) Math.cos(2 * stride);
        pose.translate(-0.012f * lean * hip, -0.055f * sink * hip, 0);
        pose.rotate(Axis.ZP.rotationDegrees(-3.5f * lean * hip));
        pose.rotate(Axis.XP.rotationDegrees(5f * sink * hip));
        // Running: carried across the body, swinging with the shoulders
        pose.translate((-0.05f + 0.026f * side) * run, (0.018f + 0.006f * bounce) * run, 0.02f * run);
        pose.rotate(Axis.YP.rotationDegrees((34 + 5 * side) * run));
        pose.rotate(Axis.XP.rotationDegrees((-14 + 2.5f * bounce) * run));
        pose.rotate(Axis.ZP.rotationDegrees((8 - 4 * side) * run));
    }

    /** Moves the gun by a pose of {@link GunMotion}, or by a part of it. */
    private static void move(PoseStack pose, double[] by, float share) {
        pose.translate(by[0] * share, by[1] * share, by[2] * share);
        pose.rotate(Axis.YP.rotationDegrees((float) by[4] * share));
        pose.rotate(Axis.XP.rotationDegrees((float) by[3] * share));
        pose.rotate(Axis.ZP.rotationDegrees((float) by[5] * share));
    }

    private static void redDot(PoseStack pose, SubmitNodeCollector out, Hold hold) {
        Vector3f eye = pose.last().pose().invertAffine(new Matrix4f()).mul(STILL).transformPosition(new Vector3f());
        float x = eye.x;
        float y = eye.y - hold.sight;
        if (x * x + y * y > GLASS * GLASS) {
            return; // the eye is not behind it
        }
        out.submitCustomGeometry(pose, GLOW, (p, vc) -> {
            for (int i = 0; i < 2; i++) { // a sharp middle in a faint glow
                float r = i == 0 ? 1.7f * DOT : DOT;
                int colour = i == 0 ? 0xFFC0140C : 0xFFFF5038;
                float cut = r * 0.42f;
                float[][] rows = {{-r, -cut, cut}, {-cut, cut, r}, {cut, r, cut}}; // from, to, and how wide to either side
                for (float[] row : rows) {
                    float[][] corners = {{-row[2], row[0]}, {row[2], row[0]}, {row[2], row[1]}, {-row[2], row[1]}};
                    for (float[] c : corners) {
                        vc.addVertex(p, eye.x + c[0], eye.y + c[1], hold.sightZ + i * 0.0002f).setColor(colour).setUv(0.5f, 0.5f)
                                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightCoordsUtil.FULL_BRIGHT).setNormal(p, 0, 0, 1);
                    }
                }
            }
        });
    }

    /** Puts an arm so that the hand is at one place on the gun and the elbow off toward another. */
    public static void reach(PoseStack pose, Arms arms, HumanoidArm which, Vector3f hand, Vector3f elbow) {
        reach(pose, arms, which, hand, elbow, 1);
    }

    private static void reach(PoseStack pose, Arms arms, HumanoidArm which, Vector3f hand, Vector3f elbow, float size) {
        pose.pushPose();
        pose.translate(hand.x, hand.y, hand.z);
        // The model hangs down its +Y, from the shoulder at 2 to the fingers at 12 sixteenths, 6 sixteenths off its middle
        pose.rotate(new Quaternionf().rotationTo(new Vector3f(0, -1, 0), new Vector3f(elbow).normalize()));
        pose.scale(ARM * size, ARM_LONG * size, ARM * size);
        pose.translate((which == HumanoidArm.RIGHT ? 6 : -6) / 16f, -11f / 16, 0);
        arms.draw(pose, which);
        pose.popPose();
    }
}
