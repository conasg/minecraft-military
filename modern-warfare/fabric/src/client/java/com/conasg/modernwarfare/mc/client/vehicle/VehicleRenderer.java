package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.math.Quat;
import com.conasg.modernwarfare.core.math.Vec3;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.CargoSpec;
import com.conasg.modernwarfare.core.vehicle.PartSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.core.vehicle.WheelSpec;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.ObjEntityMesh;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.BlockModelResolver;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.Map;

/** Draws a vehicle from the meshes made by {@code blender/build_utility_truck.py}. */
public final class VehicleRenderer extends EntityRenderer<VehicleEntity, VehicleRenderer.State> {

    /** How a seated player is tipped by their vehicle. */
    public static final RenderStateDataKey<Quaternionf> SEAT_TILT =
            RenderStateDataKey.create(() -> "modern_warfare:seat_tilt");

    private static final RenderType BODY = RenderTypes.entityCutoutCull(texture("utility_truck"));
    private static final RenderType WRECK = RenderTypes.entityCutoutCull(texture("utility_truck_wreck"));
    /** Whole, cracked, broken. */
    private static final RenderType[] GLASS = {
            RenderTypes.entityTranslucentCull(texture("utility_truck_glass")),
            RenderTypes.entityTranslucentCull(texture("utility_truck_glass_cracked")),
            RenderTypes.entityTranslucentCull(texture("utility_truck_glass_broken"))};
    private static final BlockDisplayContext CARGO = BlockDisplayContext.create();
    /** From the model script. */
    private static final Vec3 STEERING_HUB = new Vec3(0.5, 1.46, 0.56);
    private static final float STEERING_TILT = 32.0f;
    private static final float STEERING_LOCK = 2.6f;

    private final ObjEntityMesh body;
    private final Map<String, ObjEntityMesh> windows = new HashMap<>();
    private final ObjEntityMesh wheel;
    private final ObjEntityMesh rim;
    private final ObjEntityMesh wreck;
    private final ObjEntityMesh steering;
    private final ObjEntityMesh bench;
    private final BlockModelResolver blocks;

    public VehicleRenderer(EntityRendererProvider.Context context) {
        super(context);
        ResourceManager resources = context.getResourceManager();
        body = mesh(resources, "utility_truck");
        for (PartSpec part : Vehicles.UTILITY_TRUCK.parts()) {
            if (part.kind() == PartSpec.Kind.WINDOW) {
                windows.put(part.id(), mesh(resources, "utility_truck_" + part.id()));
            }
        }
        rim = mesh(resources, "utility_truck_rim");
        wreck = mesh(resources, "utility_truck_wreck");
        wheel = mesh(resources, "utility_truck_wheel");
        steering = mesh(resources, "utility_truck_steering");
        bench = mesh(resources, "utility_truck_bench");
        blocks = context.getBlockModelResolver();
        shadowRadius = 1.6f;
    }

    private static net.minecraft.resources.Identifier texture(String name) {
        return ModernWarfare.id("textures/entity/" + name + ".png");
    }

    private static ObjEntityMesh mesh(ResourceManager resources, String name) {
        return ObjEntityMesh.load(resources, ModernWarfare.id("models/entity/" + name + ".obj"));
    }

    /** The part of a vehicle's rotation that is not its heading, for things that already face the right way. */
    public static Quaternionf tilt(VehicleState state) {
        return joml(state.rotation().times(VehicleState.facing(state.yawDegrees()).inverse()));
    }

