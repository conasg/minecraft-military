package com.conasg.modernwarfare.mc.body;

import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsSlotContainer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/** What is on a body: what they wore and their gear in the first row, then their inventory as they had it. Things can only be taken. */
public final class BodyMenu extends AbstractContainerMenu {

    public static final int ROWS = 5;
    public static final int TAKE_ALL = 0;
    /** Helmet to boots, the other hand, radio, tablet, parachute and the one to spare. */
    private static final int[] FIRST_ROW = {39, 38, 37, 36, BodyEntity.OFF_HAND, BodyEntity.RADIO, BodyEntity.TABLET, BodyEntity.PARACHUTE, BodyEntity.SLOTS - 1};

    @Nullable
    private final BodyEntity body;
    private final Container things;

    /** In the player's game, which hears of each thing by itself. */
    public BodyMenu(int id, Inventory inventory, Integer body) {
        this(id, inventory, null, new SimpleContainer(BodyEntity.SLOTS));
    }

    BodyMenu(int id, Inventory inventory, BodyEntity body) {
        this(id, inventory, body, body.things());
    }

    private BodyMenu(int id, Inventory inventory, @Nullable BodyEntity body, Container things) {
        super(ModernWarfareRegistries.BODY_MENU, id);
        this.body = body;
        this.things = things;
        for (int i = 0; i < BodyEntity.SLOTS; i++) {
            int slot = i < 9 ? FIRST_ROW[i] : i < 36 ? i : i - 36; // the hotbar comes last, as in the player's own
            addSlot(new Slot(things, slot, 8 + i % 9 * 18, 18 + i / 9 * 18) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }
        addStandardInventorySlots(inventory, 8, ROWS * 18 + 31);
    }

    @Override
    public boolean stillValid(Player player) {
        return body == null || Bodies.isInReach(player, body);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (index >= BodyEntity.SLOTS || !slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (!moveItemStackTo(stack, BodyEntity.SLOTS, slots.size(), true)) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        if (button != TAKE_ALL || body == null || !stillValid(player)) {
            return false;
        }
        takeAll(player, body);
        return true;
    }

    /** On their own body people get everything back to where it was. What there is no room for stays. */
    private void takeAll(Player player, BodyEntity from) {
        boolean own = player.getUUID().equals(from.profile().partialProfile().id());
        Inventory inventory = player.getInventory();
        for (int i = 0; own && i < BodyEntity.SLOTS - 1; i++) {
            ItemStack stack = things.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (i <= BodyEntity.OFF_HAND && inventory.getItem(i).isEmpty()) {
                inventory.setItem(i, things.removeItemNoUpdate(i));
            } else if (i == BodyEntity.RADIO && CommsSlotContainer.getCommsItem(player).isEmpty()) {
                CommsSlotContainer.setCommsItem(player, things.removeItemNoUpdate(i));
            } else if (i == BodyEntity.TABLET && CommsSlotContainer.getTabletItem(player).isEmpty()) {
                CommsSlotContainer.setTabletItem(player, things.removeItemNoUpdate(i));
            } else if (i == BodyEntity.PARACHUTE && CommsSlotContainer.getParachute(player).isEmpty()) {
                CommsSlotContainer.setParachute(player, things.removeItemNoUpdate(i));
            }
        }
        for (int i = 0; i < BodyEntity.SLOTS; i++) {
            ItemStack stack = things.getItem(i);
            if (!stack.isEmpty()) {
                inventory.add(stack);
                if (stack.isEmpty()) {
                    things.removeItemNoUpdate(i);
                }
            }
        }
        things.setChanged();
        broadcastChanges();
    }
}
