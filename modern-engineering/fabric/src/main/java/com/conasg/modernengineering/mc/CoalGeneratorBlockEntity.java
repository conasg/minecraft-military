package com.conasg.modernengineering.mc;

import com.conasg.modernengineering.core.Diesel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CookingFuel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.providers.number.ints.ResolvableInt;

import java.util.Optional;

/** Burns anything a furnace would. */
public final class CoalGeneratorBlockEntity extends GeneratorBlockEntity {

    public CoalGeneratorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.COAL_GENERATOR_BE, pos, state, Diesel.COAL_GENERATOR_POWER, 40_000L);
    }

    @Override
    public String networkDisplayName() {
        return "Coal Generator";
    }

    @Override
    public boolean isFuel(ItemStack stack) {
        return stack.has(DataComponents.COOKING_FUEL);
    }

    @Override
    protected boolean isSpent(ItemStack stack) {
        return true;
    }

    @Override
    protected int storedFuel() {
        return fuelItems.get(0).getCount();
    }

    @Override
    protected int nextFuel(ServerLevel level) {
        ItemStack next = fuelItems.get(0);
        if (!isFuel(next)) {
            return 0;
        }
        LootParams params = new LootParams.Builder(level).create(LootContextParamSets.EMPTY);
        LootContext ctx = new LootContext.Builder(params).create(Optional.empty());
        int ticks = ResolvableInt.getFromItem(next, DataComponents.COOKING_FUEL, CookingFuel::burnTime, ctx, 0);
        if (ticks > 0) {
            next.shrink(1);
            if (next.isEmpty()) {
                fuelItems.set(0, ItemStack.EMPTY);
            }
        }
        return ticks;
    }

    @Override
    Component load(Player player, ItemStack held) {
        ItemStack existing = fuelItems.get(0);
        int moved = 0;
        if (existing.isEmpty()) {
            moved = held.getCount();
            fuelContainer().setItem(0, held.copy());
        } else if (ItemStack.isSameItemSameComponents(existing, held)) {
            moved = Math.min(held.getCount(), existing.getMaxStackSize() - existing.getCount());
            existing.grow(moved);
            setChanged();
        }
        if (moved == 0) {
            return Component.translatable("message.modern_engineering.generator.firebox_full");
        }
        held.consume(moved, player);
        return Component.translatable("message.modern_engineering.generator.fuel_loaded", moved);
    }
}
