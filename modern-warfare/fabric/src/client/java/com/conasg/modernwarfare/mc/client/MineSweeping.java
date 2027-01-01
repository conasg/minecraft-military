package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.charge.MineDetector;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import com.conasg.modernwarfare.mc.charge.ChargeEntity;
import com.conasg.modernwarfare.mc.charge.MineDetectorItem;
import com.conasg.modernwarfare.mc.client.gun.GunView;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.ragdoll.Ragdolls;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.special.NoDataSpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/** The mine detector at work: what it feels, what is heard of it, and how it is held by its owner and by others. */
public final class MineSweeping {

    private static final RenderType PAINT = RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/mine_detector.png"));
    private static final RenderStateDataKey<Float> ARM = RenderStateDataKey.create(() -> "modern_warfare mine detector");
    /** How far off others are heard, and a little more. */
    private static final double NEAR = 24;
    /** The disc hovers this high. */
    private static final float HOVERS = 0.09f;
    /** How far up or down a slope it follows the ground. */
    private static final double SLOPE = 0.9;
    /** While its owner runs. */
    private static final float LIFTED = 0.55f;
    private static final float SHOULDER = 1.29f;
    /** How much lower it is on somebody who sneaks. */
    private static final float SNEAKS = 0.30f;
    /** From the shoulder to the disc. */
    private static final float ARM_AND_POLE = 1.80f;
    /** How far the arm is turned in, so that the disc is before the middle of the body. */
    private static final float INWARD = 0.21f;
    /** In build_mine_detector.py too. */
    private static final float LAMP_Z = -0.155f;
    private static final float LAMP_GAP = 0.021f;
    private static final float LAMP_Y = 0.0435f;
    private static final float HANDLE_ENDS = 0.28f;

    private static final Map<Player, Sweep> SWEEPS = new WeakHashMap<>();
    @Nullable
    private static Meshes meshes;

    private record Meshes(ObjEntityMesh whole, ObjEntityMesh grip, ObjEntityMesh pole, ObjEntityMesh disc, ObjEntityMesh on, ObjEntityMesh off) {
        private static ObjEntityMesh load(String part) {
            return ObjEntityMesh.load(Minecraft.getInstance().getResourceManager(), ModernWarfare.id("models/entity/mine_detector" + part + ".obj"));
        }

        static Meshes load() {
            return new Meshes(load(""), load("_grip"), load("_pole"), load("_disc"), load("_lamp_on"), load("_lamp_off"));
        }
    }

    /** One player's detector. */
    private static final class Sweep {
        private final MineDetector detector = new MineDetector();
        private double signal;
        /** Where the disc is: ahead of the feet, and above them. */
        private float ahead = (float) MineDetector.AHEAD;
        private float aheadBefore = ahead;
        private float height;
        private float heightBefore;
        private float lifted = 1;
        private float liftedBefore = 1;
        private boolean sounds;

        float ahead(float partial) {
            return Mth.lerp(partial, aheadBefore, ahead);
        }

        float height(float partial) {
            return Mth.lerp(partial, heightBefore, height) + HOVERS + LIFTED * Mth.lerp(partial, liftedBefore, lifted);
        }
    }

    private MineSweeping() {
    }

    public static void register() {
        SpecialModelRenderers.ID_MAPPER.put(ModernWarfare.id("mine_detector"), Unbaked.CODEC);
    }

    private static Meshes meshes() {
        Meshes all = meshes;
        if (all == null) {
            all = Meshes.load();
            meshes = all;
        }
        return all;
    }

    /** The files may have changed. */
    private static void forget() {
        meshes = null;
    }

    private static boolean holds(@Nullable Player player) {
        return player != null && MineDetectorItem.holds(player);
    }

    public static boolean takesBothHands() {
        return holds(Minecraft.getInstance().player);
    }

    /** Whether somebody stands or walks with it, so that it can be held to the ground. */
    private static boolean isOnFoot(Player player) {
        return holds(player) && player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSwimming() && !player.isFallFlying()
                && !Lying.is(player) && !Ragdolls.is(player) && !Wounds.is(player);
    }

    // --- What it feels ---------------------------------------------------------------------------

