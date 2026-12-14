package com.conasg.acoustics.mc.client;

import com.conasg.acoustics.mc.network.AcousticDebugPayload;
import com.conasg.acoustics.mc.network.AcousticImpulsePayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;

/** Client-side Fabric 26.3 entrypoint for Acoustics. */
public final class AcousticsClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(AcousticImpulsePayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> AcousticPropagationManager.handleImpulse(payload)));

        ClientPlayNetworking.registerGlobalReceiver(AcousticDebugPayload.TYPE, (payload, ctx) ->
                ctx.client().execute(() -> AcousticPropagationManager.handleDebugAction(payload.action())));

        ClientTickEvents.END_CLIENT_TICK.register(AcousticPropagationManager::tick);

        ClientPlayConnectionEvents.DISCONNECT.register((handler, mc) ->
                mc.execute(AcousticPropagationManager::clear));

        LevelRenderEvents.COLLECT_SUBMITS.register(AcousticsDebugRenderer::submit);
    }
}
