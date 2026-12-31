package com.conasg.modernengineering.mc.gametest;

import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.NetworkDeviceSnapshot;
import com.conasg.modernengineering.core.BlockCoord;
import com.conasg.modernengineering.core.CableEndpoint;
import com.conasg.modernengineering.core.CableTension;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.core.Vec3d;
import com.conasg.modernengineering.mc.BatteryBankBlockEntity;
import com.conasg.modernengineering.mc.BlastDoorBlockEntity;
import com.conasg.modernengineering.mc.BreakerPanelBlock;
import com.conasg.modernengineering.mc.CableWorldManager;
import com.conasg.modernengineering.mc.CoalGeneratorBlockEntity;
import com.conasg.modernengineering.mc.DieselGeneratorBlockEntity;
import com.conasg.modernengineering.mc.JerrycanItem;
import com.conasg.modernengineering.mc.LongRangeAntennaBlock;
import com.conasg.modernengineering.mc.ModernEngineering;
import com.conasg.modernengineering.mc.ModernEngineeringRegistries;
import com.conasg.modernengineering.mc.industrial.CrusherBlockEntity;
import com.conasg.modernengineering.mc.industrial.EngineeringMaterials;
import com.conasg.modernengineering.mc.industrial.RefineryBlockEntity;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Headless in-engine Fabric GameTests for {@code :modern-engineering:fabric}.
 */
public final class ModernEngineeringGameTests {

    private ModernEngineeringGameTests() {}

    public static void register() {
        reg("refinery_feeds_a_diesel_generator_by_hopper",
                ModernEngineeringGameTests::refineryFeedsADieselGeneratorByHopper);
        reg("coal_generator_charges_battery_over_cable_and_breaker_isolates",
                ModernEngineeringGameTests::coalGeneratorChargesBatteryOverCableAndBreakerIsolates);
        reg("cable_blast_severing_breaks_data_circuit",
                ModernEngineeringGameTests::cableBlastSeveringBreaksDataCircuit);
        reg("vlan_and_key_isolation_filters_network_devices",
                ModernEngineeringGameTests::vlanAndKeyIsolationFiltersNetworkDevices);
        reg("industrial_crusher_processes_ore_with_power",
                ModernEngineeringGameTests::industrialCrusherProcessesOreWithPower);
        reg("pin_blast_door_enforces_pin_and_authorized_switches",
                ModernEngineeringGameTests::pinBlastDoorEnforcesPinAndAuthorizedSwitches);
        reg("emp_pulse_drains_battery_trips_breaker_and_disables_generator",
                ModernEngineeringGameTests::empPulseDrainsBatteryTripsBreakerAndDisablesGenerator);
        reg("long_antenna_drops_one_item", ModernEngineeringGameTests::longAntennaDropsOneItem);
        reg("blast_doors_drop_one_item", ModernEngineeringGameTests::blastDoorsDropOneItem);
        reg("explosions_can_destroy_what_a_block_drops",
                ModernEngineeringGameTests::explosionsCanDestroyWhatABlockDrops);
    }

