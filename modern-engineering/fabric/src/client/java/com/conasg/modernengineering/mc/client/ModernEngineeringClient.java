package com.conasg.modernengineering.mc.client;

import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.client.display.WallDisplayRenderer;
import com.conasg.modernengineering.mc.client.model.ObjModelLoadingPlugin;
import com.conasg.modernengineering.mc.network.CableRemovePayload;
import com.conasg.modernengineering.mc.network.CableSyncPayload;
import com.conasg.modernengineering.mc.network.CableUpsertPayload;
import com.conasg.modernengineering.mc.network.OpenBlastDoorKeypadPayload;
import com.conasg.modernengineering.mc.network.OpenConfiguratorPayload;
import com.conasg.modernengineering.mc.network.OpenFocusMonitorPayload;
import com.conasg.modernengineering.mc.network.OpenTransceiverPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

/** Client entrypoint for Modern Engineering on Fabric 26.3. */
public final class ModernEngineeringClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ObjModelLoadingPlugin.register(ModernEngineering.MOD_ID);
        ModernEngineeringRenderTypes.register();
        BlockEntityRenderers.register(ModernEngineeringRegistries.FLEX_MONITOR_BE,
                ctx -> new WallDisplayRenderer<>(ctx, EngineeringMonitorApps.CACHE));
        BlockEntityRenderers.register(ModernEngineeringRegistries.COAL_GENERATOR_BE, GeneratorBlockRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.DIESEL_GENERATOR_BE, GeneratorBlockRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.FUEL_REFINERY_BE, IndustrialMachineRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.CRUSHER_BE, IndustrialMachineRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.MIXER_BE, IndustrialMachineRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.SMELTER_BE, IndustrialMachineRenderer::new);
        BlockEntityRenderers.register(ModernEngineeringRegistries.GAS_CENTRIFUGE_BE, IndustrialMachineRenderer::new);
        MenuScreens.register(ModernEngineeringRegistries.GENERATOR_MENU, GeneratorScreen::new);
        MenuScreens.register(ModernEngineeringRegistries.INDUSTRIAL_MACHINE_MENU, IndustrialMachineScreen::new);

        ClientPlayNetworking.registerGlobalReceiver(CableSyncPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    long tick = ctx.client().level != null ? ctx.client().level.getGameTime() : 0L;
                    ClientCableStore.replaceAll(payload.cables(), tick);
                }));

        ClientPlayNetworking.registerGlobalReceiver(CableUpsertPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    long tick = ctx.client().level != null ? ctx.client().level.getGameTime() : 0L;
                    ClientCableStore.upsert(payload.cable(), tick);
                }));

        ClientPlayNetworking.registerGlobalReceiver(CableRemovePayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientCableStore.remove(payload.cableId())));

        ClientPlayNetworking.registerGlobalReceiver(OpenTransceiverPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    Minecraft mc = ctx.client();
                    if (mc.gui.screen() instanceof WirelessTransceiverScreen open) {
                        open.refresh(payload);
                    } else {
                        mc.gui.setScreen(new WirelessTransceiverScreen(payload));
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(OpenFocusMonitorPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ctx.client().gui.setScreen(new EngineeringMonitorFocusScreen(payload.masterPos()))));

        ClientPlayNetworking.registerGlobalReceiver(OpenConfiguratorPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> {
                    Minecraft mc = ctx.client();
                    if (mc.gui.screen() instanceof NetworkConfiguratorScreen open) {
                        open.refresh(payload);
                    } else {
                        mc.gui.setScreen(new NetworkConfiguratorScreen(payload));
                    }
                }));

        ClientPlayNetworking.registerGlobalReceiver(OpenBlastDoorKeypadPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ctx.client().gui.setScreen(new BlastDoorKeypadScreen(payload))));

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) ->
                mc.execute(() -> {
                    ClientCableStore.clear();
                    CableWorldRenderer.clearPreview();
                    EngineeringMonitorApps.CACHE.clearAll();
                    com.conasg.modernengineering.mc.client.display.TacticalChromeCache.clearAll();
                    GeneratorBlockRenderer.clearAll();
                    IndustrialMachineRenderer.clearAll();
                }));

        LevelRenderEvents.COLLECT_SUBMITS.register(CableWorldRenderer::submit);
    }
}
