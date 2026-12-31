package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.sensing.GroundLight;
import com.conasg.modernwarfare.core.vehicle.Beacon;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlock;
import com.conasg.modernwarfare.mc.airfield.RunwayLightBlockEntity;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.Set;

/**
 * The glow of small lamps that are meant to be seen from far away: along a runway, and on the wings and tail of an aircraft. A
 * point of light does not shrink to nothing with distance, so theirs shrinks more slowly than things do.
 */
final class AirfieldLights {

    /** How high a runway light's glass is, as in {@code build_runway_light.py}. */
    static final double LAMP = 0.27;
    private static final double SEEN_FROM = 500;
    private static final double FLASH = 0.09;

    private record Glow(Vec3 at, int colour, float strength) {
    }

    /** Runway lights whose glow is in the picture being made. The others shine as seen from afar, also while their land is loading. */
    private static final Set<BlockPos> DRAWN = new HashSet<>();

    private AirfieldLights() {
    }

    /** Empties the list, for the next picture. */
    static Set<BlockPos> takeDrawn() {
        Set<BlockPos> drawn = Set.copyOf(DRAWN);
        DRAWN.clear();
        return drawn;
    }

    private static void draw(SubmitNodeCollector collector, Glow g, Vec3 camera, float sunlight) {
        BallisticReentryRenderer.ensureTexturesRegistered();
        float far = (float) g.at.distanceTo(camera);
        // A little toward the viewer, or half of it would be inside whatever the lamp stands on
        Vec3 at = g.at.add(camera.subtract(g.at).normalize().scale(Math.min(0.25, far * 0.2)));
        float r = (g.colour >> 16 & 0xFF) / 255f;
        float green = (g.colour >> 8 & 0xFF) / 255f;
        float b = (g.colour & 0xFF) / 255f;
        float shows = g.strength * (1 - 0.55f * sunlight);
        float size = 0.10f + 0.0042f * far;
        collector.submitCustomGeometry(new PoseStack(), RenderTypes.entityTranslucentEmissive(BallisticReentryRenderer.REENTRY_GLOW_TEX), (entry, vc) -> {
            BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, at, size * 3.2f, r, green, b, 0.34f * shows);
            BallisticReentryRenderer.drawSoftHalo(vc, entry, entry.pose(), camera, at, size, 0.5f + 0.5f * r, 0.5f + 0.5f * green, 0.5f + 0.5f * b, 0.95f * shows);
        });
    }

    /** Flashes at the same moment from near and far. */
    static boolean isOn(Beacon lamp, int vehicle, double ticks) {
        double every = lamp.every();
        double clock = every == 0 ? 0 : (ticks / 20.0 + vehicle * 0.37) % every;
        return clock < FLASH || (lamp.twice() && clock > 2 * FLASH && clock < 3 * FLASH);
    }

    /** Those of every aircraft with its lights on. */
    static void submit(LevelRenderContext ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return;
        }
        Vec3 camera = mc.gameRenderer.mainCamera().position();
        float partialTick = mc.getDeltaTracker().getGameTimeDeltaPartialTick(true);
        float sunlight = AirframeEffectsRenderer.sunlight(mc.level, partialTick);
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof VehicleEntity vehicle) || !vehicle.isLit() || vehicle.spec().fittings().beacons().isEmpty()
                    || !vehicle.position().closerThan(camera, SEEN_FROM)) {
                continue;
            }
            boolean inside = mc.player != null && mc.player.getVehicle() == vehicle && mc.options.getCameraType().isFirstPerson();
            var now = vehicle.state(partialTick);
            for (Beacon lamp : vehicle.spec().fittings().beacons()) {
                boolean on = isOn(lamp, vehicle.getId(), mc.level.getGameTime() + partialTick);
                if (on && !(inside && lamp.every() > 0)) {
                    draw(ctx.submitNodeCollector(), new Glow(Conv.mc(now.toWorld(lamp.at())), lamp.colour(), lamp.every() > 0 ? 1.0f : 0.8f), camera, sunlight);
                }
            }
        }
    }

    /** The glow over one runway light. */
    static final class RunwayLight implements BlockEntityRenderer<RunwayLightBlockEntity, RunwayLight.State> {

        RunwayLight(BlockEntityRendererProvider.Context context) {
        }

        @Override
        public State createRenderState() {
            return new State();
        }

        @Override
        public void extractRenderState(RunwayLightBlockEntity light, State state, float partialTick, Vec3 camera, @Nullable ModelFeatureRenderer.CrumblingOverlay crumbling) {
            BlockEntityRenderState.extractBase(light, state, crumbling);
            var block = light.getBlockState();
            state.lit = block.getValue(RunwayLightBlock.LIT);
            state.colour = block.getValue(RunwayLightBlock.COLOUR).light().colour();
            state.lamp = Vec3.atBottomCenterOf(light.getBlockPos()).add(0, LAMP, 0);
            state.camera = camera;
            state.near = (float) GroundLight.near(state.lamp.distanceTo(camera));
            if (state.lit) {
                DRAWN.add(light.getBlockPos());
            }
            state.sunlight = light.getLevel() instanceof net.minecraft.client.multiplayer.ClientLevel level ? AirframeEffectsRenderer.sunlight(level, partialTick) : 0;
        }

        @Override
        public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
            if (state.lit && state.near > 0) {
                draw(collector, new Glow(state.lamp, state.colour, 0.9f * state.near), state.camera, state.sunlight);
            }
        }

        @Override
        public int getViewDistance() {
            return 400;
        }

        static final class State extends BlockEntityRenderState {
            private boolean lit;
            private int colour;
            private float sunlight;
            /** Farther off, {@link FarFlightsRenderer} draws it. */
            private float near;
            private Vec3 lamp = Vec3.ZERO;
            private Vec3 camera = Vec3.ZERO;
        }
    }
}
