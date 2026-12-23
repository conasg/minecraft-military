package com.conasg.modernwarfare.mc.gametest;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.blockEntity;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.loadRockets;
import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.spawnHoverTarget;

import com.conasg.modernwarfare.core.launch.LaunchGate;
import com.conasg.modernwarfare.core.terrain.FlatTerrain;
import com.conasg.modernwarfare.mc.BatteryBlock;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.LauncherBlock;
import com.conasg.modernwarfare.mc.LauncherBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.RedstoneWallTorchBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;

/** In-engine tests for what shows in a launch tube, and for the doors that cover it. */
public class LaunchTubeGameTests {

    private static final BlockPos TUBE = new BlockPos(4, 1, 6);

    private static LauncherBlockEntity loadedTube(GameTestHelper helper) {
        helper.setBlock(TUBE, ModernWarfareRegistries.LAUNCHER);
        LauncherBlockEntity tube = (LauncherBlockEntity) blockEntity(helper, TUBE);
        tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.MISSILE_ITEM));
        return tube;
    }

    private static List<CruiseMissileEntity> fire(GameTestHelper helper, LauncherBlockEntity tube) {
        List<CruiseMissileEntity> away = new ArrayList<>();
        tube.fireAt(helper.absolutePos(TUBE.offset(300, 0, 0)), missile -> {
            if (missile != null) {
                away.add(missile);
            }
        });
        return away;
    }

    private static boolean isOpen(GameTestHelper helper, BlockPos door) {
        return helper.getBlockState(door).getValue(TrapDoorBlock.OPEN);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw assertFail(message);
        }
    }

    /** What is loaded can be seen in the tube, and is gone once fired. */
    public void loadedTubeShowsItsRound(GameTestHelper helper) {
        LauncherBlockEntity tube = loadedTube(helper);
        helper.runAfterDelay(3, () -> {
            check(helper.getBlockState(TUBE).getValue(LauncherBlock.ROUND) == LauncherBlock.Round.CRUISE,
                    "the cruise missile should show");
            fire(helper, tube).forEach(CruiseMissileEntity::discard);
        });
        helper.runAfterDelay(6, () -> {
            check(helper.getBlockState(TUBE).getValue(LauncherBlock.ROUND) == LauncherBlock.Round.EMPTY,
                    "a fired tube should look empty");
            tube.magazine().setItem(0, new ItemStack(ModernWarfareRegistries.OWA_DRONE_ITEM));
        });
        helper.runAfterDelay(9, () -> {
            check(helper.getBlockState(TUBE).getValue(LauncherBlock.ROUND) == LauncherBlock.Round.DRONE,
                    "the drone should show");
            helper.succeed();
        });
    }

    /** A hatch on the tube and a plain trapdoor further up both open, the missile gets out, and both shut. */
    public void tubeWorksItsOwnDoors(GameTestHelper helper) {
        BlockPos hatch = TUBE.above();
        BlockPos trapdoor = TUBE.above(3);
        LauncherBlockEntity tube = loadedTube(helper);
        helper.setBlock(hatch, ModernWarfareRegistries.SILO_HATCH);
        helper.setBlock(trapdoor, Blocks.IRON_TRAPDOOR);
        List<CruiseMissileEntity> away = fire(helper, tube);
        check(away.isEmpty(), "must not fire into a shut hatch");
        helper.runAfterDelay(5, () -> check(isOpen(helper, hatch) && isOpen(helper, trapdoor) && tube.isLoaded(),
                "the doors should open before the missile leaves"));
        helper.runAfterDelay(35, () -> {
            check(away.size() == 1, "one missile should have left");
            CruiseMissileEntity missile = away.getFirst();
            check(missile.isAlive() && missile.getY() > helper.absolutePos(trapdoor).getY() + 2,
                    "the missile should have passed the open doors");
            missile.discard();
        });
        helper.succeedWhen(() -> check(!away.isEmpty() && !isOpen(helper, hatch) && !isOpen(helper, trapdoor),
                "waiting for the doors to shut"));
    }

    /** A hatch at the top of a shaft stops what lands on it when shut, and lets a missile by when open. */
    public void hatchAloneCoversATube(GameTestHelper helper) {
        BlockPos hatch = TUBE.above(2);
        LauncherBlockEntity tube = loadedTube(helper);
        helper.setBlock(hatch, ModernWarfareRegistries.SILO_HATCH.defaultBlockState()
                .setValue(TrapDoorBlock.HALF, Half.TOP));
        BlockPos column = helper.absolutePos(TUBE);
        LevelTerrainSampler terrain = new LevelTerrainSampler(helper.getLevel());
        check(terrain.groundHeight(column) == column.getY() + 3, "a shut hatch should be solid");
        List<CruiseMissileEntity> away = fire(helper, tube);
        check(away.isEmpty(), "must not fire into a shut hatch");
        helper.runAfterDelay(6, () -> {
            check(isOpen(helper, hatch) && away.isEmpty(), "the hatch opens first");
            check(terrain.groundHeight(column) == column.getY() + 1, "an open hatch should let a missile by");
        });
        helper.runAfterDelay(30, () -> {
            check(away.size() == 1, "one missile should have left");
            away.getFirst().discard();
            helper.succeed();
        });
    }

    /** With a block on top and nothing to move it, the tube keeps its missile. */
    public void coveredTubeHoldsFire(GameTestHelper helper) {
        LauncherBlockEntity tube = loadedTube(helper);
        helper.setBlock(TUBE.above(), Blocks.STONE);
        List<CruiseMissileEntity> away = fire(helper, tube);
        helper.runAfterDelay(LaunchGate.GIVE_UP_TICKS + 10, () -> {
            check(away.isEmpty() && tube.isLoaded(), "a covered tube must not fire");
            check(tube.doors().areStuck() && !tube.isOpening(), "it should have given up");
            helper.setBlock(TUBE.above(), Blocks.AIR);
        });
        helper.runAfterDelay(LaunchGate.GIVE_UP_TICKS + 15, () -> {
            List<CruiseMissileEntity> second = fire(helper, tube);
            check(second.size() == 1, "it should fire once uncovered");
            second.getFirst().discard();
            helper.succeed();
        });
    }

    /** The redstone way: the tube's comparator works a piston that slides the cover off and back. */
    public void comparatorSlidesTheCoverAway(GameTestHelper helper) {
        BlockPos cover = TUBE.above();
        BlockPos aside = cover.east();
        for (BlockPos floor : BlockPos.betweenClosed(TUBE.below(), TUBE.offset(2, -1, 2))) {
            helper.setBlock(floor, Blocks.STONE);
        }
        LauncherBlockEntity tube = loadedTube(helper);
        helper.setBlock(aside, Blocks.IRON_BLOCK);
        helper.setBlock(TUBE.east(2), Blocks.STONE);
        helper.setBlock(cover.east(2), Blocks.STICKY_PISTON.defaultBlockState()
                .setValue(PistonBaseBlock.FACING, Direction.WEST));
        helper.setBlock(TUBE.south(), Blocks.COMPARATOR.defaultBlockState()
                .setValue(ComparatorBlock.FACING, Direction.NORTH));
        helper.setBlock(TUBE.south(2), Blocks.STONE);
        helper.setBlock(TUBE.offset(2, 0, 1), Blocks.REDSTONE_WIRE);
        helper.setBlock(TUBE.offset(2, 0, 2), Blocks.REDSTONE_WIRE);
        helper.setBlock(TUBE.offset(1, 0, 2), Blocks.REDSTONE_WALL_TORCH.defaultBlockState()
                .setValue(RedstoneWallTorchBlock.FACING, Direction.EAST));
        List<CruiseMissileEntity> away = new ArrayList<>();
        helper.runAfterDelay(20, () -> {
            assertBlock(helper, cover, Blocks.IRON_BLOCK, "the cover should be over the tube at rest");
            away.addAll(fire(helper, tube));
            check(away.isEmpty(), "must not fire into the cover");
        });
        helper.runAfterDelay(50, () -> {
            assertBlock(helper, aside, Blocks.IRON_BLOCK, "the cover should have slid aside");
            check(!tube.isLoaded(), "the missile should have left");
        });
        helper.runAfterDelay(51, () -> helper.getLevel().getEntitiesOfClass(CruiseMissileEntity.class,
                new AABB(helper.absolutePos(TUBE)).inflate(3, 80, 3))
                .forEach(CruiseMissileEntity::discard));
        helper.runAfterDelay(140, () -> {
            assertBlock(helper, cover, Blocks.IRON_BLOCK, "the cover should slide back");
            helper.succeed();
        });
    }

    private static void assertBlock(GameTestHelper helper, BlockPos pos, Block block, String message) {
        check(helper.getBlockState(pos).is(block), message + ", found " + helper.getBlockState(pos));
    }

    /** Air defence opens its own hatch when a threat turns up. */
    public void batteryFiresThroughItsHatch(GameTestHelper helper) {
        BlockPos hatch = TUBE.above();
        helper.setBlock(TUBE.north(), ModernWarfareRegistries.RADAR);
        helper.setBlock(TUBE, ModernWarfareRegistries.BATTERY);
        helper.setBlock(hatch, ModernWarfareRegistries.SILO_HATCH);
        BatteryBlockEntity battery = (BatteryBlockEntity) blockEntity(helper, TUBE);
        loadRockets(battery, 2);
        battery.setInterceptorTerrainForTesting(new FlatTerrain(helper.absolutePos(BlockPos.ZERO).getY()));
        battery.relinkRadar();
        spawnHoverTarget(helper, new BlockPos(24, 8, 6));
        helper.succeedWhen(() -> {
            check(battery.launchCount() > 0, "waiting for the battery to fire");
            check(isOpen(helper, hatch), "the hatch should be open for the rocket");
            check(helper.getBlockState(TUBE).getValue(BatteryBlock.ROUNDS) == battery.loadedCount(),
                    "the tubes should show what is left");
        });
    }
}
