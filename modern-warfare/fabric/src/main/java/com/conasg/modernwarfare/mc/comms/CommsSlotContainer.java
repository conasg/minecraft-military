package com.conasg.modernwarfare.mc.comms;

import com.conasg.modernwarfare.mc.TransponderItem;
import com.conasg.modernwarfare.mc.map.TacticalTabletItem;
import com.conasg.modernwarfare.mc.network.ModernWarfareNetwork;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Single-slot {@link Container} backing the player's dedicated Comms/IFF slot in {@code InventoryMenu}
 * (plus static accessors &amp; sync for both the Comms slot and the Tablet slot).
 */
public final class CommsSlotContainer implements Container {

    private final Player owner;

    public CommsSlotContainer(Player owner) {
        this.owner = owner;
    }

    public static ItemStack getCommsItem(Player player) {
        if (player instanceof CommsSlotHolder holder) {
            ItemStack s = holder.mw$getCommsItem();
            return s == null ? ItemStack.EMPTY : s;
        }
        return ItemStack.EMPTY;
    }

    public static void setCommsItem(Player player, ItemStack stack) {
        if (player instanceof CommsSlotHolder holder) {
            ItemStack clean = stack == null ? ItemStack.EMPTY : stack;
            holder.mw$setCommsItem(clean);
            if (player instanceof ServerPlayer sp) {
                syncToClient(sp);
            }
        }
    }

    public static ItemStack getTabletItem(Player player) {
        if (player instanceof CommsSlotHolder holder) {
            ItemStack s = holder.mw$getTabletItem();
            return s == null ? ItemStack.EMPTY : s;
        }
        return ItemStack.EMPTY;
    }

    public static void setTabletItem(Player player, ItemStack stack) {
        if (player instanceof CommsSlotHolder holder) {
            ItemStack clean = stack == null ? ItemStack.EMPTY : stack;
            holder.mw$setTabletItem(clean);
            if (player instanceof ServerPlayer sp) {
                syncToClient(sp);
            }
        }
    }

    public static void syncToClient(ServerPlayer player) {
        ModernWarfareNetwork.sendToPlayer(player,
                new CommsSlotSyncPayload(getCommsItem(player), getTabletItem(player)));
    }

    /** Single-slot {@link Container} backing the player's dedicated EUD Tablet slot. */
    public static final class TabletSlotContainer implements Container {

        private final Player owner;

        public TabletSlotContainer(Player owner) {
            this.owner = owner;
        }

        @Override
        public int getContainerSize() {
            return 1;
        }

        @Override
        public boolean isEmpty() {
            return getTabletItem(owner).isEmpty();
        }

        @Override
        public ItemStack getItem(int slot) {
            return slot == 0 ? getTabletItem(owner) : ItemStack.EMPTY;
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            if (slot != 0 || amount <= 0) {
                return ItemStack.EMPTY;
            }
            ItemStack cur = getTabletItem(owner);
            if (cur.isEmpty()) {
                return ItemStack.EMPTY;
            }
            ItemStack split = cur.split(amount);
            setTabletItem(owner, cur.isEmpty() ? ItemStack.EMPTY : cur);
            return split;
        }

        @Override
        public ItemStack removeItemNoUpdate(int slot) {
            if (slot != 0) {
                return ItemStack.EMPTY;
            }
            ItemStack cur = getTabletItem(owner);
            if (owner instanceof CommsSlotHolder holder) {
                holder.mw$setTabletItem(ItemStack.EMPTY);
            }
            return cur;
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (slot == 0) {
                setTabletItem(owner, stack);
            }
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return slot == 0 && stack.getItem() instanceof TacticalTabletItem;
        }

        @Override
        public void setChanged() {
            if (owner instanceof ServerPlayer sp) {
                syncToClient(sp);
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return player == owner;
        }

        @Override
        public void clearContent() {
            setTabletItem(owner, ItemStack.EMPTY);
        }
    }

    @Override
    public int getContainerSize() {
        return 1;
    }

    @Override
    public boolean isEmpty() {
        return getCommsItem(owner).isEmpty();
    }

    @Override
    public ItemStack getItem(int slot) {
        return slot == 0 ? getCommsItem(owner) : ItemStack.EMPTY;
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        if (slot != 0 || amount <= 0) {
            return ItemStack.EMPTY;
        }
        ItemStack cur = getCommsItem(owner);
        if (cur.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack split = cur.split(amount);
        setCommsItem(owner, cur.isEmpty() ? ItemStack.EMPTY : cur);
        return split;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        if (slot != 0) {
            return ItemStack.EMPTY;
        }
        ItemStack cur = getCommsItem(owner);
        if (owner instanceof CommsSlotHolder holder) {
            holder.mw$setCommsItem(ItemStack.EMPTY);
        }
        return cur;
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        if (slot == 0) {
            setCommsItem(owner, stack);
        }
    }

    @Override
    public int getMaxStackSize() {
        return 1;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot == 0 && stack.getItem() instanceof TransponderItem;
    }

    @Override
    public void setChanged() {
        if (owner instanceof ServerPlayer sp) {
            syncToClient(sp);
        }
    }

    @Override
    public boolean stillValid(Player player) {
        return player == owner;
    }

    @Override
    public void clearContent() {
        setCommsItem(owner, ItemStack.EMPTY);
    }
}
