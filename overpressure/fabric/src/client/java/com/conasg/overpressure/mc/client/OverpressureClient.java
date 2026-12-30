package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.network.BlastDetonatePayload;
import com.conasg.overpressure.mc.network.BlastTraumaPayload;
import com.conasg.overpressure.mc.network.FuelMistPayload;
import com.conasg.overpressure.mc.network.GasVolumePayload;
import com.conasg.overpressure.mc.network.RadiationDebugPayload;
import com.conasg.overpressure.mc.network.RadiationStatePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Client-side entrypoint for Overpressure on Fabric 26.3. */
public final class OverpressureClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        BlastPostEffect.register();
        DistantLand.register();
        CloudPictures.register();
        BlastTextures.prewarmNoise();

        ClientPlayNetworking.registerGlobalReceiver(BlastDetonatePayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientBlastManager.spawn(payload)));

        ClientPlayNetworking.registerGlobalReceiver(BlastTraumaPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientTraumaState.applyTraumaPacket(payload)));

        ClientPlayNetworking.registerGlobalReceiver(RadiationStatePayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientRadiationState.updateState(payload)));

        ClientPlayNetworking.registerGlobalReceiver(RadiationDebugPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientRadiationState.updateDebug(payload)));

        ClientPlayNetworking.registerGlobalReceiver(FuelMistPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> FuelMistAudio.handlePayload(payload)));

        ClientPlayNetworking.registerGlobalReceiver(GasVolumePayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> ClientGasVolumeManager.handlePayload(payload)));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            FuelMistAudio.tick(mc);
            if (mc.level != null) {
                BlastTextures.ensureRegistered();
            }
            ClientBlastManager.tick(mc);
            ClientGasVolumeManager.tick();
            if (mc.level != null) {
                ClientRadiationState.tick(mc.level);
            }
        });

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) ->
                mc.execute(() -> {
                    ClientBlastManager.clear();
                    BlastExposureGrid.clear();
            FuelMistAudio.clear();
                    ClientGasVolumeManager.clear();
                    ClientRadiationState.clear();
                    DynamicBlastAudio.clear();
                }));

        LevelRenderEvents.COLLECT_SUBMITS.register(BlastWorldRenderer::submit);
    }
}
