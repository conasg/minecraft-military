package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * General-purpose Electric Induction Smelter in Modern Engineering.
 * Functions as a fast 3× electric furnace for EVERY vanilla &amp; modded smelting recipe (zero coal
 * required), plus any high-temperature alloy/chemical recipes registered via
 * {@link IndustrialRecipes#registerSmelter}.
 */
public final class SmelterBlockEntity extends AbstractProcessorBlockEntity {

    public SmelterBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.SMELTER_BE, pos, state, 2, 30_000L, 512L, 30L);
    }

    @Override
    protected boolean canAcceptInput(ItemStack stack) {
        return IndustrialRecipes.canSmelt(stack, level);
    }

    @Override
    protected int computeProcessDuration(ServerLevel level) {
        IndustrialRecipes.SmeltRecipe r = IndustrialRecipes.matchSmelter(items.get(0), level);
        return r != null ? r.ticks() : 60;
    }

    @Override
    protected boolean canProcessNow(ServerLevel level) {
        IndustrialRecipes.SmeltRecipe r = IndustrialRecipes.matchSmelter(items.get(0), level);
        return r != null && canInsertOutput(1, r.output());
    }

    @Override
    protected void finishProcess(ServerLevel level) {
        IndustrialRecipes.SmeltRecipe r = IndustrialRecipes.matchSmelter(items.get(0), level);
        if (r == null) return;
        items.get(0).shrink(1);
        if (items.get(0).isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        addOutput(1, r.copyOutput());
        level.playSound(null, getBlockPos(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.35f, 1.45f);
    }

    @Override
    protected void onActiveTick(ServerLevel level) {
        if (progress % 12 == 0) {
            level.sendParticles(ParticleTypes.FLAME,
                    getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.04, getBlockPos().getZ() + 0.5,
                    2, 0.16, 0.04, 0.16, 0.01);
        }
    }

    @Override
    public IndustrialMachineMenu.MachineKind machineKind() {
        return IndustrialMachineMenu.MachineKind.SMELTER;
    }

    @Override
    public Component statusLine() {
        int pct = progressPercent();
        String state = isEmpDisabled() ? "EMP FAULT" : (active ? "SMELTING" : (powerStarved ? "LOW POWER" : "IDLE"));
        return Component.literal(String.format(Locale.ROOT,
                "[Induction Smelter] %s | Progress: %d%% | In: %d | Out: %d | Power: %d E",
                state, pct, items.get(0).getCount(), items.get(1).getCount(), energyStored()));
    }
}
