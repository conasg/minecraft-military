package com.conasg.modernengineering.mc.client.model;

import com.conasg.modernengineering.mc.ModernEngineering;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperUnbakedModel;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * Loads Blender-exported Wavefront {@code .obj} meshes from {@code assets/modern_engineering/models/**\/*.obj}
 * during resource reload and swaps them in as the {@link UnbakedGeometry} for any matching companion
 * model JSON (which continues to supply {@code parent}, {@code textures}, {@code particle}, and item display transforms).
 */
public final class ObjModelLoadingPlugin implements PreparableModelLoadingPlugin<Map<Identifier, ObjMesh>> {

    private static final Logger LOGGER = LoggerFactory.getLogger(ObjModelLoadingPlugin.class);
    private static final String MODELS_PREFIX = "models/";
    private static final String OBJ_SUFFIX = ".obj";

    private ObjModelLoadingPlugin() {
    }

    public static void register() {
        PreparableModelLoadingPlugin.register(ObjModelLoadingPlugin::loadMeshes, new ObjModelLoadingPlugin());
    }

    private static CompletableFuture<Map<Identifier, ObjMesh>> loadMeshes(
            PreparableReloadListener.SharedState sharedState, Executor executor) {
        return CompletableFuture.supplyAsync(() -> {
            ResourceManager resourceManager = sharedState.resourceManager();
            Map<Identifier, Resource> resources = resourceManager.listResources(
                    "models",
                    id -> id.getNamespace().equals(ModernEngineering.MOD_ID) && id.getPath().endsWith(OBJ_SUFFIX)
            );

            Map<Identifier, ObjMesh> meshes = new HashMap<>(resources.size());
            for (Map.Entry<Identifier, Resource> entry : resources.entrySet()) {
                Identifier resourceId = entry.getKey();
                String path = resourceId.getPath();
                if (!path.startsWith(MODELS_PREFIX) || !path.endsWith(OBJ_SUFFIX)) {
                    continue;
                }
                String modelPath = path.substring(MODELS_PREFIX.length(), path.length() - OBJ_SUFFIX.length());
                Identifier modelId = Identifier.fromNamespaceAndPath(resourceId.getNamespace(), modelPath);

                try (BufferedReader reader = entry.getValue().openAsReader()) {
                    meshes.put(modelId, ObjMesh.parse(reader));
                } catch (IOException e) {
                    LOGGER.error("Failed to load OBJ mesh {}", resourceId, e);
                }
            }
            if (!meshes.isEmpty()) {
                LOGGER.info("Loaded {} Blender OBJ meshes for {}", meshes.size(), ModernEngineering.MOD_ID);
            }
            return Map.copyOf(meshes);
        }, executor);
    }

    @Override
    public void initialize(Map<Identifier, ObjMesh> meshes, ModelLoadingPlugin.Context ctx) {
        if (meshes.isEmpty()) {
            return;
        }
        ctx.modifyModelOnLoad().register((model, context) -> {
            ObjMesh mesh = meshes.get(context.id());
            if (mesh == null) {
                return model;
            }
            ObjUnbakedGeometry objGeometry = new ObjUnbakedGeometry(mesh);
            return new ObjWrappedUnbakedModel(model, objGeometry);
        });
    }

    private static final class ObjWrappedUnbakedModel extends WrapperUnbakedModel {
        private final UnbakedGeometry objGeometry;

        private ObjWrappedUnbakedModel(UnbakedModel wrapped, UnbakedGeometry objGeometry) {
            super(wrapped);
            this.objGeometry = objGeometry;
        }

        @Override
        public UnbakedGeometry geometry() {
            return objGeometry;
        }
    }
}
