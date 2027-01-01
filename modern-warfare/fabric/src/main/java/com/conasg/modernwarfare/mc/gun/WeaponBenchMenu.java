package com.conasg.modernwarfare.mc.gun;

import com.conasg.modernwarfare.core.gun.Attachment;
import com.conasg.modernwarfare.core.gun.Attachment.Place;
import com.conasg.modernwarfare.core.gun.GunSetup;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.ModernWarfareSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Changes what is on the guns somebody carries. Nothing is ever put into the bench: what goes on a gun comes out of their
 * pockets, and what comes off goes back there. The slots are only here so that their game hears of it, and are not shown.
 */
public final class WeaponBenchMenu extends AbstractContainerMenu {

    private static final int PLACES = 8;
    private static final int CHOICES = 32;

    private final BlockPos bench;

    public WeaponBenchMenu(int id, Inventory inventory, BlockPos bench) {
        super(ModernWarfareRegistries.WEAPON_BENCH_MENU, id);
        this.bench = bench;
        for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
            addSlot(new Slot(inventory, i, 0, 0) {
                @Override
                public boolean isActive() {
                    return false;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return false;
                }

                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }
            });
        }
    }

    /**
     * The number that asks for a change.
     *
     * @param slot       where in the inventory the gun is
     * @param attachment what to fit, or null to take off what is there
     */
    public static int button(int slot, Place place, @Nullable Attachment attachment) {
        return (slot * PLACES + place.ordinal()) * CHOICES + (attachment == null ? 0 : attachment.ordinal() + 1);
    }

    @Override
    public boolean clickMenuButton(Player player, int button) {
        int choice = button % CHOICES;
        int place = button / CHOICES % PLACES;
        int slot = button / CHOICES / PLACES;
        if (button < 0 || slot >= Inventory.INVENTORY_SIZE || place >= Place.values().length || choice > Attachment.values().length || !stillValid(player)) {
            return false;
        }
        return change(player, slot, Place.values()[place], choice == 0 ? null : Attachment.values()[choice - 1]);
    }

    /** Whether somebody has one of these in a pocket, or needs none. */
    public static boolean has(Player player, Attachment attachment) {
        return player.hasInfiniteMaterials() || player.getInventory().contains(stack -> stack.is(AttachmentItem.of(attachment)));
    }

    private static boolean change(Player player, int slot, Place place, @Nullable Attachment attachment) {
        Inventory inventory = player.getInventory();
        ItemStack gun = inventory.getItem(slot);
        GunSetup before = GunItem.setup(gun);
        if (before == null || !GunSetup.isOpen(before.kind()) || before.at(place) == attachment
                || (attachment != null && (attachment.place() != place || !before.takes(attachment) || !has(player, attachment)))) {
            return false;
        }
        GunSetup after = before.with(place, attachment);
        if (player.level().isClientSide()) {
            return true;
        }
        GunItem.fit(gun, after);
        unload(player, gun, after);
        if (!player.hasInfiniteMaterials()) {
            if (attachment != null) {
                for (int i = 0; i < inventory.getContainerSize(); i++) {
                    if (inventory.getItem(i).is(AttachmentItem.of(attachment))) {
                        inventory.removeItem(i, 1);
                        break;
                    }
                }
            }
            // A thermal camera comes off with its scope
            for (Place each : Place.values()) {
                Attachment off = before.at(each);
                if (off != null && off != after.at(each)) {
                    inventory.placeItemBackInInventory(new ItemStack(AttachmentItem.of(off)), Prediction.SERVER_ONLY);
                }
            }
        }
        player.level().playSound(null, player.blockPosition(), attachment == null ? ModernWarfareSounds.RIFLE_MAGAZINE_OUT : ModernWarfareSounds.RIFLE_MAGAZINE_IN,
                SoundSource.PLAYERS, 0.5f, 1.25f);
        return true;
    }

    /** Takes out the rounds that a smaller magazine has no room for. */
    private static void unload(Player player, ItemStack gun, GunSetup setup) {
        int over = GunItem.rounds(gun) - setup.magazine();
        if (over <= 0) {
            return;
        }
        gun.set(ModernWarfareRegistries.GUN_ROUNDS, setup.magazine());
        ItemStack out = new ItemStack(GunItem.ammunition(setup.kind(), GunItem.isPiercing(gun)), over);
        while (!player.hasInfiniteMaterials() && !out.isEmpty()) { // a belt is longer than one stack
            player.getInventory().placeItemBackInInventory(out.split(out.getMaxStackSize()), Prediction.SERVER_ONLY);
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(bench).getBlock() instanceof WeaponBenchBlock && player.distanceToSqr(Vec3.atCenterOf(bench)) <= 64;
    }
}
