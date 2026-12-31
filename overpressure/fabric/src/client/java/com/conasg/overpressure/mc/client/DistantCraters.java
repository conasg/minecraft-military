package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.network.ChangedLandPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Hands land that explosions have changed to the mod Voxy, which otherwise keeps drawing it as this game last saw it. The
 * server only sends such land to games that ask for it, and without Voxy this one does not.
 */
final class DistantCraters {

    private DistantCraters() {}

    static void register() {
        if (!FabricLoader.getInstance().isModLoaded("voxy")) {
            return;
        }
        Voxy voxy;
        try {
            voxy = new Voxy();
        } catch (ReflectiveOperationException | LinkageError e) {
            Overpressure.LOGGER.warn("This version of Voxy is unknown. Craters will not show in its land.", e);
            return;
        }
        ClientPlayNetworking.registerGlobalReceiver(ChangedLandPayload.TYPE, (payload, context) -> context.client().execute(() -> {
            ClientLevel level = Minecraft.getInstance().level;
            if (level != null && level.dimension() == payload.dimension()) {
                List<ChangedLandPayload.Section> land = payload.read(level.palettedContainerFactory());
                // Voxy may have to look on the disk first
                Util.ioPool().execute(() -> voxy.show(level, payload, land));
            }
        }));
    }

    /** What is used of Voxy, looked up by name so that this mod runs without it. */
    private static final class Voxy {

        private final Method world;
        private final Method engine;
        private final Method section;
        private final Method blocks;
        private final Method release;
        private final Method take;
        private boolean failed;

        private Voxy() throws ReflectiveOperationException {
            Class<?> identifier = find("commonImpl.WorldIdentifier");
            Class<?> engineClass = find("common.world.WorldEngine");
            Class<?> sectionClass = find("common.world.WorldSection");
            world = identifier.getMethod("of", Level.class);
            engine = identifier.getMethod("getNullable");
            section = engineClass.getMethod("acquire", int.class, int.class, int.class, int.class);
            blocks = sectionClass.getMethod("getNonEmptyBlockCount");
            release = sectionClass.getMethod("release");
            take = find("common.world.service.VoxelIngestService").getMethod("rawIngest", identifier, LevelChunkSection.class,
                    int.class, int.class, int.class, DataLayer.class, DataLayer.class);
        }

        /** Does not start the class: Voxy's need a window, which is not there yet. */
        private static Class<?> find(String name) throws ClassNotFoundException {
            return Class.forName("me.cortex.voxy." + name, false, DistantCraters.class.getClassLoader());
        }

        private synchronized void show(Level level, ChangedLandPayload where, List<ChangedLandPayload.Section> land) {
            if (failed) {
                return;
            }
            try {
                Object here = world.invoke(null, level);
                Object known = here == null ? null : engine.invoke(here);
                if (known == null || !knows(known, where)) {
                    return;
                }
                for (ChangedLandPayload.Section one : land) {
                    take.invoke(null, here, one.blocks(), where.chunkX(), one.y(), where.chunkZ(), one.blockLight(), one.skyLight());
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                failed = true;
                Overpressure.LOGGER.warn("Could not hand changed land to Voxy. Craters will not show in its land.", e);
            }
        }

        /** Where Voxy has no land yet, a crater would hang in the air alone. Its own pieces are 32 blocks wide. */
        private boolean knows(Object engineHere, ChangedLandPayload where) throws ReflectiveOperationException {
            for (int y = where.lowest() >> 1; y <= (where.lowest() + where.count() - 1) >> 1; y++) {
                Object piece = section.invoke(engineHere, 0, where.chunkX() >> 1, y, where.chunkZ() >> 1);
                if (piece != null) {
                    try {
                        if ((int) blocks.invoke(piece) > 0) {
                            return true;
                        }
                    } finally {
                        release.invoke(piece);
                    }
                }
            }
            return false;
        }
    }
}
