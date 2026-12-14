package com.conasg.modernengineering.mc.industrial;

import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * 27-slot radiation-shielded storage BlockEntity shared by {@code modern_engineering:lead_chest} and
 * {@code modern_engineering:waste_barrel}. Both blocks are tagged {@code #overpressure:radiation_shielded_containers},
 * blocking 100% of interior radiation from Enriched Uranium, LEU, Fissile Cores, and Contaminated Rubble.
 */
public final class ShieldedContainerBlockEntity extends BlockEntity implements Container, MenuProvider {

    public static final int SLOTS = 27;

    private final NonNullList<ItemStack> items = NonNullList.withSize(SLOTS, ItemStack.EMPTY);
    private final Component title;

    public ShieldedContainerBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, Component title) {
        super(type, pos, state);
        this.title = title;
    }

    public static ShieldedContainerBlockEntity leadChest(BlockPos pos, BlockState state) {
        return new ShieldedContainerBlockEntity(
                ModernEngineeringRegistries.LEAD_CHEST_BE, pos, state, Component.translatable("block.modern_engineering.lead_chest"));
    }

    public static ShieldedContainerBlockEntity wasteBarrel(BlockPos pos, BlockState state) {
        return new ShieldedContainerBlockEntity(
                ModernEngineeringRegistries.WASTE_BARREL_BE, pos, state, Component.translatable("block.modern_engineering.waste_barrel"));
    }

    public void dropAllContents(Level level, BlockPos pos) {
        for (int i = 0; i < items.size(); i++) {
            ItemStack s = items.get(i);
            if (!s.isEmpty()) {
                Block.popResource(level, pos, s);
                items.set(i, ItemStack.EMPTY);
            }
        }
    }

    @Override
    public Component getDisplayName() {
        return title;
    }

    @Override
    public AbstractContainerMenu createMenu(int syncId, Inventory playerInv, Player player) {
        return ChestMenu.threeRows(syncId, playerInv, this);
    }

    @Override
    public int getContainerSize() {
        return SLOTS;
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack removed = ContainerHelper.removeItem(items, slot, amount);
        if (!removed.isEmpty()) {
            setChanged();
        }
        return removed;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        setChanged();
    }

    @Override
    public boolean stillValid(Player player) {
        return Container.stillValidBlockEntity(this, player);
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        ContainerHelper.saveAllItems(out, items);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        items.clear();
        ContainerHelper.loadAllItems(in, items);
    }
}
