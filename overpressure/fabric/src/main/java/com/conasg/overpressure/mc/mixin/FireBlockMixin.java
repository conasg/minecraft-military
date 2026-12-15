package com.conasg.overpressure.mc.mixin;

import com.conasg.overpressure.mc.burn.TreeBurnHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FireBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Intercepts {@link FireBlock#checkBurnOut} right as a burning block is about to be consumed so
 * natural/blast-felled trees can char into smoldering stumps/snags, collapse unsupported upper logs
 * cleanly without floating wood, and deposit non-radioactive ash beneath burning wood.
 */
@Mixin(FireBlock.class)
public abstract class FireBlockMixin {

    @Shadow
    protected abstract BlockState getStateWithAge(LevelReader level, BlockPos pos, int age);

    @Inject(
            method = "checkBurnOut",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;",
                    ordinal = 1,
                    shift = At.Shift.AFTER
            ),
            cancellable = true
    )
    private void overpressure$onBlockBurnOut(
            Level level, BlockPos pos, int chance, RandomSource random, int age, CallbackInfo ci) {
        if (TreeBurnHandler.handleBlockBurnOut(level, pos, random, age,
                newAge -> this.getStateWithAge(level, pos, newAge))) {
            ci.cancel();
        }
    }
}
