package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.ContainerUser;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ShulkerBoxMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** The chests, barrels and shulker boxes a vehicle carries, and what is in them. Lives on the server. */
final class VehicleCargo {

    static final TagKey<Block> CARRIED = TagKey.create(Registries.BLOCK, ModernWarfare.id("vehicle_cargo"));
    private static final int SLOTS = 27;
    private static final double REACH = 4.0;

    private final VehicleEntity vehicle;
    private final Load[] loads;

    VehicleCargo(VehicleEntity vehicle, int places) {
        this.vehicle = vehicle;
        this.loads = new Load[places];
    }

    /** Whether this is something a vehicle can carry. */
    static boolean carries(ItemStack stack) {
        return stack.getItem() instanceof BlockItem item && item.getBlock().defaultBlockState().is(CARRIED);
    }

    /** What to draw at each place, as block state numbers. */
    List<Integer> packed() {
        List<Integer> shown = new ArrayList<>();
        for (Load load : loads) {
            shown.add(Block.getId(load == null ? Blocks.AIR.defaultBlockState() : load.shown()));
        }
        return shown;
    }

    /** Straps one box down. A shulker box keeps what was in it. */
    void put(int place, ItemStack box) {
        Load load = new Load(box.copyWithCount(1));
        load.box.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyInto(load.getItems());
        load.box.remove(DataComponents.CONTAINER);
        loads[place] = load;
        load.sound(load.shown().getSoundType().getPlaceSound());
    }

    /** Lifts a box off, or returns null if it has to be emptied first. */
    @Nullable
    ItemStack take(int place) {
        Load load = loads[place];
        boolean packs = load.block().is(BlockTags.SHULKER_BOXES);
        if (!packs && !load.isEmpty()) {
            return null;
        }
        if (!load.isEmpty()) {
            load.box.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(load.getItems()));
        }
        loads[place] = null;
        load.clearContent();
        load.sound(load.shown().getSoundType().getBreakSound());
        return load.box;
    }

    /** Everything aboard, boxes included. Leaves nothing behind. */
    List<ItemStack> unloadAll() {
        List<ItemStack> all = new ArrayList<>();
        for (int i = 0; i < loads.length; i++) {
            if (loads[i] != null) {
                all.addAll(loads[i].removeAllItems());
                all.add(loads[i].box);
                loads[i] = null;
            }
        }
        return all;
    }

    void open(int place, Player player) {
        Load load = loads[place];
        player.openMenu(new SimpleMenuProvider((id, inventory, who) -> load.block().is(BlockTags.SHULKER_BOXES)
                ? new ShulkerBoxMenu(id, inventory, load) : ChestMenu.threeRows(id, inventory, load),
                load.box.getHoverName()));
    }

    /** As with chests on the ground: the worst thing inside counts, and lead keeps it in. */
    float radiation() {
        float total = 0;
        for (Load load : loads) {
            if (load != null && !load.block().is(OverpressureRadiation.RADIATION_SHIELDED_CONTAINERS)) {
                total += RadiationManager.getContainerMaxRadiationRate(load);
            }
        }
        return total;
    }

    /** Litres of diesel aboard in jerrycans. */
    int diesel() {
        int litres = 0;
        for (Load load : loads) {
            if (load != null) {
                for (ItemStack stack : load.getItems()) {
                    litres += JerrycanItem.litres(stack);
                }
            }
        }
        return litres;
    }

    void save(ValueOutput out) {
        ValueOutput.ValueOutputList list = out.childrenList("Cargo");
        for (int i = 0; i < loads.length; i++) {
            if (loads[i] != null) {
                ValueOutput child = list.addChild();
                child.putInt("Place", i);
                child.store("Box", ItemStack.CODEC, loads[i].box);
                ContainerHelper.saveAllItems(child, loads[i].getItems());
            }
        }
    }

    void load(ValueInput in) {
        java.util.Arrays.fill(loads, null);
        for (ValueInput child : in.childrenListOrEmpty("Cargo")) {
            int place = child.getIntOr("Place", -1);
            child.read("Box", ItemStack.CODEC).filter(box -> place >= 0 && place < loads.length).ifPresent(box -> {
                loads[place] = new Load(box);
                ContainerHelper.loadAllItems(child, loads[place].getItems());
            });
        }
    }

    /** One box and its contents. */
    private final class Load extends SimpleContainer {
        private final ItemStack box;

        private Load(ItemStack box) {
            super(SLOTS);
            this.box = box;
        }

        private BlockState block() {
            return box.getItem() instanceof BlockItem item ? item.getBlock().defaultBlockState()
                    : Blocks.AIR.defaultBlockState();
        }

        /** Barrels stand upright. */
        private BlockState shown() {
            return block().trySetValue(BlockStateProperties.FACING, net.minecraft.core.Direction.UP);
        }

        private void sound(SoundEvent sound) {
            vehicle.level().playSound(null, vehicle.getX(), vehicle.getY() + 1.8, vehicle.getZ(), sound,
                    SoundSource.BLOCKS, 0.6f, 0.95f);
        }

        /** Closes the screen of anyone looking inside once the box is gone, or has driven away. */
        @Override
        public boolean stillValid(Player player) {
            return !vehicle.isRemoved() && java.util.Arrays.asList(loads).contains(this)
                    && player.isWithinEntityInteractionRange(vehicle, REACH);
        }

        @Override
        public void startOpen(ContainerUser user) {
            sound(block().is(BlockTags.SHULKER_BOXES) ? SoundEvents.SHULKER_BOX_OPEN
                    : block().is(Blocks.BARREL) ? SoundEvents.BARREL_OPEN : SoundEvents.CHEST_OPEN);
        }

        @Override
        public void stopOpen(ContainerUser user) {
            sound(block().is(BlockTags.SHULKER_BOXES) ? SoundEvents.SHULKER_BOX_CLOSE
                    : block().is(Blocks.BARREL) ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE);
        }
    }
}
