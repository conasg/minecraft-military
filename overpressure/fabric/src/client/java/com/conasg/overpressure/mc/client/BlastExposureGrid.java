package com.conasg.overpressure.mc.client;

import com.conasg.overpressure.core.sim.ExposureField;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * World-aligned box of blocks around the camera describing how much of the outdoors reaches each
 * block. {@code blast.fsh} samples it for cave lighting, dust, shadows and light occlusion; sound and
 * camera shake ask it how sheltered the player is.
 *
 * <p>Texture channels: R = opaque block (255) or partial light blocker such as a slab (64),
 * G = sky directly overhead, B = light exposure, A = dust exposure (see {@link ExposureField}).
 *
 * <p>Refreshes are spread over several frames; the previous box stays valid meanwhile because it is
 * fixed in the world rather than to the camera.
 */
final class BlastExposureGrid {

    // Must match VOX_DIMS and the 8-slices-per-row tiling in blast.fsh
    static final int SIZE_X = 64;
    static final int SIZE_Y = 48;
    static final int SIZE_Z = 64;
    private static final int TILES_X = 8;
    private static final int ATLAS_W = SIZE_X * TILES_X;
    private static final int ATLAS_H = SIZE_Z * (SIZE_Y / TILES_X);

    private static final int ROWS_PER_FRAME = 8;
    private static final long REFRESH_MS = 350L;
    private static final long STALE_MS = 2_000L;
    private static final int MAX_DRIFT_BLOCKS = 12;

    private static final byte OPAQUE = (byte) 255;
    private static final byte PARTIAL = 64;

    private static final ExposureField FIELD = new ExposureField(SIZE_X, SIZE_Y, SIZE_Z);
    private static final byte[] FLAGS = new byte[SIZE_X * SIZE_Y * SIZE_Z];
    private static final byte[] OCCLUDER = new byte[FLAGS.length];
    private static final boolean[] COVERED = new boolean[SIZE_X * SIZE_Z];
    private static final byte[] LIGHT = new byte[FLAGS.length];
    private static final byte[] DUST = new byte[FLAGS.length];

    @Nullable
    private static DynamicTexture texture;
    @Nullable
    private static ClientLevel builtLevel;
    private static int minX, minY, minZ;
    private static long builtAtMs;

    private static int scanX, scanY, scanZ;
    /** Next Z row to scan, or -1 when no refresh is in progress. */
    private static int scanRow = -1;

    /** True while drawing for a security camera: the box stays with the player, and everything counts as outdoors. */
    private static boolean remote;

    private BlastExposureGrid() {}

    static void setRemote(boolean drawingRemoteCamera) {
        remote = drawingRemoteCamera;
    }

    static void clear() {
        builtLevel = null;
        scanRow = -1;
    }

    /** Brings the box up to date around the camera. Cheap enough to call every frame. */
    static void update(ClientLevel level, Vec3 cam) {
        if (remote) {
            return;
        }
        int wantX = snap(cam.x) - SIZE_X / 2;
        int wantY = snap(cam.y) - SIZE_Y / 2;
        int wantZ = snap(cam.z) - SIZE_Z / 2;
        long now = System.currentTimeMillis();

        boolean unusable = builtLevel != level || now - builtAtMs > STALE_MS
                || Math.abs(wantX - minX) > MAX_DRIFT_BLOCKS
                || Math.abs(wantY - minY) > MAX_DRIFT_BLOCKS
                || Math.abs(wantZ - minZ) > MAX_DRIFT_BLOCKS;
        if (unusable) {
            beginScan(wantX, wantY, wantZ);
            scanRows(level, SIZE_Z);
            finishScan(level, now);
            return;
        }
        if (scanRow < 0) {
            boolean moved = wantX != minX || wantY != minY || wantZ != minZ;
            if (!moved && now - builtAtMs < REFRESH_MS) {
                return;
            }
            beginScan(wantX, wantY, wantZ);
        }
        scanRows(level, ROWS_PER_FRAME);
        if (scanRow >= SIZE_Z) {
            finishScan(level, now);
        }
    }

    /** Fraction of outdoor light reaching a position: 1 outdoors, 0 sealed in or outside a built box. */
    static float lightAt(double x, double y, double z) {
        int lx = (int) Math.floor(x) - minX;
        int ly = (int) Math.floor(y) - minY;
        int lz = (int) Math.floor(z) - minZ;
        if (remote || builtLevel == null || lx < 0 || ly < 0 || lz < 0 || lx >= SIZE_X || ly >= SIZE_Y || lz >= SIZE_Z) {
            return 1.0f;
        }
        return ExposureField.lightFraction((LIGHT[FIELD.index(lx, ly, lz)] & 0xFF) / 255.0f);
    }

    static int minX() { return minX; }
    static int minY() { return minY; }
    static int minZ() { return minZ; }

    @Nullable
    static GpuTextureView textureView() {
        return texture().getTextureView();
    }