    private static Quaternionf joml(Quat q) {
        return new Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w());
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(VehicleEntity vehicle, State state, float partialTick) {
        super.extractRenderState(vehicle, state, partialTick);
        VehicleState now = vehicle.state(partialTick);
        state.spec = vehicle.spec();
        state.rotation = joml(now.rotation());
        state.steer = (float) now.steer();
        state.turned = (float) (now.steer() * state.spec.steering().angle());
        state.rolled = vehicle.rolled(partialTick);
        state.wreck = vehicle.damage().isWreck();
        state.flat = vehicle.damage().flatWheels();
        state.glass = new int[state.spec.parts().size()];
        for (int i = 0; i < state.glass.length; i++) {
            state.glass[i] = vehicle.damage().isBroken(i) ? 2 : vehicle.damage().part(i) < 1 ? 1 : 0;
        }
        state.cargo = new BlockModelRenderState[state.spec.cargo().size()];
        for (int i = 0; i < state.cargo.length; i++) {
            BlockState block = vehicle.cargo(i);
            if (!block.isAir()) {
                state.cargo[i] = new BlockModelRenderState();
                blocks.update(state.cargo[i], block, CARGO);
            }
        }
        state.pressed = new float[state.spec.wheels().size()];
        for (int i = 0; i < state.pressed.length; i++) {
            state.pressed[i] = (float) vehicle.wheelPressed(i, partialTick);
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        poseStack.pushPose();
        poseStack.rotate(state.rotation);
        if (state.wreck) {
            wreck.submit(poseStack, collector, WRECK, state.lightCoords);
            poseStack.popPose();
            super.submit(state, poseStack, collector, camera);
            return;
        }
        body.submit(poseStack, collector, BODY, state.lightCoords);

        for (int i = 0; i < state.pressed.length; i++) {
            WheelSpec spec = state.spec.wheels().get(i);
            Vec3 hub = spec.hub();
            poseStack.pushPose();
            poseStack.translate(hub.x(), hub.y() + state.pressed[i], hub.z());
            poseStack.rotate(Axis.YP.rotation(state.turned * (float) spec.steering()));
            double radius = (state.flat & 1 << i) != 0 ? spec.radius() - VehicleBody.TYRE : spec.radius();
            float spin = (float) (state.rolled / radius % (Math.PI * 2));
            if (hub.x() < 0) {
                poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
                spin = -spin;
            }
            poseStack.rotate(Axis.XP.rotation(spin));
            ((state.flat & 1 << i) != 0 ? rim : wheel).submit(poseStack, collector, BODY, state.lightCoords);
            poseStack.popPose();
        }

        poseStack.pushPose();
        poseStack.translate(STEERING_HUB.x(), STEERING_HUB.y(), STEERING_HUB.z());
        poseStack.rotate(Axis.XP.rotationDegrees(STEERING_TILT));
        poseStack.rotate(Axis.ZP.rotation(-state.steer * STEERING_LOCK));
        steering.submit(poseStack, collector, BODY, state.lightCoords);
        poseStack.popPose();

        for (int i = 0; i < state.cargo.length; i++) {
            submitCargo(state, i, poseStack, collector);
        }

        for (int i = 0; i < state.glass.length; i++) {
            PartSpec part = state.spec.parts().get(i);
            if (part.kind() == PartSpec.Kind.WINDOW) {
                windows.get(part.id()).submit(poseStack, collector, GLASS[state.glass[i]], state.lightCoords);
            }
        }
        poseStack.popPose();
        super.submit(state, poseStack, collector, camera);
    }

    /** The chest at a cargo place, or the bench that folds away to make room for it. */
    private void submitCargo(State state, int place, PoseStack poseStack, SubmitNodeCollector collector) {
        CargoSpec spec = state.spec.cargo().get(place);
        poseStack.pushPose();
        if (state.cargo[place] != null) {
            Box box = spec.box();
            float size = (float) (box.maxX() - box.minX());
            poseStack.translate(box.minX(), box.minY(), box.minZ());
            poseStack.scale(size, size, size);
            state.cargo[place].submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        } else {
            Vec3 hips = state.spec.seats().get(spec.seat()).hips();
            poseStack.translate(0, 0, hips.z());
            if (hips.x() < 0) {
                poseStack.rotate(Axis.YP.rotationDegrees(180.0f));
            }
            bench.submit(poseStack, collector, BODY, state.lightCoords);
        }
        poseStack.popPose();
    }

    /** What one frame needs to know. */
    public static final class State extends EntityRenderState {
        private VehicleSpec spec;
        private Quaternionf rotation = new Quaternionf();
        private float steer;
        private float turned;
        private double rolled;
        private float[] pressed = new float[0];
        private int[] glass = new int[0];
        private BlockModelRenderState[] cargo = new BlockModelRenderState[0];
        private int flat;
        private boolean wreck;
    }
}
