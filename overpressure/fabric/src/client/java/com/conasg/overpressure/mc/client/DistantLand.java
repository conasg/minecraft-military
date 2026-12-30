package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.mc.Overpressure;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.RenderPipelines;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Optional;
import java.util.OptionalDouble;

/**
 * Land that the mod Voxy draws beyond the game's own. Voxy keeps how far away it is in a picture of its own, and
 * some shader packs ask it not to share that with the game. Explosions would then shine through its mountains, so
 * this adds it to the depth they look at. It only reads what Voxy has drawn, and does nothing without Voxy or
 * with a version of it that is built differently.
 */
final class DistantLand {

    /** The color of the solid depth holds how many blocks away such land is, or 0 for none. */
    static final GpuFormat DISTANCE = GpuFormat.R32_FLOAT;

    private static final int UNIFORM_BYTES = 144;

    private static final RenderPipeline PIPELINE = RenderPipelines.register(RenderPipeline.builder()
            .withLocation(Overpressure.id("pipeline/distant_land"))
            .withVertexShader("core/screenquad")
            .withFragmentShader(Overpressure.id("post/distant_land"))
            .withBindGroupLayout(BindGroupLayout.builder()
                    .withUniform("FarDepthSampler", UniformType.COMBINED_IMAGE_SAMPLER)
                    .withUniform("FarParams", UniformType.UNIFORM_BUFFER)
                    .build())
            .withCull(false)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
            .withColorTargetState(new ColorTargetState(Optional.empty(), DISTANCE, ColorTargetState.WRITE_ALL))
            // Nearer is greater
            .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
            .build());

    private static final ByteBuffer STAGING = ByteBuffer.allocateDirect(UNIFORM_BYTES).order(ByteOrder.nativeOrder());

    @Nullable
    private static Voxy voxy;
    @Nullable
    private static GpuBuffer uniforms;
    @Nullable
    private static Borrowed texture;
    @Nullable
    private static GpuTextureView view;

    private DistantLand() {}

    static void register() {
        if (!FabricLoader.getInstance().isModLoaded("voxy")) {
            return;
        }
        try {
            voxy = new Voxy();
        } catch (ReflectiveOperationException | LinkageError e) {
            Overpressure.LOGGER.warn("This version of Voxy is unknown. Explosions may show through its land.", e);
        }
    }

    /** Adds Voxy's land to {@code solid}, the depth of everything solid in the player's own view. */
    static void addTo(TextureTarget solid) {
        Voxy source = voxy;
        GpuTextureView color = solid.getColorTextureView();
        GpuTextureView depth = solid.getDepthTextureView();
        if (source == null || color == null || depth == null) {
            return;
        }
        Land land;
        try {
            land = source.look();
        } catch (ReflectiveOperationException | RuntimeException e) {
            voxy = null;
            Overpressure.LOGGER.warn("Could not read Voxy's land. Explosions may show through it.", e);
            return;
        }
        if (land == null) {
            return;
        }
        GpuBuffer params = uniforms;
        if (params == null) {
            params = RenderSystem.getDevice().createBuffer(() -> "Overpressure Distant Land",
                    GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, UNIFORM_BYTES);
            uniforms = params;
        }
        STAGING.clear();
        land.toGame().get(0, STAGING);
        land.toBlocks().get(64, STAGING);
        STAGING.putFloat(128, RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1.0f : 0.0f);

        GpuTextureView far = viewOf(land);
        GpuBuffer filled = params;
        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        encoder.writeToBuffer(filled.slice(), STAGING);
        try (RenderPass pass = encoder.createRenderPass(() -> "Overpressure Distant Land", color, Optional.empty(),
                depth, OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(PIPELINE));
            pass.setUniform("FarDepthSampler", far, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("FarParams", filled.slice());
            pass.draw(3, 1, 0, 0);
        }
    }

    private static GpuTextureView viewOf(Land land) {
        Borrowed old = texture;
        GpuTextureView oldView = view;
        if (old != null && oldView != null && old.glId() == land.id()
                && old.getWidth(0) == land.width() && old.getHeight(0) == land.height()) {
            return oldView;
        }
        if (oldView != null) {
            oldView.close();
        }
        Borrowed fresh = new Borrowed(land);
        GpuTextureView freshView = RenderSystem.getDevice().createTextureView(fresh);
        texture = fresh;
        view = freshView;
        return freshView;
    }

    /**
     * What Voxy last drew.
     *
     * @param toGame turns a place on the screen with Voxy's depth into one with the game's
     * @param toBlocks turns it into blocks from the eye
     */
    private record Land(int id, int width, int height, Matrix4f toGame, Matrix4f toBlocks) {}

    /** Voxy's own picture. It is never closed from here, as that would delete it. */
    private static final class Borrowed extends GlTexture {
        private Borrowed(Land land) {
            super(GpuTexture.USAGE_TEXTURE_BINDING, "Voxy Depth", GpuFormat.D24_UNORM_S8_UINT,
                    land.width(), land.height(), 1, 1, land.id(), null);
        }

        @Override
        public void close() {
            // Belongs to Voxy
        }
    }

    /** The few places in Voxy where this can be found. */
    private static final class Voxy {
        private static final String CORE = "me.cortex.voxy.client.core.";

        private final Method system;
        private final Method viewport;
        private final Field pipeline;
        private final Field buffer;
        private final Method depth;
        private final Field id;
        private final Method width;
        private final Method height;
        private final Field projection;
        private final Field gameProjection;

        private Voxy() throws ReflectiveOperationException {
            Class<?> systemClass = find("VoxyRenderSystem");
            Class<?> viewportClass = find("rendering.Viewport");
            Class<?> textureClass = find("gl.GlTexture");
            system = find("IVoxyRenderSystemHolder").getMethod("getNullable");
            viewport = systemClass.getMethod("getViewport");
            pipeline = systemClass.getDeclaredField("pipeline");
            pipeline.setAccessible(true);
            buffer = find("AbstractRenderPipeline").getField("fb");
            depth = find("rendering.util.DepthFramebuffer").getMethod("getDepthTex");
            id = textureClass.getField("id");
            width = textureClass.getMethod("getWidth");
            height = textureClass.getMethod("getHeight");
            projection = viewportClass.getField("projection");
            gameProjection = viewportClass.getField("vanillaProjection");
        }

        /** Does not start the class: Voxy's need a window, which is not there yet. */
        private static Class<?> find(String name) throws ClassNotFoundException {
            return Class.forName(CORE + name, false, DistantLand.class.getClassLoader());
        }

        @Nullable
        private Land look() throws ReflectiveOperationException {
            Object running = system.invoke(null);
            if (running == null) {
                return null;
            }
            Object seen = viewport.invoke(running);
            Object picture = depth.invoke(buffer.get(pipeline.get(running)));
            if (seen == null || picture == null) {
                return null;
            }
            Matrix4f own = (Matrix4f) projection.get(seen);
            Matrix4f game = (Matrix4f) gameProjection.get(seen);
            if (own == null || game == null) {
                return null;
            }
            Matrix4f toBlocks = new Matrix4f(own).invert();
            return new Land(id.getInt(picture), (int) width.invoke(picture), (int) height.invoke(picture),
                    new Matrix4f(game).mul(toBlocks), toBlocks);
        }
    }
}
