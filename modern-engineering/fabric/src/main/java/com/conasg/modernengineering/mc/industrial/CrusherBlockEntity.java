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
 * General-purpose Electric Ore Crusher &amp; Mill in Modern Engineering.
 * Doubles vanilla &amp; modded ores, mills stone/cobble/gravel/sandstone/bones/blaze rods, and
 * supports any custom recipes registered via {@link IndustrialRecipes#registerCrusher}.
 */
public final class CrusherBlockEntity extends AbstractProcessorBlockEntity {

    public CrusherBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.CRUSHER_BE, pos, state, 2, 20_000L, 512L, 20L);
    }

    @Override
    protected boolean canAcceptInput(ItemStack stack) {
        return IndustrialRecipes.matchCrusher(stack) != null;
    }

    @Override
    protected int computeProcessDuration(ServerLevel level) {
        IndustrialRecipes.CrushRecipe r = IndustrialRecipes.matchCrusher(items.get(0));
        return r != null ? r.ticks() : 80;
    }

    @Override
    protected boolean canProcessNow(ServerLevel level) {
        IndustrialRecipes.CrushRecipe r = IndustrialRecipes.matchCrusher(items.get(0));
        return r != null && canInsertOutput(1, r.output());
    }

    @Override
    protected void finishProcess(ServerLevel level) {
        IndustrialRecipes.CrushRecipe r = IndustrialRecipes.matchCrusher(items.get(0));
        if (r == null) return;
        items.get(0).shrink(1);
        if (items.get(0).isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        addOutput(1, r.copyOutput());
        level.playSound(null, getBlockPos(), SoundEvents.GRINDSTONE_USE, SoundSource.BLOCKS, 0.55f, 0.85f);
    }

    @Override
    protected void onActiveTick(ServerLevel level) {
        if (progress % 15 == 0) {
            level.sendParticles(ParticleTypes.SMOKE,
                    getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.05, getBlockPos().getZ() + 0.5,
                    2, 0.2, 0.05, 0.2, 0.01);
        }
    }

    @Override
    public IndustrialMachineMenu.MachineKind machineKind() {
        return IndustrialMachineMenu.MachineKind.CRUSHER;
    }

    @Override
    public Component statusLine() {
        int pct = progressPercent();
        String state = isEmpDisabled() ? "EMP FAULT" : (active ? "CRUSHING" : (powerStarved ? "LOW POWER" : "IDLE"));
        return Component.literal(String.format(Locale.ROOT,
                "[Crusher] %s | Progress: %d%% | In: %d | Out: %d | Power: %d E",
                state, pct, items.get(0).getCount(), items.get(1).getCount(), energyStored()));
    }
}
