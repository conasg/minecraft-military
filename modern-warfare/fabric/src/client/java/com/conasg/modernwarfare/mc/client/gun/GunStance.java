package com.conasg.modernwarfare.mc.client.gun;

import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.client.stance.CrawlPose;
import com.conasg.modernwarfare.core.gun.GunKind;
import com.conasg.modernwarfare.core.gun.ReloadStep;
import com.conasg.modernwarfare.mc.gun.GunHandling;
import com.conasg.modernwarfare.mc.client.jammer.JammerSound;
import com.conasg.modernwarfare.mc.gun.GunItem;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * How somebody with a gun looks from outside. At rest they carry it low. To aim, and for a while after each shot, they hold
 * it up to where they look. The front hand always reaches for the handguard, wherever the gun points, and while they
 * reload it goes down to the belt for a magazine, or over the shoulder for a tube ({@link GunTubeLayer}).
 */
public final class GunStance {

    private static final RenderStateDataKey<Pose> POSE = RenderStateDataKey.create(() -> "modern_warfare gun stance");
    private static final Map<LivingEntity, GunStance> ALL = new WeakHashMap<>();

    /** Ticks after a shot in which the gun stays up. */
    private static final float ALERT = 40;
    /** Ticks until the gun is up, or down again. */
    private static final float RISES = 3;
    private static final float SINKS = 9;
    /** Along the gun from the hand on its grip, in sixteenths of a block. */
    private static final float HANDGUARD = 5.2f * GunMeshes.SIZE;
    private static final float MAGAZINE = 1.8f * GunMeshes.SIZE;
    private static final float ARM = 10;
    private static final float SHOULDER = 5;
    /** Where new magazines hang: in front of the left hip, from the left shoulder. */
    private static final Vector3f BELT = new Vector3f(-1.5f, 9f, -3f);
    /** Where the left hand gets hold of a tube carried on the back: at the right shoulder. */
    private static final Vector3f BACK = new Vector3f(-9f, 0.5f, -5.5f);
    /** Ticks for which a new tube is still drawn after a reload, until news of the loaded launcher arrives. */
    private static final float NEWS = 5;

    private float raised;
    private float shotAt = -1000;
    private float seenAt = -1000;
    private float reloadAt = -1;
    private float reloaded = -1;
    private float busyAt = -1000;

    private GunStance() {
    }

    /**
     * @param reload from 0 to 1, or -1
     * @param tube   the same for as long as a new tube is on its way to a launcher, or -1
     */
    record Pose(GunKind kind, float raised, float kick, float reload, float run, float tube) {
    }

    /** Somebody has fired. */
    public static void fired(LivingEntity shooter) {
        ALL.computeIfAbsent(shooter, e -> new GunStance()).shotAt = shooter.tickCount;
    }

    public static void mark(Avatar avatar, AvatarRenderState state, float partialTick) {
        boolean holds = !avatar.isPassenger() && (!avatar.isVisuallySwimming() || Lying.is(avatar))
                && !avatar.isFallFlying() && !avatar.isSleeping();
        state.setData(POSE, holds && avatar.getMainHandItem().getItem() instanceof GunItem gun
                ? ALL.computeIfAbsent(avatar, e -> new GunStance()).at(gun.kind(), avatar, GunItem.rounds(avatar.getMainHandItem()) == 0, avatar.tickCount + partialTick) : null);
    }

    @Nullable
    static Pose of(AvatarRenderState state) {
        return state.getData(POSE);
    }

    private Pose at(GunKind kind, Avatar avatar, boolean empty, float now) {
        float passed = Math.clamp(now - seenAt, 0, 20);
        seenAt = now;
        int length = GunHandling.reloadOf(avatar);
        reloadAt = length == 0 ? -1 : reloadAt < 0 ? now : reloadAt;
        float reload = length == 0 ? -1 : Math.clamp((now - reloadAt) / length, 0, 1);
        if (reload >= 0) {
            reloaded = reload;
            busyAt = now;
        }
        float tube = !kind.locksOn() || !empty ? -1 : reload >= 0 ? reload : reloaded > 0.9f && now - busyAt < NEWS ? 1 : -1;
        boolean up = avatar.isUsingItem() || now - shotAt < ALERT || reload >= 0 || (avatar instanceof Player player && (JammerSound.isOn(player) || GunItem.shines(player) != null));
        raised = Math.clamp(raised + (up ? passed / RISES : -passed / SINKS), 0, 1);
        if (now - shotAt < 1) {
            raised = 1; // nobody fires at their own feet
        }
        float since = Math.max(0, now - shotAt);
        return new Pose(kind, Mth.smoothstep(raised), since < 8 ? (float) Math.exp(-since / 1.4) : 0, reload, avatar.isSprinting() ? 1 : 0, tube);
    }

