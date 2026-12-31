package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.client.cctv.CameraFeeds;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.Set;

/**
 * Tells the mod Entity Culling what it must not leave out. It neither draws nor moves what the player cannot see. But a
 * vehicle behind a hill would hang in the air until it comes into view, and be heard from there, and a camera may see all of
 * it.
 */
public final class HiddenThings {

    private static final Logger LOGGER = LoggerFactory.getLogger(HiddenThings.class);
    private static final Set<String> OURS = Set.of(ModernWarfare.MOD_ID, "modern_engineering", "overpressure");

    @Nullable
    private static EntityCulling culling;

    private HiddenThings() {
    }

    static void register() {
        if (!FabricLoader.getInstance().isModLoaded("entityculling")) {
            return;
        }
        ClientLifecycleEvents.CLIENT_STARTED.register(mc -> {
            try {
                culling = new EntityCulling();
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                LOGGER.warn("This version of Entity Culling is unknown. Vehicles behind something may stand still, and camera screens may miss some blocks.", e);
            }
        });
        ClientTickEvents.START_CLIENT_TICK.register(mc -> {
            if (culling != null) {
                culling.moveAll(CameraFeeds.isWatching());
            }
        });
    }

    /** Draws a camera's picture with every block in it, also those that the player cannot see. */
    public static void drawAll(Runnable drawing) {
        EntityCulling one = culling;
        if (one == null) {
            drawing.run();
        } else {
            one.drawAll(drawing);
        }
    }

    /** What is used of that mod, looked up by name so that this one runs without it. */
    private static final class EntityCulling {

        private final Object config;
        private final Field standStill;
        private final Field blocksToo;
        /** Whether creatures out of sight stand still only because of a camera no more. */
        private boolean lifted;

        @SuppressWarnings("unchecked")
        private EntityCulling() throws ReflectiveOperationException {
            Class<?> base = Class.forName("dev.tr7zw.entityculling.EntityCullingModBase");
            Object mod = base.getField("instance").get(null);
            config = base.getField("config").get(mod);
            standStill = config.getClass().getField("tickCulling");
            blocksToo = config.getClass().getField("skipBlockEntityCulling");
            addOurs(BuiltInRegistries.ENTITY_TYPE, (Set<Object>) base.getField("tickCullWhitelists").get(mod));
            // Many of ours are larger than their block, or draw a whole wall from one corner
            addOurs(BuiltInRegistries.BLOCK_ENTITY_TYPE, (Set<Object>) base.getField("blockEntityWhitelist").get(mod));
        }

        private static <T> void addOurs(Registry<T> all, Set<Object> to) {
            for (T one : all) {
                Identifier id = all.getKey(one);
                if (id != null && OURS.contains(id.getNamespace())) {
                    to.add(one);
                }
            }
        }

        private void moveAll(boolean watching) {
            try {
                if (watching && standStill.getBoolean(config)) {
                    standStill.setBoolean(config, false);
                    lifted = true;
                } else if (!watching && lifted) {
                    standStill.setBoolean(config, true);
                    lifted = false;
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e); // it was found, so it is public
            }
        }

        private void drawAll(Runnable drawing) {
            try {
                boolean before = blocksToo.getBoolean(config);
                blocksToo.setBoolean(config, true);
                try {
                    drawing.run();
                } finally {
                    blocksToo.setBoolean(config, before);
                }
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
