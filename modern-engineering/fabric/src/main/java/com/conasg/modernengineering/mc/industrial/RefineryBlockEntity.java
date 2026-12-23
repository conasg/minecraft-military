package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.api.industrial.IndustrialRecipes;
import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.core.LitreTank;
import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** Makes diesel from coal or crops, and keeps it in a tank. A jerrycan in its second slot is filled from the tank. */
public final class RefineryBlockEntity extends AbstractProcessorBlockEntity {

    public static final int CAN_SLOT = 1;

    private final LitreTank tank = new LitreTank(Diesel.REFINERY_LITRES);

    public RefineryBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.FUEL_REFINERY_BE, pos, state, 2, 20_000L, 512L, Diesel.REFINERY_POWER);
    }

    public LitreTank tank() {
        return tank;
    }

    @Override
    public int fluidMb() {
        return tank.litres();
    }

    @Override
    public int maxFluidMb() {
        return tank.capacity();
    }

    @Override
    public IndustrialMachineMenu.MachineKind machineKind() {
        return IndustrialMachineMenu.MachineKind.REFINERY;
    }

    @Override
    public boolean hasWaitingOutput() {
        return (level != null && level.isClientSide())
                ? super.hasWaitingOutput()
                : tank.litres() > 0;
    }

    /** Fills a can someone is holding, and says what is left. */
    Component fillByHand(ItemStack can) {
        if (JerrycanItem.fill(can, tank, tank.capacity()) > 0 && level != null) {
            JerrycanItem.gurgle(level, worldPosition);
            changed();
        }
        return JerrycanItem.level(getDisplayName(), tank.litres(), tank.capacity());
    }

    private void changed() {
        setChanged();
        syncToClients();
    }

    @Override
    public void tickServer(ServerLevel level, BlockState state) {
        ItemStack can = items.get(CAN_SLOT);
        if (JerrycanItem.fill(can, tank, 1) > 0) {
            if (JerrycanItem.space(can) == 0) {
                JerrycanItem.gurgle(level, worldPosition);
            }
            changed();
        }
        super.tickServer(level, state);
    }

    @Override
    protected boolean canAcceptInput(ItemStack stack) {
        return IndustrialRecipes.matchRefinery(stack) != null;
    }

    @Override
    protected int computeProcessDuration(ServerLevel level) {
        IndustrialRecipes.RefineRecipe r = IndustrialRecipes.matchRefinery(items.get(0));
        return r != null ? r.ticks() : Diesel.BATCH_TICKS;
    }

    @Override
    protected boolean canProcessNow(ServerLevel level) {
        IndustrialRecipes.RefineRecipe r = IndustrialRecipes.matchRefinery(items.get(0));
        return r != null && items.get(0).getCount() >= r.inputCount() && tank.space() >= r.litres();
    }

    @Override
    protected void finishProcess(ServerLevel level) {
        IndustrialRecipes.RefineRecipe r = IndustrialRecipes.matchRefinery(items.get(0));
        if (r == null) {
            return;
        }
        items.get(0).shrink(r.inputCount());
        if (items.get(0).isEmpty()) {
            items.set(0, ItemStack.EMPTY);
        }
        tank.fill(r.litres());
        level.playSound(null, worldPosition, SoundEvents.LAVA_POP, SoundSource.BLOCKS, 0.5f, 0.7f);
        syncToClients();
    }

    @Override
    protected void onActiveTick(ServerLevel level) {
        if (progress % 10 == 0) {
            // From the top of the column, which stands at the back
            Direction back = getBlockState().getValue(IndustrialMachineBlock.FACING).getOpposite();
            Direction side = back.getCounterClockWise();
            level.sendParticles(ParticleTypes.CLOUD,
                    worldPosition.getX() + 0.5 + back.getStepX() * 0.20 + side.getStepX() * 0.24, worldPosition.getY() + 1.03,
                    worldPosition.getZ() + 0.5 + back.getStepZ() * 0.20 + side.getStepZ() * 0.24, 1, 0.02, 0.02, 0.02, 0.01);
        }
    }

    // Hoppers put cans in from the side and coal in from above, and take out only cans that are full.

    @Override
    public int[] getSlotsForFace(Direction side) {
        return side == Direction.DOWN ? new int[] {CAN_SLOT} : new int[] {0, CAN_SLOT};
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == CAN_SLOT ? JerrycanItem.space(stack) > 0 : super.canPlaceItem(slot, stack);
    }

    @Override
    public boolean canPlaceItemThroughFace(int slot, ItemStack stack, @Nullable Direction side) {
        return canPlaceItem(slot, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int slot, ItemStack stack, Direction side) {
        return slot == CAN_SLOT && JerrycanItem.space(stack) == 0;
    }

    @Override
    public Component statusLine() {
        String state = isEmpDisabled() ? "EMP FAULT" : active ? "REFINING" : powerStarved ? "LOW POWER"
                : tank.space() == 0 ? "TANK FULL" : "IDLE";
        return Component.literal(String.format(Locale.ROOT, "[Refinery] %s | Progress: %d%% | In: %d | Diesel: %d/%d L | Power: %d E",
                state, progressPercent(), items.get(0).getCount(), tank.litres(), tank.capacity(), energyStored()));
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        out.putInt("Litres", tank.litres());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("Litres", tank.litres());
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        tank.set(in.getIntOr("Litres", 0));
    }
}
