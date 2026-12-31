package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.ArmsSpec;
import com.conasg.modernwarfare.core.vehicle.ShellKind;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.CruiseMissileRenderer;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleArms;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.server.packs.resources.ResourceManager;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/** An aircraft's gun, rocket pods, missiles and bombs, as they point now and with what is left. */
final class ArmsMeshes {

    /** How far the barrel slides back, and for how many ticks. */
    private static final float KICK = 0.05f;
    private static final float DOOR_KICK = 0.015f;
    private static final float KICK_TICKS = 1.6f;

    /** What one frame needs to know. */
    static final class Pose {
        private double turn;
        private double raise;
        private double podRaise;
        private float kicked;
        private int rockets;
        private double[] doorTurns = new double[0];
        private double[] doorRaises = new double[0];
        private float[] doorKicks = new float[0];
        private final Map<ShellKind, Integer> hung = new EnumMap<>(ShellKind.class);

        void take(VehicleArms arms, float partialTick) {
            turn = arms.turn(partialTick);
            raise = arms.raise(partialTick);
            podRaise = arms.podRaise(partialTick);
            kicked = Math.max(0, 1 - (arms.sinceShot() + partialTick) / KICK_TICKS);
            rockets = arms.store().rounds(ShellKind.ROCKET);
            int doors = arms.spec().doors().size();
            doorTurns = new double[doors];
            doorRaises = new double[doors];
            doorKicks = new float[doors];
            for (int i = 0; i < doors; i++) {
                doorTurns[i] = arms.doorTurn(i, partialTick);
                doorRaises[i] = arms.doorRaise(i, partialTick);
                doorKicks[i] = Math.max(0, 1 - (arms.doorSinceShot(i) + partialTick) / KICK_TICKS);
            }
            for (ShellKind kind : arms.spec().rails().keySet()) {
                hung.put(kind, arms.store().rounds(kind));
            }
        }
    }

    /**
     * Something that hangs in the open.
     *
     * @param backwards whether it was modelled with its nose the other way
     * @param tail      fins that are folded until it flies, or null
     */
    private record Store(ObjEntityMesh mesh, RenderType paint, boolean backwards, @Nullable ObjEntityMesh tail) {
    }

    private final ArmsSpec spec;
    private final Paintwork paint;
    /** Null without a gun. */
    @Nullable
    private final ObjEntityMesh mount;
    @Nullable
    private final ObjEntityMesh gun;
    /** The gun at each door, or null. */
    @Nullable
    private final ObjEntityMesh doorGun;
    /** Null without rocket pods. */
    @Nullable
    private final ObjEntityMesh pod;
    @Nullable
    private final ObjEntityMesh rocket;
    private final Map<ShellKind, Store> stores = new EnumMap<>(ShellKind.class);

    ArmsMeshes(ResourceManager resources, String vehicle, ArmsSpec spec, Paintwork paint) {
        this.spec = spec;
        this.paint = paint;
        mount = spec.gun().filter(g -> !g.isFixed()).map(g -> VehicleMeshes.load(resources, vehicle + "_gun_mount")).orElse(null);
        gun = spec.gun().filter(g -> !g.isFixed()).map(g -> VehicleMeshes.load(resources, vehicle + "_gun")).orElse(null);
        doorGun = spec.doors().isEmpty() ? null : VehicleMeshes.load(resources, vehicle + "_door_gun");
        pod = spec.pods().map(p -> VehicleMeshes.load(resources, vehicle + "_pod")).orElse(null);
        rocket = spec.pods().map(p -> VehicleMeshes.load(resources, vehicle + "_pod_rocket")).orElse(null);
        for (ShellKind kind : spec.rails().keySet()) {
            stores.put(kind, switch (kind) {
                case SEEKER -> new Store(VehicleMeshes.load(resources, "sam_interceptor"), paint("sam_interceptor"), true, null);
                case HARM -> new Store(VehicleMeshes.load(resources, "radar_missile"), paint("gripen"), false, null);
                case CRUISE -> new Store(VehicleMeshes.load(resources, "storm_shadow"), paint("storm_shadow"), true,
                        VehicleMeshes.load(resources, "storm_shadow_tail"));
                case GUIDED_BOMB -> new Store(VehicleMeshes.load(resources, "guided_bomb"), paint("tb2"), false, null);
                case BOMB -> new Store(VehicleMeshes.load(resources, "gravity_bomb"), paint("gripen"), false, null);
                default -> new Store(VehicleMeshes.load(resources, "hunter_missile"), paint("apache"), false, null);
            });
        }
    }