    private static DynamicTexture texture() {
        DynamicTexture tex = texture;
        if (tex == null) {
            tex = new DynamicTexture(() -> "overpressure_exposure",
                    new NativeImage(NativeImage.Format.RGBA, ATLAS_W, ATLAS_H, true));
            tex.upload();
            texture = tex;
        }
        return tex;
    }

    /** 4-block steps keep the box still while the player moves around a room. */
    private static int snap(double v) {
        return ((int) Math.floor(v)) & ~3;
    }

    private static void beginScan(int x, int y, int z) {
        scanX = x;
        scanY = y;
        scanZ = z;
        scanRow = 0;
    }

    private static void scanRows(ClientLevel level, int rows) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int end = Math.min(SIZE_Z, scanRow + rows);
        for (; scanRow < end; scanRow++) {
            int wz = scanZ + scanRow;
            for (int lx = 0; lx < SIZE_X; lx++) {
                int wx = scanX + lx;
                scanColumn(level, level.getChunkSource().getChunkNow(wx >> 4, wz >> 4), pos, lx, scanRow, wx, wz);
            }
        }
    }

    private static void scanColumn(
            ClientLevel level, @Nullable LevelChunk chunk, BlockPos.MutableBlockPos pos,
            int lx, int lz, int wx, int wz) {
        int surfaceY = chunk != null
                ? chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, wx & 15, wz & 15)
                : Integer.MIN_VALUE;
        boolean covered = false;
        for (int wy = surfaceY; chunk != null && wy >= scanY + SIZE_Y && !covered; wy--) {
            covered = (classify(level, pos.set(wx, wy, wz), chunk.getBlockState(pos)) & 0xFF) != 0;
        }
        COVERED[lx + SIZE_X * lz] = covered;
        for (int ly = 0; ly < SIZE_Y; ly++) {
            int wy = scanY + ly;
            int i = FIELD.index(lx, ly, lz);
            int packed = chunk != null && wy <= surfaceY
                    ? classify(level, pos.set(wx, wy, wz), chunk.getBlockState(pos))
                    : 0;
            FLAGS[i] = (byte) (packed >> 8);
            OCCLUDER[i] = (byte) packed;
        }
    }

    /** Low byte: occluder value for the texture. High byte: {@link ExposureField} blocking flags. */
    private static int classify(ClientLevel level, BlockPos pos, BlockState st) {
        if (st.isAir()) {
            return 0;
        }
        int sealed = (ExposureField.BLOCKS_LIGHT | ExposureField.BLOCKS_AIR) << 8;
        if (st.isSolidRender()) {
            return sealed | (OPAQUE & 0xFF);
        }
        // Doors, trapdoors, hatches and blast doors share the vanilla OPEN property
        if (st.hasProperty(BlockStateProperties.OPEN) && !(st.getBlock() instanceof FenceGateBlock)) {
            return st.getValue(BlockStateProperties.OPEN) ? 0 : sealed | (OPAQUE & 0xFF);
        }
        if (st.useShapeForLightOcclusion()) {
            return sealed | PARTIAL;
        }
        boolean airtight = !st.getFluidState().isEmpty()
                || (st.getBlock() instanceof IronBarsBlock && !st.is(Blocks.IRON_BARS))
                || (!(st.getBlock() instanceof LeavesBlock) && st.isCollisionShapeFullBlock(level, pos));
        return airtight ? ExposureField.BLOCKS_AIR << 8 : 0;
    }

    private static void finishScan(ClientLevel level, long now) {
        FIELD.solve(FLAGS, COVERED, ExposureField.BLOCKS_LIGHT, LIGHT);
        FIELD.solve(FLAGS, COVERED, ExposureField.BLOCKS_AIR, DUST);
        upload();
        minX = scanX;
        minY = scanY;
        minZ = scanZ;
        builtLevel = level;
        builtAtMs = now;
        scanRow = -1;
    }

    private static void upload() {
        DynamicTexture tex = texture();
        NativeImage img = tex.getPixels();
        if (img == null) {
            return;
        }
        for (int lz = 0; lz < SIZE_Z; lz++) {
            for (int lx = 0; lx < SIZE_X; lx++) {
                boolean skyOpen = !COVERED[lx + SIZE_X * lz];
                for (int ly = SIZE_Y - 1; ly >= 0; ly--) {
                    int i = FIELD.index(lx, ly, lz);
                    skyOpen &= OCCLUDER[i] != OPAQUE;
                    int argb = ((DUST[i] & 0xFF) << 24) | ((OCCLUDER[i] & 0xFF) << 16)
                            | (skyOpen ? 0xFF00 : 0) | (LIGHT[i] & 0xFF);
                    img.setPixel((ly % TILES_X) * SIZE_X + lx, (ly / TILES_X) * SIZE_Z + lz, argb);
                }
            }
        }
        tex.upload();
    }
}
