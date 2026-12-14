package com.conasg.modernwarfare.mc;

import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Type-safe call site for Minecraft's block-entity ticker identity check. */
public final class BlockEntityTickers {
    private BlockEntityTickers() {
    }

    @Nullable
    @SuppressWarnings("unchecked")
    public static <T extends BlockEntity, E extends BlockEntity> BlockEntityTicker<T> create(
            BlockEntityType<T> given, BlockEntityType<E> expected, BlockEntityTicker<? super E> ticker) {
        return expected == given ? (BlockEntityTicker<T>) ticker : null;
    }

    /** Return a type-safe ticker only on the logical server. */
    @Nullable
    public static <T extends BlockEntity, E extends BlockEntity> BlockEntityTicker<T> createServer(
            Level level, BlockEntityType<T> given, BlockEntityType<E> expected,
            BlockEntityTicker<? super E> ticker) {
        return level.isClientSide() ? null : create(given, expected, ticker);
    }
}