    public static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        LocalPlayer self = mc.player;
        if (level == null || self == null || mc.isPaused()) {
            return;
        }
        SWEEPS.keySet().removeIf(player -> player.isRemoved() || !holds(player));
        for (Player player : level.players()) {
            if (holds(player) && player.closerThan(self, NEAR)) {
                sweep(mc, level, player, SWEEPS.computeIfAbsent(player, any -> new Sweep()));
            }
        }
    }

    private static void sweep(Minecraft mc, ClientLevel level, Player player, Sweep sweep) {
        boolean works = isOnFoot(player) && !player.isSprinting();
        sweep.liftedBefore = sweep.lifted;
        sweep.lifted = Math.clamp(sweep.lifted + (works ? -0.2f : 0.2f), 0f, 1f);
        Vec3 way = ahead(player.getYRot());
        findGround(level, player, sweep, way);
        Vec3 disc = player.position().add(way.scale(sweep.ahead)).add(0, sweep.height, 0);
        double signal = 0;
        if (works && sweep.lifted <= 0) {
            for (ChargeEntity charge : level.getEntitiesOfClass(ChargeEntity.class, new AABB(disc, disc).inflate(2.2, MineDetector.LEVEL, 2.2))) {
                signal = Math.max(signal, MineDetector.signal(charge.kind(), Math.hypot(charge.getX() - disc.x, charge.getZ() - disc.z)));
            }
        }
        sweep.signal = signal;
        if (sweep.detector.tick(signal)) {
            Vec3 at = box(player);
            mc.getSoundManager().play(new SimpleSoundInstance(ModernWarfareSounds.MINE_DETECTOR_BEEP, SoundSource.PLAYERS, 0.45f, 1, SoundInstance.createUnseededRandom(),
                    at.x, at.y, at.z));
        }
        if (!MineDetector.isSteady(signal)) {
            sweep.sounds = false; // and the tone dies away by itself
        } else if (!sweep.sounds) {
            sweep.sounds = true;
            mc.getSoundManager().play(new Tone(player, sweep));
        }
    }

    private static Vec3 ahead(float yaw) {
        return Vec3.directionFromRotation(0, yaw);
    }

    /** Where it beeps: at the handle. */
    private static Vec3 box(Player player) {
        return player.position().add(ahead(player.getYRot()).scale(0.5)).add(0, 1, 0);
    }

    /** The disc stops before walls and follows steps and slopes. */
    private static void findGround(ClientLevel level, Player player, Sweep sweep, Vec3 way) {
        sweep.aheadBefore = sweep.ahead;
        sweep.heightBefore = sweep.height;
        Vec3 from = player.position().add(0, SLOPE + 0.15, 0);
        double free = MineDetector.AHEAD;
        BlockHitResult wall = clip(level, player, from, from.add(way.scale(free + 0.14)));
        if (wall.getType() == HitResult.Type.BLOCK) {
            free = Math.max(0.35, wall.getLocation().distanceTo(from) - 0.14);
        }
        Vec3 above = from.add(way.scale(free));
        BlockHitResult ground = clip(level, player, above, above.add(0, -2 * SLOPE - 0.15, 0));
        double height = ground.getType() == HitResult.Type.BLOCK ? Math.clamp(ground.getLocation().y - player.getY(), -SLOPE, SLOPE) : 0;
        sweep.ahead += (float) (free - sweep.ahead) * 0.5f;
        sweep.height += (float) (height - sweep.height) * 0.4f;
    }

    private static BlockHitResult clip(ClientLevel level, Player player, Vec3 from, Vec3 to) {
        return level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    /** Right above a mine. */
    private static final class Tone extends AbstractTickableSoundInstance {
        private static final float LOUD = 0.42f;
        private final Player player;
        private final Sweep sweep;

        Tone(Player player, Sweep sweep) {
            super(ModernWarfareSounds.MINE_DETECTOR_TONE, SoundSource.PLAYERS, SoundInstance.createUnseededRandom());
            this.player = player;
            this.sweep = sweep;
            looping = true;
            delay = 0;
            volume = 0.01f;
            follow();
        }

        @Override
        public void tick() {
            boolean goesOn = !player.isRemoved() && holds(player) && MineDetector.isSteady(sweep.signal);
            volume = goesOn ? Math.min(LOUD, volume + 0.15f) : volume - 0.15f;
            if (volume <= 0) {
                stop();
                return;
            }
            follow();
        }

        private void follow() {
            Vec3 at = box(player);
            x = at.x;
            y = at.y;
            z = at.z;
        }
    }

    // --- The player's own view -------------------------------------------------------------------

    /** @return whether nothing else should be drawn in the hands */
    public static boolean submit(PoseStack pose, SubmitNodeCollector out, int light, float partial, float lowered, GunView.Arms arms) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !holds(player)) {
            return false;
        }
        Sweep sweep = SWEEPS.get(player);
        if (sweep == null || !isOnFoot(player)) {
            return true;
        }
        Camera camera = mc.gameRenderer.mainCamera();
        Vec3 disc = player.getPosition(partial).add(ahead(player.getViewYRot(partial)).scale(sweep.ahead(partial))).add(0, sweep.height(partial), 0);
        // Hands are drawn with a view angle of their own. This puts the disc on the spot on the screen where that place really is
        float wider = (float) (Math.tan(Math.toRadians(Camera.BASE_HUD_FOV) / 2) / Math.tan(Math.toRadians(camera.getFov()) / 2));
        Vector3f end = seen(camera, disc.subtract(camera.position()).toVector3f());
        end.mul(wider, wider, 1);
        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float down = (float) Math.toRadians(player.getViewXRot(partial));
        Vector3f hand = new Vector3f(side * 0.26f, -0.30f, -0.50f).rotateX(0.30f * down);
        float away = 0.7f * lowered;
        hand.y -= away;
        end.y -= away;

        Meshes all = meshes();
        Vector3f level = seen(camera, new Vector3f(0, 1, 0));
        Vector3f along = new Vector3f(end).sub(hand);
        float length = along.length();
        pose.pushPose();
        pose.translate(hand.x, hand.y, hand.z);
        Quaternionf turn = turn(new Vector3f(0, 1, 0), along);
        pose.rotate(turn);
        all.grip.submitWhole(pose, out, PAINT, light);
        int lit = MineDetector.lamps(sweep.signal);
        for (int i = 0; i < MineDetector.LAMPS; i++) {
            pose.pushPose();
            pose.translate((i - (MineDetector.LAMPS - 1) / 2f) * LAMP_GAP, LAMP_Y - 0.002f, LAMP_Z);
            (i < lit ? all.on : all.off).submitWhole(pose, out, PAINT, i < lit ? LightCoordsUtil.FULL_BRIGHT : light);
            pose.popPose();
        }
        // From below right, however the pole is turned
        Vector3f elbow = turn.transformInverse(new Vector3f(side * 0.34f, -0.42f, 0.85f));
        GunView.reach(pose, arms, player.getMainArm(), new Vector3f(0, -0.005f, 0.01f), elbow);
        pose.translate(0, 0, -HANDLE_ENDS);
        pose.scale(1, 1, Math.max(0.01f, length - HANDLE_ENDS));
        all.pole.submitWhole(pose, out, PAINT, light);
        pose.popPose();

        pose.pushPose();
        pose.translate(end.x, end.y, end.z);
        pose.rotate(level(level, along));
        all.disc.submitWhole(pose, out, PAINT, light);
        pose.popPose();
        return true;
    }

    private static Vector3f seen(Camera camera, Vector3f way) {
        return new Vector3f(-way.dot(camera.leftVector()), way.dot(camera.upVector()), -way.dot(camera.forwardVector()));
    }

    /** Turns what leads along -Z so that it leads along {@code way}, with its top toward {@code up}. */
    private static Quaternionf turn(Vector3f up, Vector3f way) {
        Vector3f back = new Vector3f(way).negate().normalize();
        Vector3f right = new Vector3f(up).cross(back).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(right, new Vector3f(back).cross(right), back));
    }

    /** The same, but with its top exactly {@code up}. */
    private static Quaternionf level(Vector3f up, Vector3f way) {
        Vector3f top = new Vector3f(up).normalize();
        Vector3f right = new Vector3f(way).cross(top).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(right, top, new Vector3f(right).cross(top)));
    }

    // --- In the hands of others ------------------------------------------------------------------

    public static void mark(Avatar avatar, AvatarRenderState state, float partial) {
        Sweep sweep = avatar instanceof Player player && isOnFoot(player) ? SWEEPS.get(player) : null;
        if (sweep == null) {
            state.setData(ARM, null);
            return;
        }
        float drop = SHOULDER - (avatar.isCrouching() ? SNEAKS : 0) - sweep.height(partial);
        state.setData(ARM, (float) -Math.acos(Math.clamp(drop / ARM_AND_POLE, -0.2f, 1.0f)));
    }

    /** The arm points at the disc, wherever they look. */
    public static void pose(PlayerModel model, AvatarRenderState state) {
        Float arm = state.getData(ARM);
        if (arm != null) {
            boolean right = state.mainArm == HumanoidArm.RIGHT;
            (right ? model.rightArm : model.leftArm).setRotation(arm, Math.clamp(model.head.yRot, -1.0f, 1.0f) + (right ? -INWARD : INWARD), 0);
        }
    }

    /** What the item's file asks for with the type {@code modern_warfare:mine_detector}. */
    record Unbaked() implements NoDataSpecialModelRenderer.Unbaked {
        static final MapCodec<Unbaked> CODEC = MapCodec.unit(new Unbaked());

        @Override
        public MapCodec<Unbaked> type() {
            return CODEC;
        }

        @Override
        public SpecialModelRenderer<Void> bake(SpecialModelRenderer.BakingContext context) {
            forget();
            return new Held();
        }
    }

    private record Held() implements NoDataSpecialModelRenderer {
        @Override
        public void submit(PoseStack pose, SubmitNodeCollector out, int light, int overlay, boolean foil, int outline) {
            pose.pushPose();
            pose.translate(0.5f, 0.5f, 0.5f);
            meshes().whole.submitWhole(pose, out, PAINT, light);
            pose.popPose();
        }

        @Override
        public void getExtents(Consumer<Vector3fc> out) {
            out.accept(new Vector3f(0.35f, 0.35f, -0.95f));
            out.accept(new Vector3f(0.65f, 0.60f, 0.80f));
        }
    }
}
