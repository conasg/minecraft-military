package com.conasg.modernwarfare.mc.client;

import com.conasg.modernengineering.mc.client.display.WallDisplayRenderer;
import com.conasg.modernwarfare.mc.BallisticMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.OwaDroneEntity;
import com.conasg.modernwarfare.mc.PanelBlockEntity;
import com.conasg.modernwarfare.mc.client.monitor.MonitorAppRenderer;
import com.conasg.modernwarfare.mc.client.monitor.MonitorFocusScreen;
import com.conasg.modernwarfare.mc.client.monitor.MonitorPresenceTracker;
import com.conasg.modernwarfare.mc.network.FpvEndPayload;
import com.conasg.modernwarfare.mc.network.FpvStartPayload;
import com.conasg.modernwarfare.mc.network.MonitorPresencePayload;
import com.conasg.modernwarfare.mc.network.OpenConsolePayload;
import com.conasg.modernwarfare.mc.network.OpenRadarPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;

/** Client-side entrypoint for ModernWarfare on Fabric 26.3. */
public final class ModernWarfareClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ModernWarfareRenderTypes.register();
        UavPostEffect.register();
        ModernWarfareModelLayers.register();
        FpvController.register();

        registerEntityRenderers();
        registerBlockEntityRenderers();
        registerScreens();
        registerNetworkReceivers();
        registerWorldEvents();
    }

    private static void registerEntityRenderers() {
        EntityRenderers.register(ModernWarfareRegistries.CRUISE_MISSILE, CruiseMissileRenderer::cruise);
        EntityRenderers.register(ModernWarfareRegistries.BALLISTIC_MISSILE,
                ctx -> CruiseMissileRenderer.forVariant(
                        ctx, ModernWarfareModelLayers.BALLISTIC_MISSILE, CruiseMissileRenderer.BALLISTIC_TEXTURE));
        EntityRenderers.register(ModernWarfareRegistries.OWA_DRONE, OwaDroneRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.DRONE, DroneRenderer::new);
        EntityRenderers.register(ModernWarfareRegistries.BOMBLET, ThrownItemRenderer::new);
    }

    private static void registerBlockEntityRenderers() {
        BlockEntityRenderers.register(ModernWarfareRegistries.RADAR_BE,
                ctx -> new RadarBlockRenderer(
                        ctx, ModernWarfareModelLayers.RADAR_SHORT, RadarBlockRenderer.SHORT_TEXTURE, 80.0));
        BlockEntityRenderers.register(ModernWarfareRegistries.RADAR_MEDIUM_BE,
                ctx -> new RadarBlockRenderer(
                        ctx, ModernWarfareModelLayers.RADAR_MEDIUM, RadarBlockRenderer.MEDIUM_TEXTURE, 120.0));
        BlockEntityRenderers.register(ModernWarfareRegistries.PANEL_BE,
                ctx -> new WallDisplayRenderer<>(ctx, MonitorAppRenderer.CACHE));
        BlockEntityRenderers.register(ModernWarfareRegistries.CONSOLE_BE, ConsoleBlockRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.LASER_TURRET_BE, LaserTurretRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.CIWS_BE, CiwsRenderer::new);
        BlockEntityRenderers.register(ModernWarfareRegistries.JAMMER_BE, JammerRenderer::new);
    }

    private static void registerScreens() {
        MenuScreens.register(ModernWarfareRegistries.BATTERY_MENU, BatteryScreen::new);
        MenuScreens.register(ModernWarfareRegistries.LAUNCHER_MENU, LauncherScreen::new);
        MenuScreens.register(ModernWarfareRegistries.ASSEMBLY_BENCH_MENU, AssemblyBenchScreen::new);
    }

    private static void registerNetworkReceivers() {
        ClientPlayNetworking.registerGlobalReceiver(OpenRadarPayload.TYPE, (payload, context) ->
                context.client().execute(() -> {
                    Minecraft mc = context.client();
                    if (mc.level != null && mc.level.getBlockEntity(payload.pos()) instanceof PanelBlockEntity panel) {
                        PanelBlockEntity master = panel.master();
                        mc.gui.setScreen(new MonitorFocusScreen(master != null ? master.getBlockPos() : payload.pos()));
                    } else {
                        mc.gui.setScreen(new RadarScreen(payload.pos()));
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(OpenConsolePayload.TYPE, (payload, context) ->
                context.client().execute(() -> context.client().gui.setScreen(new ConsoleScreen(payload.pos()))));

        ClientPlayNetworking.registerGlobalReceiver(FpvStartPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FpvController.begin(payload.droneId())));

        ClientPlayNetworking.registerGlobalReceiver(FpvEndPayload.TYPE, (payload, context) ->
                context.client().execute(() -> FpvController.end(payload.reasonKey())));

        ClientPlayNetworking.registerGlobalReceiver(MonitorPresencePayload.TYPE, (payload, context) ->
                context.client().execute(() -> MonitorPresenceTracker.update(
                        payload.pos(), payload.nx(), payload.ny(), payload.active(), payload.operatorName())));
    }

    private static void registerWorldEvents() {
        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) ->
                mc.execute(() -> {
                    MonitorAppRenderer.CACHE.clearAll();
                    MonitorPresenceTracker.clear();
                    CiwsTracerRenderer.clear();
                    BallisticReentryRenderer.clear();
                    LaserTurretRenderer.clearSlewCache();
                    ConsoleBlockRenderer.clearAll();
                }));

        ClientEntityEvents.ENTITY_LOAD.register((entity, world) -> {
            Minecraft mc = Minecraft.getInstance();
            if (entity instanceof CruiseMissileEntity missile) {
                mc.getSoundManager().play(new MissileSoundInstance(missile));
                if (missile instanceof BallisticMissileEntity ballistic) {
                    mc.getSoundManager().play(MissileSoundInstance.incoming(ballistic));
                } else if (missile instanceof OwaDroneEntity owa) {
                    mc.getSoundManager().play(MissileSoundInstance.owaDive(owa));
                } else if (!missile.isInterceptor()) {
                    mc.getSoundManager().play(MissileSoundInstance.cruiseDistant(missile));
                }
            } else if (entity instanceof DroneEntity drone) {
                mc.getSoundManager().play(new DroneSoundInstance(drone));
            }
        });

        LevelRenderEvents.COLLECT_SUBMITS.register(ctx -> {
            LaserBeamRenderer.submit(ctx);
            CiwsTracerRenderer.submit(ctx);
            BallisticReentryRenderer.submit(ctx);
            BomberSightRenderer.submit(ctx);
        });
    }
}