    private static void reg(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, ModernEngineering.id(name), test);
    }

    /** Coal and crops become diesel, a can fills, and a hopper carries it to the generator and never takes it early. */
    private static void refineryFeedsADieselGeneratorByHopper(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos refineryPos = helper.absolutePos(new BlockPos(2, 4, 2));
        BlockPos hopperPos = refineryPos.below();
        BlockPos generatorPos = hopperPos.east();
        level.setBlock(refineryPos, ModernEngineeringRegistries.FUEL_REFINERY.defaultBlockState(), 3);
        level.setBlock(generatorPos, ModernEngineeringRegistries.DIESEL_GENERATOR.defaultBlockState(), 3);
        level.setBlock(hopperPos, Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.EAST), 3);
        if (!(level.getBlockEntity(refineryPos) instanceof RefineryBlockEntity refinery)
                || !(level.getBlockEntity(generatorPos) instanceof DieselGeneratorBlockEntity generator)) {
            throw fail("Missing refinery or generator block entity");
        }
        refinery.setItem(0, new ItemStack(Items.COAL));
        for (int i = 0; i < Diesel.BATCH_TICKS; i++) {
            refinery.tickServer(level, refinery.getBlockState());
        }
        if (refinery.tank().litres() != 0) {
            throw fail("A refinery without power made " + refinery.tank().litres() + " L");
        }
        try (Transaction tx = Transaction.openOuter()) {
            for (int i = 0; i < 40; i++) {
                refinery.getEnergy().insert(512, tx);
            }
            tx.commit();
        }
        runOneBatch(refinery, level);
        if (refinery.tank().litres() != Diesel.LITRES_PER_COAL || !refinery.getItem(0).isEmpty()) {
            throw fail("One coal should make " + Diesel.LITRES_PER_COAL + " L, not " + refinery.tank().litres());
        }
        refinery.setItem(0, new ItemStack(Items.WHEAT, Diesel.CROPS_PER_LITRE + 1));
        runOneBatch(refinery, level);
        runOneBatch(refinery, level);
        if (refinery.tank().litres() != Diesel.LITRES_PER_COAL + 1 || refinery.getItem(0).getCount() != 1) {
            throw fail("Four crops should make one litre and the fifth should wait");
        }
        refinery.setItem(RefineryBlockEntity.CAN_SLOT, new ItemStack(ModernEngineeringRegistries.JERRYCAN));
        helper.runAfterDelay(30, () -> {
            if (JerrycanItem.litres(refinery.getItem(RefineryBlockEntity.CAN_SLOT)) != 3) {
                throw fail("The can should hold the 3 L there were, and still be in the refinery");
            }
            refinery.tank().fill(Diesel.JERRYCAN_LITRES);
        });
        helper.runAfterDelay(90, () -> {
            int litres = generator.tank().litres();
            if (!refinery.getItem(RefineryBlockEntity.CAN_SLOT).isEmpty() || litres < Diesel.JERRYCAN_LITRES - 2) {
                throw fail("The full can should have gone through the hopper: the generator has " + litres + " L");
            }
            if (!generator.isBurning() || generator.energyStored() < Diesel.GENERATOR_POWER * 5
                    || !ModernEngineeringRegistries.JERRYCAN.equals(generator.fuelContainer().getItem(0).getItem())) {
                throw fail("The generator should be running, with the empty can waiting: " + generator.powerStatusDetail());
            }
            helper.succeed();
        });
    }

    private static void runOneBatch(RefineryBlockEntity refinery, ServerLevel level) {
        for (int i = 0; i < Diesel.BATCH_TICKS; i++) {
            refinery.tickServer(level, refinery.getBlockState());
        }
    }

    /**
     * Verifies a burning Coal Generator charges a Battery Bank across physical cables through a
     * closed Breaker Panel, and opening the Breaker Panel isolates power flow immediately.
     */
    private static void coalGeneratorChargesBatteryOverCableAndBreakerIsolates(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos genPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos breakerPos = helper.absolutePos(new BlockPos(4, 2, 1));
        BlockPos batPos = helper.absolutePos(new BlockPos(7, 2, 1));

        level.setBlock(genPos, ModernEngineeringRegistries.COAL_GENERATOR.defaultBlockState(), 3);
        level.setBlock(breakerPos, ModernEngineeringRegistries.BREAKER_PANEL.defaultBlockState()
                .setValue(BreakerPanelBlock.CLOSED, true), 3);
        level.setBlock(batPos, ModernEngineeringRegistries.BATTERY_BANK.defaultBlockState(), 3);

        CoalGeneratorBlockEntity gen = (CoalGeneratorBlockEntity) level.getBlockEntity(genPos);
        BatteryBankBlockEntity bat = (BatteryBankBlockEntity) level.getBlockEntity(batPos);
        if (gen == null || bat == null) {
            throw fail("Missing generator or battery block entity");
        }
        gen.fuelContainer().setItem(0, new ItemStack(Items.COAL, 4));
        // Wire Generator -> Breaker LINE (upper terminal) and Breaker LOAD (lower terminal) -> Battery
        BlockState breakerState = level.getBlockState(breakerPos);
        double cableR = CableType.COMBINED.spec().radius();
        Vec3d linePt = BreakerPanelBlock.attachmentPoint(breakerPos, breakerState,
                new net.minecraft.world.phys.Vec3(breakerPos.getX() + 0.5, breakerPos.getY() + 0.85, breakerPos.getZ() + 0.5),
                cableR);
        Vec3d loadPt = BreakerPanelBlock.attachmentPoint(breakerPos, breakerState,
                new net.minecraft.world.phys.Vec3(breakerPos.getX() + 0.5, breakerPos.getY() + 0.15, breakerPos.getZ() + 0.5),
                cableR);
        CableWorldManager mgr = CableWorldManager.get(level);
        mgr.placeCable(level, CableType.COMBINED,
                CableEndpoint.pinned(new BlockCoord(genPos.getX(), genPos.getY(), genPos.getZ()),
                        new Vec3d(genPos.getX() + 0.5, genPos.getY() + 1.0 + cableR, genPos.getZ() + 0.5), Vec3d.UP),
                CableEndpoint.pinned(new BlockCoord(breakerPos.getX(), breakerPos.getY(), breakerPos.getZ()),
                        linePt, Vec3d.UP),
                CableTension.NORMAL);
        mgr.placeCable(level, CableType.COMBINED,
                CableEndpoint.pinned(new BlockCoord(breakerPos.getX(), breakerPos.getY(), breakerPos.getZ()),
                        loadPt, Vec3d.UP),
                CableEndpoint.pinned(new BlockCoord(batPos.getX(), batPos.getY(), batPos.getZ()),
                        new Vec3d(batPos.getX() + 0.5, batPos.getY() + 1.0 + cableR, batPos.getZ() + 0.5), Vec3d.UP),
                CableTension.NORMAL);

        helper.runAfterDelay(25, () -> {
            long charged = bat.storedEnergy();
            if (charged <= 0L) {
                throw fail("Expected Battery Bank to charge through closed Breaker Panel, stored=" + charged);
            }
            // Open the breaker and verify power stops flowing
            BlockState openState = level.getBlockState(breakerPos).setValue(BreakerPanelBlock.CLOSED, false);
            level.setBlock(breakerPos, openState, 3);

            helper.runAfterDelay(25, () -> {
                long snap = bat.storedEnergy();
                helper.runAfterDelay(15, () -> {
                    long after = bat.storedEnergy();
                    if (after > snap) {
                        throw fail("Expected open Breaker Panel to block energy transfer (snap=" + snap + ", after=" + after + ")");
                    }
                    helper.succeed();
                });
            });
        });
    }

    /**
     * Verifies a physical cable carries Data connectivity between two devices and that blast
     * severing snaps the span and severs the data link.
     */
    private static void cableBlastSeveringBreaksDataCircuit(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos batPos = helper.absolutePos(new BlockPos(7, 2, 1));

        level.setBlock(monPos, ModernEngineeringRegistries.NETWORK_MONITOR.defaultBlockState(), 3);
        level.setBlock(batPos, ModernEngineeringRegistries.BATTERY_BANK.defaultBlockState(), 3);
        EngineeringNetworkApi.connectBlocks(level, monPos, batPos, CableType.COMBINED);

        List<NetworkDeviceSnapshot> before = EngineeringNetworkApi.queryDevices(level, monPos, NetworkIdentity.OPEN);
        boolean seesBat = before.stream().anyMatch(d -> d.pos().equals(batPos));
        if (!seesBat) {
            throw fail("Expected monitor to discover wired Battery Bank before severing");
        }

        Vec3d midpoint = new Vec3d(
                (monPos.getX() + batPos.getX()) * 0.5 + 0.5,
                monPos.getY() + 1.0,
                monPos.getZ() + 0.5);
        int snapped = EngineeringNetworkApi.severCablesInSphere(level, midpoint, 3.0);
        if (snapped < 1) {
            throw fail("Expected severCablesInSphere at midpoint to snap >=1 cable, got " + snapped);
        }

        List<NetworkDeviceSnapshot> after = EngineeringNetworkApi.queryDevices(level, monPos, NetworkIdentity.OPEN);
        boolean stillSees = after.stream().anyMatch(d -> d.pos().equals(batPos));
        if (stillSees) {
            throw fail("Expected Battery Bank to be unreachable after cable was severed");
        }
        helper.succeed();
    }

    /**
     * Verifies named VLANs and Network Keys isolate devices sharing the same physical cable bus.
     */
    private static void vlanAndKeyIsolationFiltersNetworkDevices(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos monPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos bankA = helper.absolutePos(new BlockPos(4, 2, 1));
        BlockPos bankB = helper.absolutePos(new BlockPos(7, 2, 1));

        level.setBlock(monPos, ModernEngineeringRegistries.NETWORK_MONITOR.defaultBlockState(), 3);
        level.setBlock(bankA, ModernEngineeringRegistries.BATTERY_BANK.defaultBlockState(), 3);
        level.setBlock(bankB, ModernEngineeringRegistries.BATTERY_BANK.defaultBlockState(), 3);

        EngineeringNetworkApi.connectBlocks(level, monPos, bankA, CableType.COMBINED);
        EngineeringNetworkApi.connectBlocks(level, bankA, bankB, CableType.COMBINED);

        NetworkIdentity opsId = new NetworkIdentity("OPS", "alpha-key");
        NetworkIdentity logId = new NetworkIdentity("LOGISTICS", "beta-key");
        EngineeringNetworkApi.setDeviceIdentity(level, bankA, opsId);
        EngineeringNetworkApi.setDeviceIdentity(level, bankB, logId);

        List<NetworkDeviceSnapshot> opsView = EngineeringNetworkApi.queryDevices(level, monPos, opsId);
        boolean seesA = opsView.stream().anyMatch(d -> d.pos().equals(bankA));
        boolean seesB = opsView.stream().anyMatch(d -> d.pos().equals(bankB));
        if (!seesA || seesB) {
            throw fail("Expected OPS identity to see bankA only (seesA=" + seesA + ", seesB=" + seesB + ")");
        }
        helper.succeed();
    }

    /**
     * Places an Industrial Crusher wired to a burning Coal Generator, loads Uranium Ore, and
     * verifies the Crusher processes it into Crushed Uranium Ore.
     */
    private static void industrialCrusherProcessesOreWithPower(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos genPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos crusherPos = helper.absolutePos(new BlockPos(2, 2, 1));

        level.setBlock(genPos, ModernEngineeringRegistries.COAL_GENERATOR.defaultBlockState(), 3);
        level.setBlock(crusherPos, ModernEngineeringRegistries.CRUSHER.defaultBlockState(), 3);

        CoalGeneratorBlockEntity gen = (CoalGeneratorBlockEntity) level.getBlockEntity(genPos);
        CrusherBlockEntity crusher = (CrusherBlockEntity) level.getBlockEntity(crusherPos);
        if (gen == null || crusher == null) {
            throw fail("Missing generator or crusher block entity");
        }
        gen.fuelContainer().setItem(0, new ItemStack(Items.COAL, 4));
        crusher.setItem(0, new ItemStack(EngineeringMaterials.URANIUM_ORE_ITEM, 1));

        helper.succeedWhen(() -> {
            ItemStack out = crusher.getItem(1);
            if (!out.is(EngineeringMaterials.CRUSHED_URANIUM) || out.getCount() < 1) {
                throw fail("Waiting for Crusher to output Crushed Uranium (stored="
                        + crusher.energyStored() + " E, out=" + out + ")");
            }
        });
    }

    /**
     * Verifies PIN-locked Blast Door authentication, rejection of invalid PINs, and locking out
     * unauthorized remote Wall Switch pairing while the door is closed and armed.
     */
    private static void pinBlastDoorEnforcesPinAndAuthorizedSwitches(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos doorPos = helper.absolutePos(new BlockPos(2, 2, 2));
        BlockPos switchPos = helper.absolutePos(new BlockPos(4, 2, 2));

        level.setBlock(doorPos, ModernEngineeringRegistries.BLAST_DOOR.defaultBlockState(), 3);
        level.setBlock(switchPos, ModernEngineeringRegistries.LIGHT_SWITCH.defaultBlockState(), 3);

        BlastDoorBlockEntity door = (BlastDoorBlockEntity) level.getBlockEntity(doorPos);
        if (door == null) {
            throw fail("Missing BlastDoorBlockEntity");
        }
        if (!door.setPin(level, "4242")) {
            throw fail("Expected valid 4-digit PIN '4242' to be accepted while unlocked");
        }
        door.setOpen(level, false);
        if (!door.isLockedForWiring()) {
            throw fail("Expected closed PIN-armed door to report isLockedForWiring=true");
        }
        if (door.verifyPin("9999")) {
            throw fail("Expected wrong PIN '9999' to fail verification");
        }
        if (door.authorizeSwitch(switchPos)) {
            throw fail("Expected remote switch pairing to be rejected while Blast Door is locked");
        }
        if (!door.verifyPin("4242")) {
            throw fail("Expected correct PIN '4242' to pass verification");
        }
        door.setOpen(level, true);
        if (!door.authorizeSwitch(switchPos) || !door.isSwitchAuthorized(level, switchPos)) {
            throw fail("Expected remote switch authorization to succeed while Blast Door is open");
        }
        helper.succeed();
    }

    /**
     * Verifies an EMP pulse drains nearby Battery Banks to 0 E, trips closed Breaker Panels to
     * OPEN, and disables active Coal Generators.
     */
    private static void empPulseDrainsBatteryTripsBreakerAndDisablesGenerator(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos genPos = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos batPos = helper.absolutePos(new BlockPos(2, 2, 1));
        BlockPos breakerPos = helper.absolutePos(new BlockPos(4, 2, 1));

        level.setBlock(genPos, ModernEngineeringRegistries.COAL_GENERATOR.defaultBlockState(), 3);
        level.setBlock(batPos, ModernEngineeringRegistries.BATTERY_BANK.defaultBlockState(), 3);
        level.setBlock(breakerPos, ModernEngineeringRegistries.BREAKER_PANEL.defaultBlockState()
                .setValue(BreakerPanelBlock.CLOSED, true), 3);

        CoalGeneratorBlockEntity gen = (CoalGeneratorBlockEntity) level.getBlockEntity(genPos);
        BatteryBankBlockEntity bat = (BatteryBankBlockEntity) level.getBlockEntity(batPos);
        if (gen == null || bat == null) {
            throw fail("Missing generator or battery block entity");
        }
        gen.fuelContainer().setItem(0, new ItemStack(Items.COAL, 2));

        helper.runAfterDelay(20, () -> {
            if (bat.storedEnergy() <= 0L) {
                throw fail("Expected Battery Bank to accumulate charge before EMP");
            }
            int affected = EngineeringNetworkApi.applyEmpPulse(level, batPos, 24.0, 200);
            if (affected < 3) {
                throw fail("Expected EMP pulse to affect >=3 devices, got " + affected);
            }
            if (bat.storedEnergy() != 0L) {
                throw fail("Expected EMP to drain Battery Bank to 0 E, got " + bat.storedEnergy());
            }
            if (level.getBlockState(breakerPos).getValue(BreakerPanelBlock.CLOSED)) {
                throw fail("Expected EMP to trip Breaker Panel to OPEN");
            }
            if (!gen.isEmpDisabled()) {
                throw fail("Expected EMP to disable Coal Generator");
            }
            helper.succeed();
        });
    }

    /** Whichever part a player breaks gives the antenna back once, and so do all three parts broken one by one. */
    @SuppressWarnings("removal")
    private static void longAntennaDropsOneItem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = helper.absolutePos(new BlockPos(2, 2, 2));
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(base.getX() + 2.5, base.getY(), base.getZ() + 0.5);
        for (LongRangeAntennaBlock.MastPart part : LongRangeAntennaBlock.MastPart.values()) {
            for (GameType mode : List.of(GameType.SURVIVAL, GameType.CREATIVE)) {
                player.setGameMode(mode);
                raiseAntenna(level, base);
                player.gameMode.destroyBlock(base.above(part.ordinal()));
                int dropped = takeItems(level, base, ModernEngineeringRegistries.LONG_ANTENNA_ITEM);
                int expected = mode == GameType.SURVIVAL ? 1 : 0;
                if (dropped != expected) {
                    throw fail("Breaking the " + part.getSerializedName() + " in " + mode.getName()
                            + " mode should drop " + expected + ", not " + dropped);
                }
                for (int y = 0; y < 3; y++) {
                    if (!level.getBlockState(base.above(y)).isAir()) {
                        throw fail("Breaking the " + part.getSerializedName() + " should remove the whole antenna");
                    }
                }
            }
        }
        player.discard();
        raiseAntenna(level, base);
        for (int y = 0; y < 3; y++) {
            level.destroyBlock(base.above(y), true);
        }
        int dropped = takeItems(level, base, ModernEngineeringRegistries.LONG_ANTENNA_ITEM);
        if (dropped != 1) {
            throw fail("Three parts broken one by one should drop 1, not " + dropped);
        }
        helper.succeed();
    }

    private static void raiseAntenna(ServerLevel level, BlockPos base) {
        for (LongRangeAntennaBlock.MastPart part : LongRangeAntennaBlock.MastPart.values()) {
            level.setBlock(base.above(part.ordinal()), ModernEngineeringRegistries.LONG_ANTENNA.defaultBlockState()
                    .setValue(LongRangeAntennaBlock.PART, part), 3);
        }
    }

    /** Counts how many of an item lie about, and takes them away. */
    private static int takeItems(ServerLevel level, BlockPos around, Item kind) {
        int count = 0;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(around).inflate(4))) {
            if (item.getItem().is(kind)) {
                count += item.getItem().getCount();
                item.discard();
            }
        }
        return count;
    }

    /** Whichever part a player breaks gives the door back once, and so do all its parts broken one by one. */
    @SuppressWarnings("removal")
    private static void blastDoorsDropOneItem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos master = helper.absolutePos(new BlockPos(4, 2, 4));
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setPos(master.getX() + 2.5, master.getY(), master.getZ() + 2.5);
        for (Block door : List.of(ModernEngineeringRegistries.BLAST_DOOR, ModernEngineeringRegistries.HEAVY_BLAST_DOOR)) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                int parts = hangDoor(level, master, door, facing).size();
                for (int part = 0; part < parts; part++) {
                    String which = "part " + part + " of " + door + " facing " + facing;
                    expectDoors(level, master, door, facing, part, player, GameType.SURVIVAL,
                            new ItemStack(Items.NETHERITE_PICKAXE), 1, which + " with a pickaxe");
                    expectDoors(level, master, door, facing, part, player, GameType.SURVIVAL,
                            ItemStack.EMPTY, 0, which + " by hand");
                    expectDoors(level, master, door, facing, part, player, GameType.CREATIVE,
                            new ItemStack(Items.NETHERITE_PICKAXE), 0, which + " in creative mode");
                }
                for (BlockPos pos : hangDoor(level, master, door, facing)) {
                    level.destroyBlock(pos, true);
                }
                int dropped = takeItems(level, master, door.asItem());
                if (dropped != 1) {
                    throw fail("All parts of " + door + " broken one by one should drop 1, not " + dropped);
                }
            }
        }
        player.discard();
        helper.succeed();
    }

    private static void expectDoors(ServerLevel level, BlockPos master, Block door, Direction facing, int part,
                                    ServerPlayer player, GameType mode, ItemStack tool, int expected, String which) {
        List<BlockPos> parts = hangDoor(level, master, door, facing);
        player.setGameMode(mode);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.gameMode.destroyBlock(parts.get(part));
        int dropped = takeItems(level, master, door.asItem());
        if (dropped != expected) {
            throw fail("Breaking " + which + " should drop " + expected + ", not " + dropped);
        }
        for (BlockPos pos : parts) {
            if (!level.getBlockState(pos).isAir()) {
                throw fail("Breaking " + which + " should remove the whole door");
            }
        }
    }

    /** Puts up a whole door and says where its parts are. */
    private static List<BlockPos> hangDoor(ServerLevel level, BlockPos master, Block door, Direction facing) {
        BlockState state = door.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing);
        level.setBlock(master, state, 3);
        door.setPlacedBy(level, master, state, null, new ItemStack(door));
        List<BlockPos> parts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(master.offset(-1, 0, -1), master.offset(1, 2, 1))) {
            if (level.getBlockState(pos).is(door)) {
                parts.add(pos.immutable());
            }
        }
        int expected = door == ModernEngineeringRegistries.BLAST_DOOR ? 2 : 9;
        if (parts.size() != expected) {
            throw fail(door + " should have " + expected + " parts, not " + parts.size());
        }
        return parts;
    }

    /** As with the game's own blocks: in an explosion of radius 4 about one in four is left. */
    private static void explosionsCanDestroyWhatABlockDrops(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockState state = ModernEngineeringRegistries.STEEL_TRUSS.defaultBlockState();
        Vec3 where = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        int left = 0;
        for (int i = 0; i < 400; i++) {
            left += state.getDrops(new LootParams.Builder(level)
                    .withParameter(LootContextParams.ORIGIN, where)
                    .withParameter(LootContextParams.TOOL, ItemStack.EMPTY)
                    .withParameter(LootContextParams.EXPLOSION_RADIUS, 4.0f)).size();
        }
        if (left < 40 || left > 200) {
            throw fail("About 100 of 400 blocks should be left by an explosion, not " + left);
        }
        helper.succeed();
    }

    private static GameTestAssertException fail(String msg) {
        return new GameTestAssertException(Component.literal(msg), 0);
    }
}
