package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.Locale;

/**
 * General-purpose Electric Chemical Mixer / Washer in Modern Engineering.
 * Hardens all 16 concrete powders, washes dirt→mud / gravel→flint / sand→clay / dry sponge→wet,
 * and supports any custom recipes registered via {@link IndustrialRecipes#registerMixer}.
 * Accepts Water Buckets on right-click (+1,000 mB) or auto-draws from any adjacent Water block.
 */
public final class MixerBlockEntity extends AbstractProcessorBlockEntity {

    public static final int MAX_WATER_MB = 4_000;
    private int waterMb = 0;
    private int waterPollTicks = 0;

    public MixerBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.MIXER_BE, pos, state, 2, 20_000L, 512L, 25L);
    }

    public int waterMb() {
        return waterMb;
    }

    @Override
    public int fluidMb() {
        return waterMb;
    }

    @Override
    public int maxFluidMb() {
        return MAX_WATER_MB;
    }

    @Override
    public IndustrialMachineMenu.MachineKind machineKind() {
        return IndustrialMachineMenu.MachineKind.MIXER;
    }

    public boolean addWater(int mb) {
        if (waterMb >= MAX_WATER_MB) {
            return false;
        }
        waterMb = Math.min(MAX_WATER_MB, waterMb + mb);
        setChanged();
        syncToClients();
        return true;
    }

    @Override
    public void tickServer(ServerLevel level, BlockState state) {
        if (!isEmpDisabled() && waterMb < MAX_WATER_MB && ++waterPollTicks >= 20) {
            waterPollTicks = 0;
            for (Direction d : Direction.values()) {
                if (level.getBlockState(getBlockPos().relative(d)).is(Blocks.WATER)) {
                    addWater(250);
                    break;
                }
            }
        }
        super.tickServer(level, state);
    }

    @Override
    protected boolean canAcceptInput(ItemStack stack) {
        return IndustrialRecipes.matchMixer(stack) != null;
    }

    @Override
    protected int computeProcessDuration(ServerLevel level) {
        IndustrialRecipes.MixRecipe r = IndustrialRecipes.matchMixer(items.get(0));
        return r != null ? r.ticks() : 80;
    }

    @Override
    protected boolean canProcessNow(ServerLevel level) {
        IndustrialRecipes.MixRecipe r = IndustrialRecipes.matchMixer(items.get(0));
        return r != null
                && items.get(0).getCount() >= r.inputCount()
                && waterMb >= r.waterCostMb()
                && canInsertOutput(1, r.output());
    }

    @Override
    protected void finishProcess(ServerLevel level) {
        IndustrialRecipes.MixRecipe r = IndustrialRecipes.matchMixer(items.get(0));
        if (r == null) return;
        items.get(0).shrink(r.inputCount());
        if (items.get(0).isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        waterMb = Math.max(0, waterMb - r.waterCostMb());
        addOutput(1, r.copyOutput());
        level.playSound(null, getBlockPos(), SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.45f, 1.25f);
    }

    @Override
    protected void onActiveTick(ServerLevel level) {
        if (progress % 12 == 0) {
            level.sendParticles(ParticleTypes.SPLASH,
                    getBlockPos().getX() + 0.5, getBlockPos().getY() + 1.05, getBlockPos().getZ() + 0.5,
                    3, 0.22, 0.08, 0.22, 0.02);
        }
    }

    @Override
    public Component statusLine() {
        int pct = progressPercent();
        String state = isEmpDisabled() ? "EMP FAULT" : (active ? "WASHING" : (powerStarved ? "LOW POWER" : "IDLE"));
        return Component.literal(String.format(Locale.ROOT,
                "[Mixer] %s | Progress: %d%% | Water: %d/%d mB | In: %d | Out: %d | Power: %d E",
                state, pct, waterMb, MAX_WATER_MB,
                items.get(0).getCount(), items.get(1).getCount(), energyStored()));
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        out.putInt("WaterMb", waterMb);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("WaterMb", waterMb);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        this.waterMb = Math.max(0, Math.min(MAX_WATER_MB, in.getIntOr("WaterMb", 0)));
    }
}