    private static RenderType paint(String texture) {
        return RenderTypes.entityCutoutCull(ModernWarfare.id("textures/entity/" + texture + ".png"));
    }

    void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose) {
        spec.gun().filter(g -> !g.isFixed()).ifPresent(built -> submitGun(poseStack, collector, light, pose, built));
        for (int i = 0; doorGun != null && i < spec.doors().size(); i++) {
            ArmsSpec.DoorGun door = spec.doors().get(i);
            boolean known = i < pose.doorTurns.length;
            at(poseStack, door.gun().pivot());
            poseStack.rotate(Axis.YP.rotationDegrees((float) (door.facing() + (known ? pose.doorTurns[i] : 0))));
            poseStack.rotate(Axis.XP.rotationDegrees((float) -(known ? pose.doorRaises[i] : 0)));
            poseStack.translate(0, 0, known ? -DOOR_KICK * pose.doorKicks[i] : 0);
            doorGun.submit(poseStack, collector, paint.coat(), light);
            poseStack.popPose();
        }
        spec.pods().ifPresent(built -> submitPods(poseStack, collector, light, pose, built));
        spec.rails().forEach((kind, rails) -> {
            Store store = Objects.requireNonNull(stores.get(kind));
            for (int i = 0; i < Math.min(pose.hung.getOrDefault(kind, 0), rails.places().size()); i++) {
                at(poseStack, rails.places().get(i));
                if (store.backwards) {
                    poseStack.rotate(Axis.YP.rotationDegrees(180));
                }
                store.mesh.submit(poseStack, collector, store.paint, light);
                if (store.tail != null) {
                    poseStack.scale(CruiseMissileRenderer.FOLDED_TAIL, CruiseMissileRenderer.FOLDED_TAIL, 1);
                    store.tail.submit(poseStack, collector, store.paint, light);
                }
                poseStack.popPose();
            }
        });
    }

    private void submitGun(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, ArmsSpec.Gun built) {
        at(poseStack, built.pivot());
        poseStack.rotate(Axis.YP.rotationDegrees((float) pose.turn));
        Objects.requireNonNull(mount).submit(poseStack, collector, paint.coat(), light);
        poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.raise));
        poseStack.translate(0, 0, -KICK * pose.kicked);
        Objects.requireNonNull(gun).submit(poseStack, collector, paint.coat(), light);
        poseStack.popPose();
    }

    private void submitPods(PoseStack poseStack, SubmitNodeCollector collector, int light, Pose pose, ArmsSpec.Pods built) {
        int pods = built.pivots().size();
        for (int i = 0; i < pods; i++) {
            at(poseStack, built.pivots().get(i));
            poseStack.rotate(Axis.XP.rotationDegrees((float) -pose.podRaise));
            Objects.requireNonNull(pod).submit(poseStack, collector, paint.coat(), light);
            int left = (pose.rockets + (pods - i) % pods) / pods;
            for (int tube = 0; tube < Math.min(left, TUBES.length); tube++) {
                poseStack.pushPose();
                poseStack.translate(TUBES[tube][0], TUBES[tube][1], built.length());
                Objects.requireNonNull(rocket).submit(poseStack, collector, paint.coat(), light);
                poseStack.popPose();
            }
            poseStack.popPose();
        }
    }

    private static void at(PoseStack poseStack, Vec3 place) {
        poseStack.pushPose();
        poseStack.translate(place.x(), place.y(), place.z());
    }

    /** The nineteen tubes of a pod: one, six round it, and twelve round those. Must match {@code build_apache.py}. */
    private static final float[][] TUBES = tubes();

    private static float[][] tubes() {
        float[][] out = new float[19][2];
        int n = 1;
        for (int ring = 1; ring <= 2; ring++) {
            for (int i = 0; i < 6 * ring; i++) {
                double a = Math.PI * 2 * i / (6 * ring);
                out[n++] = new float[] {(float) (Math.sin(a) * ring * 0.078), (float) (Math.cos(a) * ring * 0.078)};
            }
        }
        return out;
    }
}
