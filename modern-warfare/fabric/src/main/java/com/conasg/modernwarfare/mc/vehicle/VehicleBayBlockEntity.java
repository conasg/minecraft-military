package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.PowerTelemetry;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernwarfare.core.vehicle.Blueprint;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.core.vehicle.BuildJob;
import com.conasg.modernwarfare.core.vehicle.BuildJob.Snag;
import com.conasg.modernwarfare.core.vehicle.BuildZone;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import net.fabricmc.fabric.api.menu.v1.ExtendedMenuProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import team.reborn.energy.api.EnergyStorage;

/**
 * Builds a vehicle in the marked zone out of materials in its store. The rules are in {@link BuildJob} and
 * {@link BuildZone}; this looks after the world, the power and the store.
 */
public final class VehicleBayBlockEntity extends WireTerminalBlockEntity
        implements ExtendedMenuProvider<BlockPos>, PowerTelemetry {

    public static final int SLOTS = 18;
    public static final int ENERGY_CAPACITY = 8_000;
    private static final int MOST_POWER_IN = 256;
    private static final int CHECK_INTERVAL = 5;
    private static final int SYNC_INTERVAL = 20;
    private static final int TICKS_IN_HAND = 20;
    /** Lowest and highest points of the welding, in blocks above the ground. */
    private static final double WELD_FROM = 0.3;
    private static final double WELD_TO = 2.5;

    private static final class Energy extends ThrottledEnergyStorage {
        Energy(VehicleBayBlockEntity owner) {
            super(owner, ENERGY_CAPACITY, MOST_POWER_IN, 0);
        }

        boolean consume(long wanted) {
            if (amount < wanted) {
                return false;
            }
            amount -= wanted;
            markEnergyChanged();
            return true;
        }
    }

    private final Energy energy = new Energy(this);
    private final SimpleContainer store = new SimpleContainer(SLOTS) {
        @Override
        public void setChanged() {
            super.setChanged();
            VehicleBayBlockEntity.this.setChanged();
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return isMaterial(stack);
        }
    };
    private final BuildJob job = new BuildJob(Blueprint.ALL.getFirst());
    @Nullable
    private BuildZone zone;
    /** The team of whoever started the work, whose markings go on it. */
    private String builders = "";
    /** Quarter turns clockwise from south. */
    private int turns;
    /** Whether the zone is on water. */
    private boolean onWater;
    private Snag snag = Snag.NO_ZONE;
    /** On a client, what the server said. */
    private boolean needsPower;
    private boolean testingPower;

    public VehicleBayBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.VEHICLE_BAY_BE, pos, state);
    }

    /** Whether any vehicle needs this. */
    static boolean isMaterial(ItemStack stack) {
        return Blueprint.ALL.stream().flatMap(b -> b.materials().stream()).anyMatch(m -> stack.is(item(m)));
    }

    public static Item item(Blueprint.Material material) {
        return BuiltInRegistries.ITEM.getValue(Identifier.parse(material.item()));
    }

    public Container store() {
        return store;
    }

    public EnergyStorage energy() {
        return energy;
    }

    public BuildJob job() {
        return job;
    }

    @Nullable
    public BuildZone zone() {
        return zone;
    }

    public int turns() {
        return turns;
    }

    public boolean isOnWater() {
        return onWater;
    }

    /** What stops it, or would. */
    public Snag snag() {
        return snag;
    }

    /** How high the work has got, in blocks above the ground. */
    public double weldHeight() {
        return WELD_FROM + (WELD_TO - WELD_FROM) * job.progress();
    }

    // --- Orders --------------------------------------------------------------------------------

    /**
     * @param facing quarter turns, which way vehicles should face if there is room for it
     * @return whether that zone can be used from here
     */
    public boolean mark(BuildZone wanted, int facing) {
        if (job.isRunning() || !wanted.isUsableFrom(Conv.core(Vec3.atCenterOf(getBlockPos())))) {
            return false;
        }
        zone = wanted;
        turns = zone.turnsToFit(spec(), facing);
        recheck();
        return true;
    }

    public void choose(Blueprint blueprint) {
        if (job.choose(blueprint)) {
            if (zone != null) {
                turns = zone.turnsToFit(spec(), turns);
            }
            recheck();
        }
    }

    /** @param quarters clockwise */
    public void turn(int quarters) {
        if (!job.isRunning()) {
            turns = Math.floorMod(turns + quarters, 4);
            recheck();
        }
    }

    /**
     * Takes the materials and starts, if nothing is in the way.
     *
     * @param player whose team's markings go on it, or null for none
     */
    public boolean start(@Nullable Player player) {
        if (job.isRunning() || !(level instanceof ServerLevel server)) {
            return false;
        }
        snag = findSnag(server);
        if (snag != Snag.NONE) {
            setChangedAndSync();
            return false;
        }
        for (Blueprint.Material material : job.blueprint().materials()) {
            store.removeItemType(item(material), material.count());
        }
        job.start();
        builders = player == null ? "" : VehicleEntity.markingsOf(server, player.getUUID());
        setChangedAndSync();
        level.playSound(null, getBlockPos(), SoundEvents.PISTON_EXTEND, SoundSource.BLOCKS, 0.6f, 0.7f);
        return true;
    }

    /** Stops and gives everything back. */
    public void cancel() {
        if (job.isRunning() && level != null) {
            refund(level);
            job.stop();
            recheck();
        }
    }

    private void refund(Level level) {
        for (Blueprint.Material material : job.blueprint().materials()) {
            int left = material.count();
            while (left > 0) {
                ItemStack stack = new ItemStack(item(material), Math.min(left, item(material).getDefaultMaxStackSize()));
                left -= stack.getCount();
                Block.popResource(level, getBlockPos().above(), store.addItem(stack));
            }
        }
    }

    // --- Working -------------------------------------------------------------------------------

    private VehicleSpec spec() {
        return job.blueprint().vehicle();
    }

    private void recheck() {
        if (level instanceof ServerLevel server) {
            snag = findSnag(server);
            setChangedAndSync();
        }
    }

    private Snag findSnag(ServerLevel level) {
        if (zone == null) {
            return Snag.NO_ZONE;
        }
        BlockPos ground = BlockPos.containing(zone.middle().x(), zone.floor() - 1, zone.middle().z());
        if (level.isLoaded(ground)) {
            onWater = level.getFluidState(ground).is(FluidTags.WATER);
        }
        if (!job.blueprint().suits(onWater)) {
            return Snag.WRONG_PLACE;
        }
        if (!zone.fits(spec(), turns)) {
            return Snag.TOO_SMALL;
        }
        for (int wheel = 0; wheel < spec().wheels().size(); wheel++) {
            AABB under = aabb(zone.footing(spec(), turns, wheel));
            if (!level.isLoaded(BlockPos.containing(under.getCenter())) || level.noCollision(under)) {
                return Snag.NO_GROUND;
            }
        }
        if (spec().boat().isPresent()) {
            for (int[] column : zone.wetted(spec(), turns)) {
                BlockPos under = new BlockPos(column[0], zone.floor() - 1, column[1]);
                if (!level.isLoaded(under) || !level.getFluidState(under).is(FluidTags.WATER)) {
                    return Snag.NO_GROUND;
                }
            }
        }
        AABB space = aabb(zone.space(spec(), turns));
        if (level.getBlockCollisions(null, space).iterator().hasNext()) {
            return Snag.BLOCKED;
        }
        if (!level.getEntities((net.minecraft.world.entity.Entity) null, space, e -> !e.isSpectator()
                && (e instanceof LivingEntity || e instanceof VehicleEntity)).isEmpty()) {
            return Snag.OCCUPIED;
        }
        if (!job.isRunning() && job.blueprint().materials().stream()
                .anyMatch(m -> store.countItem(item(m)) < m.count())) {
            return Snag.MATERIALS;
        }
        return hasPower() ? Snag.NONE : Snag.NO_POWER;
    }

    /** Whether machines need power in this world. */
    public boolean needsPower() {
        return (level != null && level.isClientSide()) ? needsPower : (testingPower || ModernWarfareConfig.requirePower());
    }

    /** For game tests, which share one setting with everything else running. */
    public void needPowerForTesting() {
        testingPower = true;
    }

    private boolean hasPower() {
        // Once it has run dry it waits for a little in hand, so that weak power gives bursts of work, not a stutter.
        int ticks = snag == Snag.NO_POWER ? TICKS_IN_HAND : 1;
        return !needsPower() || energy.getAmount() >= (long) job.blueprint().power() * ticks;
    }

    private static AABB aabb(Box b) {
        return new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
    }

    public static void tick(Level level, BlockPos pos, BlockState state, VehicleBayBlockEntity bay) {
        if (level instanceof ServerLevel server) {
            bay.tickServer(server);
        } else {
            bay.tickClient(level);
        }
    }

    private void tickServer(ServerLevel level) {
        if (level.getGameTime() % CHECK_INTERVAL == 0 || (job.isRunning() && !hasPower())) {
            Snag now = findSnag(level);
            if (now != snag) {
                snag = now;
                setChangedAndSync();
            }
        }
        if (!job.isRunning() || snag != Snag.NONE) {
            return;
        }
        if (needsPower()) {
            energy.consume(job.blueprint().power());
        }
        if (job.work()) {
            rollOut(level);
        } else if (job.done() % SYNC_INTERVAL == 0) {
            setChangedAndSync();
        }
    }

    private void rollOut(ServerLevel level) {
        BuildZone where = zone;
        VehicleEntity vehicle = where == null ? null : VehicleEntity.create(level, spec());
        if (vehicle != null) {
            vehicle.park(Conv.mc(where.middle()), turns * 90.0f);
            vehicle.markFor(builders);
            level.addFreshEntity(vehicle);
            level.playSound(null, vehicle.getX(), vehicle.getY(), vehicle.getZ(), SoundEvents.IRON_DOOR_CLOSE,
                    SoundSource.BLOCKS, 1.0f, 0.6f);
        }
        job.stop();
        recheck();
    }

    /** Sparks where the work has got to. */
    private void tickClient(Level level) {
        BuildZone where = zone;
        if (!job.isRunning() || snag != Snag.NONE || where == null) {
            return;
        }
        job.work();
        RandomSource random = level.getRandom();
        Box space = where.space(spec(), turns);
        // Two torches, each staying at one spot for a while
        for (int torch = 0; torch < 2; torch++) {
            RandomSource spot = RandomSource.create((job.done() / 14) * 31L + torch * 7L + getBlockPos().asLong());
            boolean side = spot.nextBoolean();
            double along = spot.nextDouble();
            boolean far = spot.nextBoolean();
            double x = side ? (far ? space.maxX() : space.minX()) : space.minX() + along * (space.maxX() - space.minX());
            double z = side ? space.minZ() + along * (space.maxZ() - space.minZ()) : (far ? space.maxZ() : space.minZ());
            double y = where.floor() + weldHeight();
            if (job.done() % 14 < 9) {
                for (int i = 0; i < 3; i++) {
                    level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y, z, random.nextGaussian() * 0.6,
                            random.nextDouble() * 0.5, random.nextGaussian() * 0.6);
                }
                if (random.nextInt(4) == 0) {
                    level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.03, 0);
                }
            }
            if (job.done() % 14 == torch * 7) {
                level.playLocalSound(x, y, z, random.nextInt(3) == 0 ? SoundEvents.ANVIL_USE : SoundEvents.FIRE_EXTINGUISH,
                        SoundSource.BLOCKS, 0.18f, 1.5f + random.nextFloat() * 0.4f, false);
            }
        }
    }

    // --- Menu, network and saving ---------------------------------------------------------------

    @Override
    public BlockPos getScreenOpeningData(ServerPlayer player) {
        return getBlockPos();
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return new VehicleBayMenu(id, inventory, getBlockPos());
    }

    @Override
    protected void dropOwnedContents(Level level, BlockPos pos) {
        if (job.isRunning()) {
            refund(level);
            job.stop();
        }
        for (ItemStack stack : store.removeAllItems()) {
            Block.popResource(level, pos, stack);
        }
    }

    @Override
    public String networkDeviceType() {
        return "VEHICLE BAY";
    }

    @Override
    public DeviceStatus networkStatus() {
        return snag == Snag.NO_POWER ? DeviceStatus.LOW_POWER : DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        return job.isRunning() ? "BUILDING " + (int) (job.progress() * 100) + "%" : "IDLE";
    }

    @Override
    public Role powerRole() {
        return Role.CONSUMER;
    }

    @Override
    public long consumptionPerTick() {
        return needsPower() && job.isRunning() && snag == Snag.NONE ? job.blueprint().power() : 0;
    }

    @Override
    public long powerStored() {
        return energy.getAmount();
    }

    @Override
    public long powerCapacity() {
        return ENERGY_CAPACITY;
    }

    @Override
    public String powerStatusDetail() {
        return consumptionPerTick() > 0 ? "-" + consumptionPerTick() + " E/t" : "IDLE";
    }

    private void write(ValueOutput out) {
        if (zone != null) {
            out.putIntArray("Zone", new int[] {zone.minX(), zone.minZ(), zone.maxX(), zone.maxZ(), zone.floor()});
        }
        out.putString("Vehicle", spec().id());
        out.putInt("Turns", turns);
        out.putBoolean("OnWater", onWater);
        out.putBoolean("Running", job.isRunning());
        out.putInt("Done", job.done());
        out.putInt("Snag", snag.ordinal());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        write(out);
        out.putLong("Energy", energy.getAmount());
        out.putString("Builders", builders);
        ContainerHelper.saveAllItems(out, store.getItems());
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        write(out);
        out.putBoolean("NeedsPower", needsPower());
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        zone = in.getIntArray("Zone").filter(z -> z.length == 5)
                .map(z -> new BuildZone(z[0], z[1], z[2], z[3], z[4])).orElse(null);
        String wanted = in.getStringOr("Vehicle", "");
        Blueprint blueprint = Blueprint.ALL.stream().filter(b -> b.vehicle().id().equals(wanted)).findFirst()
                .orElse(Blueprint.ALL.getFirst());
        turns = Math.floorMod(in.getIntOr("Turns", 0), 4);
        onWater = in.getBooleanOr("OnWater", false);
        job.restore(blueprint, in.getBooleanOr("Running", false), in.getIntOr("Done", 0));
        needsPower = in.getBooleanOr("NeedsPower", false);
        snag = Snag.of(in.getIntOr("Snag", 0));
        energy.setStored(in.getLongOr("Energy", 0));
        builders = in.getStringOr("Builders", "");
        if (level == null || !level.isClientSide()) {
            store.getItems().clear();
            ContainerHelper.loadAllItems(in, store.getItems());
        }
    }
}
