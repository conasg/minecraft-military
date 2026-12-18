package com.conasg.acoustics.mc;

import com.conasg.acoustics.mc.gametest.AcousticsGameTests;
import com.conasg.acoustics.mc.network.AcousticsNetwork;
import net.fabricmc.api.ModInitializer;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Common Fabric 26.3 entrypoint for the standalone {@code acoustics} engine.
 *
 * <p>Strictly opt-in: registers networking payloads, server emission APIs, debug commands, and
 * GameTests without hijacking or altering vanilla Minecraft footsteps, UI, or mob sounds.
 */
public final class Acoustics implements ModInitializer {

    public static final String MOD_ID = "acoustics";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        AcousticsConfig.load();
        AcousticsNetwork.registerPayloads();
        AcousticsCommand.register();
        AcousticsGameTests.register();
        LOGGER.info("Acoustics engine initialized (opt-in long-range propagation & EFX ready)");
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MOD_ID, path);
    }
}
