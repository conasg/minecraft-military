package com.conasg.modernwarfare.mc.client.vehicle;

import com.conasg.modernwarfare.core.vehicle.Blueprint;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.BuildJob.Snag;
import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.vehicle.VehicleBayBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

/** Draws a controller's zone when it matters, and the vehicle taking shape in it. */
public final class VehicleBayRenderer implements BlockEntityRenderer<VehicleBayBlockEntity, VehicleBayRenderer.State> {

    private static final int AMBER = 0xFFFFB428;
    private static final int GREEN = 0xFF50E070;
    private static final int RED = 0xFFFF4030;

    private final Map<String, VehicleMeshes> meshes = new HashMap<>();

    public VehicleBayRenderer(BlockEntityRendererProvider.Context context) {
        for (Blueprint blueprint : Blueprint.ALL) {
            meshes.put(blueprint.vehicle().id(),
                    new VehicleMeshes(Minecraft.getInstance().getResourceManager(), blueprint.vehicle()));
        }
    }

    @Override
    public State createRenderState() {
        return new State();
    }

    @Override
    public void extractRenderState(VehicleBayBlockEntity bay, State state, float partialTick, Vec3 camera,
                                   @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
        BlockEntityRenderState.extractBase(bay, state, crumbling);
        state.zone = bay.zone();
        state.origin = Vec3.atLowerCornerOf(bay.getBlockPos());
        state.spec = bay.job().blueprint().vehicle();
        state.turns = bay.turns();
        state.building = bay.job().isRunning();
        state.height = bay.weldHeight();
        state.shown = state.building || isOfInterest(bay.getBlockPos());
        state.clear = bay.snag().ordinal() >= Snag.MATERIALS.ordinal() || bay.snag() == Snag.NONE;
        if (state.zone != null && bay.getLevel() != null) {
            var middle = state.zone.middle();
            state.lightCoords = LightCoordsUtil.getLightCoords(bay.getLevel(),
                    BlockPos.containing(middle.x(), middle.y() + 1, middle.z()));
        }
    }

    /** Someone is looking at the controller, or using it. */
    private static boolean isOfInterest(BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        return (mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(pos))
                || (mc.gui.screen() instanceof VehicleBayScreen screen && screen.isFor(pos));
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
        BuildZone zone = state.zone;
        if (zone == null || !state.shown) {
            return;
        }
        VehicleBayMarker.outline(poseStack, collector, zone, state.origin, AMBER);
        if (state.building) {
            var middle = zone.middle();
            poseStack.pushPose();
            poseStack.translate(middle.x() - state.origin.x, middle.y() - state.origin.y, middle.z() - state.origin.z);
            poseStack.rotate(Axis.YP.rotationDegrees(-state.turns * 90.0f));
            meshes.get(state.spec.id()).submitUnfinished(poseStack, collector, state.lightCoords, state.spec, state.height);
            poseStack.popPose();
        }
        if (!state.building || !state.clear) {
            submitSpace(poseStack, collector, zone, state.spec, state.turns, state.origin, state.clear);
        }
    }

    /** The room the vehicle needs, and an arrow showing which way it will face. */
    static void submitSpace(PoseStack poseStack, SubmitNodeCollector collector, BuildZone zone, VehicleSpec vehicle,
                            int turns, Vec3 origin, boolean clear) {
        Box b = zone.space(vehicle, turns);
        int colour = clear ? GREEN : RED;
        double low = zone.floor() + 0.06;
        var middle = zone.middle();
        var ahead = BuildZone.facing(turns).rotate(new com.conasg.modernwarfare.core.math.Vec3(0, 0, 1));
        Vec3 side = new Vec3(ahead.z(), 0, -ahead.x());
        Vec3 way = new Vec3(ahead.x(), 0, ahead.z());
        Vec3 heart = new Vec3(middle.x(), low, middle.z());
        Vec3 tip = heart.add(way.scale(1.8));
        collector.submitCustomGeometry(poseStack, RenderTypes.lines(), (pose, lines) -> {
            Vec3[] feet = {new Vec3(b.minX(), low, b.minZ()), new Vec3(b.maxX(), low, b.minZ()),
                    new Vec3(b.maxX(), low, b.maxZ()), new Vec3(b.minX(), low, b.maxZ())};
            Vec3 up = new Vec3(0, b.maxY() - low, 0);
            for (int i = 0; i < 4; i++) {
                VehicleBayMarker.line(pose, lines, feet[i], feet[(i + 1) % 4], origin, colour);
                VehicleBayMarker.line(pose, lines, feet[i].add(up), feet[(i + 1) % 4].add(up), origin, colour);
                VehicleBayMarker.line(pose, lines, feet[i], feet[i].add(up), origin, colour);
            }
            VehicleBayMarker.line(pose, lines, heart.subtract(way.scale(1.8)), tip, origin, colour);
            for (int s = -1; s <= 1; s += 2) {
                VehicleBayMarker.line(pose, lines, tip, tip.subtract(way.scale(0.7)).add(side.scale(0.6 * s)),
                        origin, colour);
            }
        });
    }

    /** The zone is nowhere near the block. */
    @Override
    public boolean shouldRenderOffScreen() {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    /** What one frame needs to know. */
    public static final class State extends BlockEntityRenderState {
        @Nullable
        private BuildZone zone;
        private Vec3 origin = Vec3.ZERO;
        private VehicleSpec spec = Blueprint.ALL.getFirst().vehicle();
        private int turns;
        private boolean building;
        private boolean shown;
        private boolean clear;
        private double height;
    }
}
