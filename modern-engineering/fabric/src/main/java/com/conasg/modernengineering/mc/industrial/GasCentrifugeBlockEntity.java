package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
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
 * Dual-Use Gas Centrifuge owned by Modern Engineering ({@code modern_engineering:gas_centrifuge}).
 * Driven by {@link IndustrialRecipes#registerCentrifuge} so Modern Engineering ships Pass 1
 * (reactor-grade {@code UF6 -> LEU + DU}) while Modern Warfare plugs in Pass 2
 * (weapons-grade {@code LEU -> HEU + DU}) without duplicating the machine!
 */
public final class GasCentrifugeBlockEntity extends AbstractProcessorBlockEntity {

    public static final int INPUT_BATCH = 4;
    public static final float LEU_RADIATION_USV_H = 220.0f;
    public static final float ACTIVE_RADIATION_USV_H = 650.0f;

    public GasCentrifugeBlockEntity(BlockPos pos, BlockState state) {
        // Slots: 0 = UF6/LEU input, 1 = Primary enriched output, 2 = Depleted Uranium byproduct
        super(ModernEngineeringRegistries.GAS_CENTRIFUGE_BE, pos, state, 3, 100_000L, 1024L, 40L);
    }

    @Override
    public boolean requiresPower() {
        return IndustrialRecipes.isCentrifugePowerRequired();
    }

    @Override
    protected boolean canAcceptInput(ItemStack stack) {
        return IndustrialRecipes.matchCentrifuge(stack) != null;
    }

    @Override
    protected int computeProcessDuration(ServerLevel level) {
        IndustrialRecipes.CentrifugeRecipe recipe = IndustrialRecipes.matchCentrifuge(items.get(0));
        return recipe != null ? recipe.durationTicks() : IndustrialRecipes.centrifugeBaseCycleTicks();
    }

    @Override
    protected boolean canProcessNow(ServerLevel level) {
        ItemStack in = items.get(0);
        IndustrialRecipes.CentrifugeRecipe recipe = IndustrialRecipes.matchCentrifuge(in);
        if (recipe == null || in.getCount() < recipe.inputCount()) {
            return false;
        }
        return canInsertOutput(1, recipe.primary()) && canInsertOutput(2, recipe.byproduct());
    }

    @Override
    protected void finishProcess(ServerLevel level) {
        ItemStack in = items.get(0);
        IndustrialRecipes.CentrifugeRecipe recipe = IndustrialRecipes.matchCentrifuge(in);
        if (recipe == null || in.getCount() < recipe.inputCount()) {
            return;
        }
        in.shrink(recipe.inputCount());
        if (in.isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        addOutput(1, recipe.primary());
        addOutput(2, recipe.byproduct());
        level.playSound(null, getBlockPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.55f, 1.45f);
    }

    @Override
    protected void onActiveTick(ServerLevel level) {
        if (progress % 40 == 1) {
            IndustrialRecipes.CentrifugeRecipe recipe = IndustrialRecipes.matchCentrifuge(items.get(0));
            float rad = recipe != null ? recipe.radiationUSvH() : LEU_RADIATION_USV_H;
            OverpressureRadiation.irradiateBlock(level, getBlockPos(), rad, 3.0f);
        }
        if (progress % 30 == 0) {
            level.playSound(null, getBlockPos(), SoundEvents.BEACON_AMBIENT, SoundSource.BLOCKS, 0.22f, 1.75f);
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.02, getBlockPos().getZ() + 0.5,
                    2, 0.18, 0.05, 0.18, 0.01);
        }
    }

    @Override
    public IndustrialMachineMenu.MachineKind machineKind() {
        return IndustrialMachineMenu.MachineKind.CENTRIFUGE;
    }

    @Override
    public Component statusLine() {
        int pct = progressPercent();
        int remSec = remainingSeconds();
        int mins = remSec / 60;
        int secs = remSec % 60;
        IndustrialRecipes.CentrifugeRecipe recipe = IndustrialRecipes.matchCentrifuge(items.get(0));
        String passTag = recipe != null ? recipe.passLabel() : "LEU";
        String stateTag = isEmpDisabled() ? "EMP FAULT" : (active ? "ENRICHING " + passTag : (powerStarved ? "LOW POWER" : "IDLE"));
        return Component.literal(String.format(Locale.ROOT,
                "[Gas Centrifuge] %s | %d%% (%02d:%02d left) | In: %d | Out: %d | DU: %d | %d E",
                stateTag, pct, mins, secs,
                items.get(0).getCount(), items.get(1).getCount(), items.get(2).getCount(), energyStored()));
    }
}
