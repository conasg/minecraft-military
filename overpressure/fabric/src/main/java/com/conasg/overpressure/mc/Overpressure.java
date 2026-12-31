package com.conasg.overpressure.mc;

import com.conasg.overpressure.mc.burn.BurningTreeManager;
import com.conasg.overpressure.mc.engine.BlastChunkTickets;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import com.conasg.overpressure.mc.gametest.OverpressureGameTests;
import com.conasg.overpressure.mc.network.OverpressureNetwork;
import com.conasg.overpressure.mc.radiation.OverpressureEffects;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.radiation.OverpressureSounds;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import com.conasg.overpressure.mc.world.LandNews;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class Overpressure implements ModInitializer {

    public static final String MOD_ID = "overpressure";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        OverpressureConfig.load();
        BlastChunkTickets.register();
        OverpressureSounds.register();
        OverpressureEffects.register();
        OverpressureItems.register();
        OverpressureNetwork.registerPayloads();
        RadiationManager.registerHooks();
        LandNews.register();
        OverpressureCommand.register();
        OverpressureGameTests.register();
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            ProfilerFiller profiler = Profiler.get();
            profiler.push("overpressure:engine");
            OverpressureEngine.tickServer(server);
            profiler.popPush("overpressure:radiation");
            RadiationManager.tickServer(server);
            profiler.popPush("overpressure:burning_trees");
            BurningTreeManager.tickServer(server);
            profiler.pop();
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            OverpressureEngine.shutdown();
            RadiationManager.clearSessionState();
            BurningTreeManager.clear();
        });
        LOGGER.info("Overpressure server engine initialized");
    }
}
