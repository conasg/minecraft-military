package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.modernwarfare.core.obstacle.TankTrap;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.Ground;
import com.conasg.modernwarfare.core.vehicle.VehicleBody;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.VehicleState;
import com.conasg.modernwarfare.core.vehicle.Water;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Reads the blocks around a vehicle into the shapes its wheels and hull can touch. */
public final class VehicleGround {

    /** Fences and the like, which a moving vehicle goes straight through. */
    public static final TagKey<Block> BREAKS = TagKey.create(Registries.BLOCK, ModernWarfare.id("vehicle_breaks"));
    /** Leaves and tall plants, which would otherwise poke through the cab. */
    public static final TagKey<Block> FLATTENS = TagKey.create(Registries.BLOCK, ModernWarfare.id("vehicle_flattens"));
    /** Mud, snow and sand. */
    public static final TagKey<Block> SOFT = TagKey.create(Registries.BLOCK, ModernWarfare.id("vehicle_soft_ground"));
    /** Tank traps, which nothing drives over or through. */
    public static final TagKey<Block> STOPS = TagKey.create(Registries.BLOCK, ModernWarfare.id("vehicle_stops"));
    private static final VoxelShape TRAP = Shapes.box(0.5 - TankTrap.HALF_TO_VEHICLES, 0, 0.5 - TankTrap.HALF_TO_VEHICLES,
            0.5 + TankTrap.HALF_TO_VEHICLES, TankTrap.HEIGHT_TO_VEHICLES, 0.5 + TankTrap.HALF_TO_VEHICLES);
    /** Fast enough to break a fence, blocks per second. */
    public static final double BREAKING_SPEED = 2.0;

    /** Slower than this and with nobody pushing on, a tank leans on a tree without felling it. */
    private static final double LEANING = 0.5;

    /** Over more columns of blocks than this, only those near the hull itself are looked at. */
    private static final int WIDE = 400;
    private static final double SOFT_GRIP = 0.7;
    private static final double ICE_GRIP = 0.3;
    /** The height of the waves in fair weather, in blocks. */
    private static final double SEA = 0.05;
    private static final double INLAND = 0.02;

    private VehicleGround() {
    }

    /** Whether trees give way to a vehicle now. One heavy enough need not be moving, only trying to. */
    static boolean isFelling(VehicleSpec spec, VehicleState state) {
        return spec.fellsTrees() && (state.velocity().length() > LEANING || Math.abs(state.throttle()) > 0.1);
    }

