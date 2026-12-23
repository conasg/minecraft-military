package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.core.LitreTank;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Four times as strong as the coal generator. Its fuel slot holds a jerrycan, which empties into the tank. */
public final class DieselGeneratorBlockEntity extends GeneratorBlockEntity {

    private final LitreTank tank = new LitreTank(Diesel.GENERATOR_LITRES);

    public DieselGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.DIESEL_GENERATOR_BE, pos, state, Diesel.GENERATOR_POWER, 160_000L);
    }

    public LitreTank tank() {
        return tank;
    }

    @Override
    public String networkDisplayName() {
        return "Diesel Generator";
    }

    @Override
    public boolean isFuel(ItemStack stack) {
        return JerrycanItem.litres(stack) > 0;
    }

    @Override
    protected boolean isSpent(ItemStack stack) {
        return !isFuel(stack);
    }

    @Override
    protected int storedFuel() {
        return tank.litres();
    }

    /** The whole tank, not just the litre that is burning. */
    @Override
    public int burnTicksLeft() {
        return super.burnTicksLeft() + fuelCount() * Diesel.TICKS_PER_LITRE;
    }

    @Override
    public int burnTicksTotal() {
        return (tank.capacity() + 1) * Diesel.TICKS_PER_LITRE;
    }

    @Override
    protected void tickFuel(ServerLevel level) {
        ItemStack can = fuelItems.get(0);
        if (isFuel(can) && JerrycanItem.pour(can, tank) > 0) {
            JerrycanItem.gurgle(level, worldPosition);
            setChanged();
        }
    }

    @Override
    protected int nextFuel(ServerLevel level) {
        return tank.draw(1) * Diesel.TICKS_PER_LITRE;
    }

    @Override
    Component load(Player player, ItemStack held) {
        if (JerrycanItem.pour(held, tank) > 0 && level != null) {
            JerrycanItem.gurgle(level, worldPosition);
            setChanged();
        }
        return JerrycanItem.level(getDisplayName(), tank.litres(), tank.capacity());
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
