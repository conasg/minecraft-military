package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.flare.Roof;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A map of what can throw a shadow in the light of a flare, around the player or where a camera looks. A new one is drawn all the
 * time, a few rows in each tick, and replaces the old one only when it is whole.
 */
public final class FlareLand {

    /** The shader has these numbers too. */
    static final int SIZE = 256;
    private static final int LOWEST = 1024;
    private static final int ROWS_A_TICK = 32;
    private static final int FIRST_ROWS_A_TICK = 64;

    @Nullable
    private DynamicTexture texture;
    private final BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
    private long ticked = Long.MIN_VALUE;
    private boolean whole;
    private int row;
    private int nextX;
    private int nextZ;
    private int nextHighest;
    /** The corner of the map that is in use, and the highest land on it. */
    private int firstX;
    private int firstZ;
    private int highest;

    /** Goes on with the map. Once in each tick is enough, and more often does nothing. */
    void tick(ClientLevel level, Vec3 middle) {
        long now = level.getGameTime();
        if (now == ticked) {
            return;
        }
        ticked = now;
        DynamicTexture map = texture;
        if (map == null) {
            map = new DynamicTexture(() -> "modern_warfare_flare_land", new NativeImage(NativeImage.Format.RGBA, SIZE, SIZE, false));
            texture = map;
        }
        NativeImage image = map.getPixels();
        if (image == null) {
            return;
        }
        if (row == 0) {
            nextX = Mth.floor(middle.x) - SIZE / 2;
            nextZ = Mth.floor(middle.z) - SIZE / 2;
            nextHighest = level.getMinY();
        }
        for (int end = row + (whole ? ROWS_A_TICK : FIRST_ROWS_A_TICK); row < end; row++) {
            survey(level, image);
        }
        if (row == SIZE) {
            map.upload();
            firstX = nextX;
            firstZ = nextZ;
            highest = nextHighest;
            whole = true;
            row = 0;
        }
    }

    private void survey(ClientLevel level, NativeImage image) {
        int z = nextZ + row;
        LevelChunk chunk = null;
        for (int i = 0; i < SIZE; i++) {
            int x = nextX + i;
            if (i == 0 || (x & 15) == 0) {
                chunk = level.getChunkSource().getChunkNow(x >> 4, z >> 4);
            }
            LevelChunk here = chunk;
            // Leaves are full of holes, so it shines through them
            Roof roof = here == null ? new Roof(level.getMinY(), Roof.SOLID, 0)
                    : Roof.of(here.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x & 15, z & 15), level.getMinY(),
                    y -> here.getBlockState(at.set(x, y, z)).canOcclude());
            nextHighest = Math.max(nextHighest, roof.top());
            int held = Math.clamp(roof.top() + LOWEST, 0, 65535);
            image.setPixel(i, row, roof.gap() << 24 | held >> 8 << 16 | (held & 0xFF) << 8 | roof.thick());
        }
    }

    void forget() {
        whole = false;
        row = 0;
        ticked = Long.MIN_VALUE;
    }

    boolean isWhole() {
        return whole;
    }

    int firstX() {
        return firstX;
    }

    int firstZ() {
        return firstZ;
    }

    int highest() {
        return highest;
    }

    @Nullable
    GpuTextureView view() {
        DynamicTexture map = texture;
        return map == null ? null : map.getTextureView();
    }

    public void close() {
        DynamicTexture map = texture;
        if (map != null) {
            map.close();
            texture = null;
        }
        forget();
    }
}
