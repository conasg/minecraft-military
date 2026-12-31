package com.conasg.modernwarfare.mc.comms;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Predicate;

/** One of the places for gear beside the armour: for a tablet or a parachute. */
public final class GearSlotContainer implements Container {

    private final Player owner;
    private final Function<Player, ItemStack> get;
    private final BiConsumer<Player, ItemStack> set;
    private final Predicate<ItemStack> takes;

    public GearSlotContainer(Player owner, Function<Player, ItemStack> get, BiConsumer<Player, ItemStack> set, Predicate<ItemStack> takes) {
        this.owner = owner;
        this.get = get;
        this.set = set;
        this.takes = takes;
    }

    @Override
    public int getContainerSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return get.apply(owner).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot == 0 ? get.apply(owner) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack held = getItem(slot);
        if (held.isEmpty() || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = held.split(amount);
        set.accept(owner, held);
        return taken;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        ItemStack held = getItem(slot);
        if (!held.isEmpty()) {
            set.accept(owner, ItemStack.EMPTY);
        }
        return held;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == 0) {
            set.accept(owner, stack);
        }
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && takes.test(stack);
    }

    @Override
    public void setChanged() {
        if (owner instanceof ServerPlayer player) {
            CommsSlotContainer.syncToClient(player);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player == owner;
    }

    @Override
    public void clearContent() {
        set.accept(owner, ItemStack.EMPTY);
    }
}