    public static void pose(PlayerModel model, AvatarRenderState state) {
        @Nullable Pose pose = state.getData(POSE);
        if (pose == null) {
            return;
        }
        // Worked out for somebody upright, and then laid down with them. For the right hand: for the left one everything is mirrored
        int hand = state.mainArm == HumanoidArm.RIGHT ? 1 : -1;
        ModelPart back = hand == 1 ? model.rightArm : model.leftArm;
        ModelPart front = hand == 1 ? model.leftArm : model.rightArm;
        float flat = CrawlPose.flat(state);
        float up = Math.max(pose.raised, flat); // there is no room to hold it low
        float look = flat > 0 ? state.xRot * Mth.DEG_TO_RAD : model.head.xRot;
        float turned = flat > 0 ? state.yRot * Mth.DEG_TO_RAD : model.head.yRot;
        float breath = Mth.sin(state.ageInTicks * 0.07f) * 0.015f;
        float step = Mth.cos(state.walkAnimationPos * 0.6662f) * Math.min(1, state.walkAnimationSpeed) * (1 - up);
        float pitch = Mth.lerp(up, 0.72f + 0.25f * look - 0.12f * pose.run, look);
        float yaw = Mth.lerp(up, 0.35f * hand * turned - 0.42f - 0.12f * pose.run, hand * turned - 0.06f);
        float busy = pose.reload < 0 ? 0 : Mth.smoothstep(Math.clamp(Math.min(pose.reload / 0.12f, (1 - pose.reload) / 0.12f), 0, 1));
        pitch += breath + 0.07f * step - 0.10f * pose.kick - 0.16f * busy;
        yaw += 0.10f * step;

        // Model space: x to the left, y down, z back
        Vector3f way = new Vector3f(Mth.sin(-yaw) * Mth.cos(pitch), Mth.sin(pitch), -Mth.cos(yaw) * Mth.cos(pitch));
        // Crawling, the gun goes along in one hand and the other arm pulls. Aiming or reloading takes both
        float crawls = CrawlPose.moving(state) * (1 - pose.raised) * (1 - busy);
        PartPose pulling = front.storePose();
        aim(back, way, hand);
        // From one shoulder along the arm and the gun to where the other hand should be
        Vector3f grip = new Vector3f(way).mul(ARM).add(-2 * SHOULDER, 0, 0);
        Vector3f reach = new Vector3f(way).mul(HANDGUARD).add(grip);
        if (busy > 0 && pose.kind.locksOn()) {
            // Over the shoulder for a new tube, and forward with it
            reach.lerp(CrawlPose.raise(BACK, flat), Mth.smoothstep(Math.clamp(Math.min(pose.reload / 0.26f, (0.60f - pose.reload) / 0.18f), 0, 1)));
        } else if (busy > 0) {
            Vector3f magazine = new Vector3f(way).mul(MAGAZINE).add(grip).add(0, 3, 0);
            float from = (float) ReloadStep.OUT.share(pose.kind);
            float to = (float) ReloadStep.IN.share(pose.kind);
            float down = Mth.smoothstep(Math.clamp(Math.min((pose.reload - from + 0.02f) / 0.10f, (to - pose.reload) / 0.12f), 0, 1));
            reach.lerp(magazine, busy).lerp(CrawlPose.raise(BELT, flat), down);
        }
        aim(front, reach.normalize(), hand);
        CrawlPose.lay(back, flat);
        CrawlPose.lay(front, flat);
        CrawlPose.back(front, pulling, crawls);
        CrawlPose.settle(back, flat * (1 - crawls));
        CrawlPose.settle(front, flat * (1 - crawls));
        model.head.zRot += 0.10f * up * hand * (1 - busy); // the cheek on the stock
    }

    /** Turns an arm, which hangs down by itself, to point along a direction. */
    private static void aim(ModelPart arm, Vector3f way, int hand) {
        arm.xRot = -(float) Math.acos(Math.clamp(way.y, -1f, 1f));
        arm.yRot = (float) Math.atan2(-way.x * hand, -way.z);
        arm.zRot = 0;
    }
}