    /** Whether nothing at all is as high as this, which is far quicker to find out than what is around it. */
    static boolean isHighUp(Level level, VehicleSpec spec, VehicleState state) {
        Box hull = VehicleBody.worldBounds(state.rotation(), state.position(), spec.bounds()).grow(4 + state.velocity().length() * 0.05);
        for (int x = (int) Math.floor(hull.minX()) >> 4; x <= (int) Math.floor(hull.maxX()) >> 4; x++) {
            for (int z = (int) Math.floor(hull.minZ()) >> 4; z <= (int) Math.floor(hull.maxZ()) >> 4; z++) {
                if (!LoadedLand.has(level, x, z)) {
                    continue;
                }
                var chunk = level.getChunk(x, z);
                int top = chunk.getHighestFilledSectionIndex();
                if (top >= 0 && hull.minY() < net.minecraft.core.SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(top)) + 16) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Null if part of it is not loaded, in which case the vehicle should wait. */
    @Nullable
    public static Ground around(Level level, VehicleSpec spec, VehicleState state) {
        return around(level, spec, state, null);
    }

    /** @param ramming what it breaks through, for one heavy enough */
    @Nullable
    static Ground around(Level level, VehicleSpec spec, VehicleState state, @Nullable Ramming ramming) {
        Box hull = VehicleBody.worldBounds(state.rotation(), state.position(), spec.bounds());
        // As far ahead as it can get in this tick, or something fast would be inside a wall before it knew of it
        double ax = state.velocity().x() * 0.05;
        double ay = state.velocity().y() * 0.05;
        double az = state.velocity().z() * 0.05;
        int x0 = (int) Math.floor(hull.minX() - 1.8 + Math.min(0, ax));
        int y0 = Math.max((int) Math.floor(hull.minY() - 2.0 + Math.min(0, ay)), level.getMinY());
        int z0 = (int) Math.floor(hull.minZ() - 1.8 + Math.min(0, az));
        int x1 = (int) Math.floor(hull.maxX() + 1.8 + Math.max(0, ax));
        int y1 = Math.min((int) Math.floor(hull.maxY() + 1.0 + Math.max(0, ay)), level.getMaxY());
        int z1 = (int) Math.floor(hull.maxZ() + 1.8 + Math.max(0, az));
        if (!level.hasChunksAt(x0, z0, x1, z1)) {
            return null;
        }
        List<Box> near = nx(x0, x1) * nx(z0, z1) > WIDE ? pieces(spec, state, ax, ay, az) : null;
        boolean breaking = state.velocity().length() > BREAKING_SPEED;
        boolean felling = isFelling(spec, state);
        int nx = nx(x0, x1);
        int nz = nx(z0, z1);
        // Shapes of three layers at a time, so that each block can ask about the ones beside and above it.
        VoxelShape[] below = null;
        VoxelShape[] here = layer(level, near, x0, y0, z0, nx, nz, breaking, felling, !spec.flies(), state, ramming);
        List<Box> boxes = new ArrayList<>();
        List<Boolean> open = new ArrayList<>();
        for (int y = y0; y <= y1; y++) {
            VoxelShape[] above = layer(level, near, x0, y + 1, z0, nx, nz, breaking, felling, !spec.flies(), state, ramming);
            for (int i = 0; i < here.length; i++) {
                VoxelShape shape = here[i];
                if (shape.isEmpty() || isBuried(below, here, above, i, nx, nz)) {
                    continue;
                }
                boolean roofed = !above[i].isEmpty() && above[i].min(net.minecraft.core.Direction.Axis.Y) < 0.01;
                for (AABB b : shape.toAabbs()) {
                    int x = x0 + i % nx;
                    int z = z0 + i / nx;
                    boxes.add(new Box(x + b.minX, y + b.minY, z + b.minZ, x + b.maxX, y + b.maxY, z + b.maxZ));
                    open.add(!(roofed && b.maxY > 0.99) && isTop(shape, b));
                }
            }
            below = here;
            here = above;
        }
        boolean[] tops = new boolean[open.size()];
        for (int i = 0; i < tops.length; i++) {
            tops[i] = open.get(i);
        }
        BlockPos middle = BlockPos.containing(state.position().x(), state.position().y() + 0.2, state.position().z());
        Ground ground = VehicleHold.withFloors(level, spec, state, hull, new Ground(boxes, tops, grip(level, middle), waterLevel(level, middle)));
        return spec.boat().isEmpty() ? ground : ground.with(surface(level, x0, y0, z0, nx, y1, nz));
    }

    /** The top of the water in each column of blocks. Where a boat is, the highest water is what it floats on. */
    private static Water surface(Level level, int x0, int y0, int z0, int nx, int y1, int nz) {
        double[] tops = new double[nx * nz];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int i = 0; i < tops.length; i++) {
            tops[i] = Double.NEGATIVE_INFINITY;
            for (int y = y1; y >= y0; y--) {
                FluidState fluid = level.getFluidState(at.set(x0 + i % nx, y, z0 + i / nx));
                if (fluid.is(FluidTags.WATER)) {
                    tops[i] = y + fluid.getHeight(level, at);
                    break;
                }
            }
        }
        return (x, z) -> {
            int column = Math.clamp((int) Math.floor(x) - x0, 0, nx - 1) + nx * Math.clamp((int) Math.floor(z) - z0, 0, nz - 1);
            return tops[column];
        };
    }

    /** How rough the water is for a boat out there: the sea more than a pond, and more in bad weather. */
    static double roughness(Level level, BlockPos at) {
        double calm = level.getBiome(at).is(BiomeTags.IS_OCEAN) ? SEA : INLAND;
        return calm * (1 + 0.8 * level.getRainLevel(1) + 1.2 * level.getThunderLevel(1));
    }

    private static int nx(int from, int to) {
        return to - from + 1;
    }

    /** The room around each piece of a large hull. Most of the box around a whole plane is air beside its fuselage. */
    private static List<Box> pieces(VehicleSpec spec, VehicleState state, double ax, double ay, double az) {
        List<Box> all = new ArrayList<>();
        for (Box piece : spec.hull()) {
            Box b = VehicleBody.worldBounds(state.rotation(), state.position(), piece);
            all.add(new Box(b.minX() - 1.8 + Math.min(0, ax), b.minY() - 2.0 + Math.min(0, ay), b.minZ() - 1.8 + Math.min(0, az),
                    b.maxX() + 1.8 + Math.max(0, ax), b.maxY() + 2.0 + Math.max(0, ay), b.maxZ() + 1.8 + Math.max(0, az)));
        }
        return all;
    }

    /** Which blocks of a layer matter. */
    private static boolean[] wanted(@Nullable List<Box> near, int x0, int y, int z0, int nx, int nz) {
        boolean[] wanted = new boolean[nx * nz];
        if (near == null) {
            java.util.Arrays.fill(wanted, true);
            return wanted;
        }
        for (Box b : near) {
            if (y + 1 < b.minY() || y > b.maxY()) {
                continue;
            }
            int toX = Math.min(nx - 1, (int) Math.floor(b.maxX()) - x0);
            int toZ = Math.min(nz - 1, (int) Math.floor(b.maxZ()) - z0);
            for (int z = Math.max(0, (int) Math.floor(b.minZ()) - z0); z <= toZ; z++) {
                for (int x = Math.max(0, (int) Math.floor(b.minX()) - x0); x <= toX; x++) {
                    wanted[z * nx + x] = true;
                }
            }
        }
        return wanted;
    }

    private static VoxelShape[] layer(Level level, @Nullable List<Box> near, int x0, int y, int z0, int nx, int nz, boolean breaking, boolean felling,
                                      boolean drives, VehicleState state, @Nullable Ramming ramming) {
        VoxelShape[] shapes = new VoxelShape[nx * nz];
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean[] wanted = wanted(near, x0, y, z0, nx, nz);
        for (int i = 0; i < shapes.length; i++) {
            if (!wanted[i]) {
                shapes[i] = Shapes.empty();
                continue;
            }
            BlockState block = level.getBlockState(at.set(x0 + i % nx, y, z0 + i / nx));
            shapes[i] = block.is(FLATTENS) || (breaking && block.is(BREAKS))
                    || (felling && block.is(BlockTags.LOGS) && Trees.isTree(level, at))
                    || (ramming != null && ramming.gives(level, at, block, state) != null)
                    ? Shapes.empty() : drives && block.is(STOPS) ? TRAP : block.getCollisionShape(level, at);
        }
        return shapes;
    }

    /** Whether it has solid blocks above and on every side, so that nothing could touch it. */
    private static boolean isBuried(VoxelShape @Nullable [] below, VoxelShape[] here, VoxelShape[] above, int i,
                                    int nx, int nz) {
        int x = i % nx;
        int z = i / nx;
        return isFull(above[i]) && (below == null || isFull(below[i]))
                && (x == 0 || isFull(here[i - 1])) && (x == nx - 1 || isFull(here[i + 1]))
                && (z == 0 || isFull(here[i - nx])) && (z == nz - 1 || isFull(here[i + nx]));
    }

    private static boolean isFull(VoxelShape shape) {
        return Block.isShapeFullBlock(shape);
    }

    /** Whether nothing else in the same block sits on this piece, as the back of a stair does on its foot. */
    private static boolean isTop(VoxelShape shape, AABB piece) {
        double x = (piece.minX + piece.maxX) / 2;
        double z = (piece.minZ + piece.maxZ) / 2;
        for (AABB o : shape.toAabbs()) {
            if (o.minY >= piece.maxY - 0.01 && x > o.minX && x < o.maxX && z > o.minZ && z < o.maxZ) {
                return false;
            }
        }
        return true;
    }

    private static double grip(Level level, BlockPos at) {
        for (BlockPos pos : List.of(at, at.below())) {
            BlockState block = level.getBlockState(pos);
            if (block.is(SOFT)) {
                return SOFT_GRIP;
            }
            if (block.getBlock().getFriction() > 0.9f) {
                return ICE_GRIP;
            }
        }
        return 1.0;
    }

    private static double waterLevel(Level level, BlockPos from) {
        double surface = Double.NEGATIVE_INFINITY;
        for (int up = 0; up < 5; up++) {
            BlockPos at = from.above(up);
            FluidState fluid = level.getFluidState(at);
            if (!fluid.is(FluidTags.WATER)) {
                break;
            }
            surface = at.getY() + fluid.getHeight(level, at);
        }
        return surface;
    }
}
