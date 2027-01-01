package com.conasg.modernwarfare.mc;

import com.conasg.modernwarfare.mc.effects.OverpressureEmpIntegration;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.gametest.ModernWarfareGameTests;
import com.conasg.modernwarfare.mc.network.ControlSessions;
import com.conasg.modernwarfare.mc.industrial.IndustrialMachines;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import com.conasg.modernwarfare.mc.registry.IndustrialMaterials;
import com.conasg.modernwarfare.mc.wiring.EngineeringIntegration;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;

/**
 * Fabric 26.3 entrypoint for ModernWarfare: wires registries, config, transfer/energy lookups,
 * custom payloads, commands, and server lifecycle hooks.
 */
public final class ModernWarfare implements ModInitializer {

    public static final String MOD_ID = "modern_warfare";

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        ModernWarfareConfig.load();
        ModernWarfareSounds.register();
        ModernWarfareRegistries.register();
        com.conasg.modernwarfare.mc.flag.Flags.register();
        IndustrialMaterials.register();
        IndustrialMachines.register();
        FlightChunkTickets.register();
        com.conasg.modernwarfare.mc.cctv.FeedSessions.register();
        com.conasg.modernwarfare.mc.cctv.CctvNetwork.register();
        com.conasg.modernwarfare.mc.survey.TerminalSessions.register();
        com.conasg.modernwarfare.mc.strike.StrikeSessions.register();
        ModernWarfareStorage.register();
        ModernWarfareNetwork.register();
        ModernWarfareCommand.register();
        com.conasg.modernwarfare.mc.team.TeamCommand.register();
        com.conasg.modernwarfare.mc.team.TeamManager.registerEvents();
        com.conasg.modernwarfare.mc.emblem.Emblems.register();
        com.conasg.modernwarfare.mc.comms.CommsWorldRegistry.registerEvents();
        com.conasg.modernwarfare.mc.comms.RadioVoiceRouter.register();
        com.conasg.modernwarfare.mc.map.ReconServerManager.registerEvents();
        BallisticFlightManager.registerEvents();
        QuietFlights.register();
        com.conasg.modernwarfare.mc.flight.FarFlights.register();
        com.conasg.modernwarfare.mc.flight.FarSparks.register();
        com.conasg.modernwarfare.mc.flare.Flares.register();
        com.conasg.modernwarfare.mc.effects.TungstenEffects.register();
        com.conasg.modernwarfare.mc.flight.FarLights.register();
        com.conasg.modernwarfare.mc.munition.ChaffDecoyManager.registerEvents();
        DelayedEffects.registerEvents();
        ControlSessions.registerEvents();
        FpvSessions.registerEvents();
        com.conasg.modernwarfare.mc.uniform.Insignia.register();
        EngineeringIntegration.register();
        OverpressureEmpIntegration.register();
        ModernWarfareGameTests.register();
    }
}
