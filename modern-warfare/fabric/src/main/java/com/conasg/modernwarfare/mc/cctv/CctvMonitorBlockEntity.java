package com.conasg.modernwarfare.mc.cctv;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernengineering.core.NetworkIdentity;
import com.conasg.modernengineering.mc.LongRangeAntennaBlock;
import com.conasg.modernengineering.mc.ShortRangeAntennaBlock;
import com.conasg.modernwarfare.core.cctv.ScreenGrid;
import com.conasg.modernwarfare.core.cctv.ScreenPlan;
import com.conasg.modernwarfare.core.comms.CommsNode;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.comms.CommsWorldRegistry;
import com.conasg.modernwarfare.mc.comms.RadioRegistry;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A CCTV screen. The bottom-left tile decides which camera each cell shows and whether its signal gets
 * through, and asks for the feeds on behalf of every player who is looking at it.
 */
public class CctvMonitorBlockEntity extends WireTerminalBlockEntity implements WallDisplayTile {

    private static final long CAPACITY = 2_000L;
    private static final long DRAW_PER_TICK = 4L;
    private static final int LINK_INTERVAL = 20;
    private static final int VIEWER_INTERVAL = 10;
    private static final double VIEWING_DISTANCE = 40.0;

    private record SavedCell(int index, long id, String name, String group) {
        static final Codec<SavedCell> CODEC = RecordCodecBuilder.create(in -> in.group(
                Codec.INT.fieldOf("cell").forGetter(SavedCell::index),
                Codec.LONG.fieldOf("camera").forGetter(SavedCell::id),
                Codec.STRING.fieldOf("name").forGetter(SavedCell::name),
                Codec.STRING.optionalFieldOf("group", "").forGetter(SavedCell::group)
        ).apply(in, SavedCell::new));

        static SavedCell of(int index, ScreenPlan.Camera c) {
            return new SavedCell(index, c.id(), c.name(), c.group());
        }

        ScreenPlan.Camera camera() {
            return new ScreenPlan.Camera(id, name, group);
        }
    }

    private static final class Energy extends ThrottledEnergyStorage {
        Energy(CctvMonitorBlockEntity owner) {
            super(owner, CAPACITY, 256L, 0L);
        }

        boolean consume() {
            if (amount < DRAW_PER_TICK) {
                return false;
            }
            amount -= DRAW_PER_TICK;
            markEnergyChanged();
            return true;
        }
    }

    private static final Set<CctvMonitorBlockEntity> ACTIVE = ConcurrentHashMap.newKeySet();

    private BlockPos masterPos;
    private int width = 1;
    private int height = 1;
    private boolean isolated;

    private final Energy energy = new Energy(this);
    private boolean powered = true;
    private boolean disrupted;
    private int empTicks;

    private final ScreenPlan plan = new ScreenPlan();
    /** Cameras this screen can reach over cables and radio links, by name. */
    private List<ScreenPlan.Camera> cameras = List.of();
    /** Percent of the signal coming in for each camera heard by radio instead of over a cable. */
    private Map<Long, Integer> radioSignals = Map.of();
    private Set<BlockPos> antennas = Set.of();
    /** One bit per cell: whether its picture is getting through. */
    private int live;
    private int linkTimer = LINK_INTERVAL;
    private int seenRevision = -1;

    public CctvMonitorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.CCTV_MONITOR_BE, pos, state);
        masterPos = pos.immutable();
    }

    // --- What it shows ---

    public ScreenPlan plan() {
        return plan;
    }

    public List<ScreenPlan.Camera> cameras() {
        return cameras;
    }

    public boolean isLive(int cell) {
        return (live & 1 << cell) != 0;
    }

    /** Whether the camera's live picture is on this screen right now. */
    public boolean isShowing(BlockPos camera) {
        for (int i = 0; i < plan.size() && powered && !disrupted; i++) {
            ScreenPlan.Camera c = plan.cell(i);
            if (c != null && c.id() == camera.asLong()) {
                return isLive(i);
            }
        }
        return false;
    }

    public boolean isPowered() {
        return powered;
    }

    /** Knocked out by an electromagnetic pulse. */
    public boolean isDisrupted() {
        return disrupted;
    }

    public ScreenGrid grid() {
        return ScreenGrid.of(plan.size(), (double) width / height);
    }

    int cellAt(Vec3 hit) {
        Direction right = WallDisplayMultiblock.rightDirection(facing());
        double across = (hit.x - masterPos.getX() - 0.5) * right.getStepX()
                + (hit.z - masterPos.getZ() - 0.5) * right.getStepZ() + 0.5;
        return grid().cellAt(across / width, 1.0 - (hit.y - masterPos.getY()) / height);
    }

    public void setSize(int size) {
        plan.setSize(size);
        planChanged();
    }

    public void assign(int cell, long camera) {
        for (ScreenPlan.Camera c : cameras) {
            if (c.id() == camera) {
                plan.assign(cell, c);
                planChanged();
                return;
            }
        }
    }

    public void clearCell(int cell) {
        ScreenPlan.Camera c = plan.cell(cell);
        if (c != null && level instanceof ServerLevel server) {
            plan.clear(cell, CameraRegistry.get(server).at(BlockPos.of(c.id())) != null);
            planChanged();
        }
    }

    public void followGroup(String group) {
        if (cameras.stream().anyMatch(c -> c.group().equals(group))) {
            plan.followGroup(group, cameras);
            planChanged();
        }
    }

    private void planChanged() {
        if (level instanceof ServerLevel server) {
            live = liveCells(server);
            showToViewers(server);
        }
        setChangedAndSync();
    }

    // --- Running ---

    public static void serverTick(Level level, BlockPos pos, BlockState state, CctvMonitorBlockEntity screen) {
        if (level instanceof ServerLevel server && screen.isMaster()) {
            screen.tick(server, pos);
        }
    }

    private void tick(ServerLevel server, BlockPos pos) {
        if (empTicks > 0) {
            empTicks--;
            if (empTicks % 12 == 0) {
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5,
                        pos.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
            }
        }
        boolean nowPowered = !ModernWarfareConfig.requirePower() || energy.consume();
        boolean nowDisrupted = empTicks > 0;
        boolean changed = nowPowered != powered || nowDisrupted != disrupted;
        powered = nowPowered;
        disrupted = nowDisrupted;

        if (powered && !disrupted) {
            changed |= updatePicture(server);
            if ((server.getGameTime() + pos.asLong()) % VIEWER_INTERVAL == 0) {
                showToViewers(server);
            }
        }
        if (changed) {
            setChangedAndSync();
        }
    }

    private boolean updatePicture(ServerLevel server) {
        CameraRegistry registry = CameraRegistry.get(server);
        for (int i = 0; i < plan.size(); i++) {
            ScreenPlan.Camera c = plan.cell(i);
            if (c != null) {
                registry.forgetIfGone(server, BlockPos.of(c.id()));
            }
        }
        boolean changed = false;
        if (++linkTimer >= LINK_INTERVAL || registry.revision() != seenRevision) {
            linkTimer = 0;
            seenRevision = registry.revision();
            List<ScreenPlan.Camera> reached = reachableCameras(server, registry);
            changed = !reached.equals(cameras);
            cameras = reached;
            Map<Long, ScreenPlan.Camera> existing = new HashMap<>();
            registry.all().forEach(e -> existing.put(e.pos().asLong(), e.listing()));
            changed |= plan.refresh(existing, cameras);
        }
        int nowLive = liveCells(server);
        changed |= nowLive != live;
        live = nowLive;
        return changed;
    }

    private List<ScreenPlan.Camera> reachableCameras(ServerLevel server, CameraRegistry registry) {
        BlockPos self = getBlockPos();
        Map<Long, Integer> heardBefore = radioSignals;
        radioSignals = Map.of();
        if (DimensionInterference.isScrambled(server)
                || !EngineeringNetworkApi.isDeviceDataEnabled(server, self)) {
            return List.of();
        }
        NetworkIdentity identity = EngineeringNetworkApi.effectiveIdentity(server, self);
        Set<BlockPos> reached = new HashSet<>();
        boolean traceEndsInUnloadedLand = false;
        List<RadioRegistry.Receiver> receivers = new ArrayList<>();
        for (BlockPos node : EngineeringNetworkApi.reachableDataNodes(server, self)) {
            if (server.isLoaded(node)) {
                antennaAt(server, node).ifPresent(receivers::add);
            }
            if (registry.at(node) != null) {
                reached.add(node);
            } else if (!server.isLoaded(node)) {
                traceEndsInUnloadedLand = true;
            }
        }
        if (traceEndsInUnloadedLand) {
            // The cable carries on where we cannot follow it, so what it reached before still counts.
            cameras.stream().filter(c -> !heardBefore.containsKey(c.id())).forEach(c -> reached.add(BlockPos.of(c.id())));
        }
        rememberAntennas(server, receivers);
        List<ScreenPlan.Camera> out = new ArrayList<>();
        for (BlockPos pos : reached) {
            CameraRegistry.Entry entry = registry.at(pos);
            if (entry != null && EngineeringNetworkApi.isDeviceDataEnabled(server, pos)
                    && identity.canCommunicateWith(EngineeringNetworkApi.effectiveIdentity(server, pos))) {
                out.add(entry.listing());
            }
        }
        listen(server, registry, receivers, reached, out);
        out.sort(Comparator.comparing(ScreenPlan.Camera::name, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(ScreenPlan.Camera::id));
        return List.copyOf(out);
    }

    /** Percent of a camera's signal this screen gets by radio, or {@link FeedPayloads.Status#NONE} if it gets none that way. */
    public int radioSignal(BlockPos camera) {
        return radioSignals.getOrDefault(camera.asLong(), FeedPayloads.Status.NONE);
    }

    private Optional<RadioRegistry.Receiver> antennaAt(ServerLevel server, BlockPos node) {
        BlockState state = server.getBlockState(node);
        boolean tall = state.getBlock() instanceof LongRangeAntennaBlock;
        if (!tall && !(state.getBlock() instanceof ShortRangeAntennaBlock)) {
            return Optional.empty();
        }
        BlockPos tip = (tall ? LongRangeAntennaBlock.tipPosFromBase(LongRangeAntennaBlock.basePosOf(node, state)) : node)
                .immutable();
        return Optional.of(new RadioRegistry.Receiver(tip, teamId(),
                (tall ? CommsNode.NodeKind.LONG_ANTENNA : CommsNode.NodeKind.SHORT_ANTENNA).defaultRange(),
                CommsWorldRegistry.sampleOverburden(server, tip)));
    }

    /** Lets players in the field see whether they are in reach of base. */
    private void rememberAntennas(ServerLevel server, List<RadioRegistry.Receiver> receivers) {
        RadioRegistry radio = RadioRegistry.get(server);
        Set<BlockPos> now = new HashSet<>();
        for (RadioRegistry.Receiver r : receivers) {
            now.add(r.pos());
            radio.put(r);
        }
        antennas.stream().filter(p -> !now.contains(p)).forEach(radio::removeReceiver);
        antennas = now;
    }

    /** Adds the team's field cameras whose radio gets through to one of this screen's antennas. */
    private void listen(ServerLevel server, CameraRegistry registry, List<RadioRegistry.Receiver> receivers,
                        Set<BlockPos> onCable, List<ScreenPlan.Camera> out) {
        List<CameraRegistry.Entry> inField = receivers.isEmpty() ? List.of() : registry.all().stream()
                .filter(e -> e.field().isPresent() && e.team().equals(teamId()) && !onCable.contains(e.pos())).toList();
        if (inField.isEmpty()) {
            return;
        }
        Map<Long, Integer> heard = new HashMap<>();
        List<CommsNode> relays = CommsWorldRegistry.teamRelays(server, teamId());
        for (CameraRegistry.Entry entry : inField) {
            double signal = CommsWorldRegistry.signalToBase(server, teamId(), entry.pos(),
                    entry.field().get().overburden(), receivers, relays);
            if (signal > 0) {
                heard.put(entry.pos().asLong(), (int) Math.round(signal * 100.0));
                out.add(entry.listing());
            }
        }
        radioSignals = heard;
    }

    private int liveCells(ServerLevel server) {
        CameraRegistry registry = CameraRegistry.get(server);
        int bits = 0;
        for (int i = 0; i < plan.size(); i++) {
            ScreenPlan.Camera c = plan.cell(i);
            if (c != null) {
                CameraRegistry.Entry entry = registry.at(BlockPos.of(c.id()));
                if (entry != null && entry.isRunning(server) && cameras.stream().anyMatch(k -> k.id() == c.id())) {
                    bits |= 1 << i;
                }
            }
        }
        return bits;
    }

    // --- Who is watching ---

    private void showToViewers(ServerLevel server) {
        if (live == 0) {
            return;
        }
        CameraRegistry registry = CameraRegistry.get(server);
        for (ServerPlayer player : server.players()) {
            if (canSee(player)) {
                for (int i = 0; i < plan.size(); i++) {
                    ScreenPlan.Camera c = plan.cell(i);
                    CameraRegistry.Entry entry = c != null && isLive(i) ? registry.at(BlockPos.of(c.id())) : null;
                    if (entry != null) {
                        FeedSessions.watch(player, entry,
                                radioSignal(entry.pos()));
                    }
                }
            }
        }
    }

    /** Whether the front of the screen is in front of the player, near enough, and not behind a wall. */
    public boolean canSee(ServerPlayer player) {
        Vec3 eye = player.getEyePosition();
        Direction facing = facing();
        Vec3 front = Vec3.atLowerCornerOf(facing.getUnitVec3i());
        Vec3 across = Vec3.atLowerCornerOf(WallDisplayMultiblock.rightDirection(facing).getUnitVec3i());
        Vec3 corner = Vec3.atCenterOf(getBlockPos()).add(front.scale(-0.25));
        Vec3 middle = corner.add(across.scale((width - 1) / 2.0)).add(0, (height - 1) / 2.0, 0);
        Vec3 toScreen = middle.subtract(eye);
        double distance = toScreen.length();
        if (distance > VIEWING_DISTANCE + width || toScreen.dot(front) >= 0
                || toScreen.normalize().dot(player.getLookAngle()) < (distance > width + 2 ? 0.2 : -0.2)) {
            return false; // Close up, the middle of a wide screen can be well off to the side.
        }
        double w = width / 2.0 - 0.2;
        double h = height / 2.0 - 0.2;
        for (double[] at : new double[][] {{0, 0}, {-w, -h}, {w, -h}, {-w, h}, {w, h}}) {
            BlockHitResult hit = player.level().clip(new ClipContext(eye,
                    middle.add(across.scale(at[0])).add(0, at[1], 0),
                    ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            if (hit.getType() == HitResult.Type.MISS || tilePositions().contains(hit.getBlockPos())) {
                return true;
            }
        }
        return false;
    }

    // --- Power ---

    /** Every screen running on the server, one entry per screen however many blocks it spans. */
    public static List<CctvMonitorBlockEntity> activeScreens() {
        return ACTIVE.stream().filter(s -> !s.isRemoved() && s.isMaster()).toList();
    }

    @Override
    public void setLevel(Level level) {
        super.setLevel(level);
        if (!level.isClientSide()) {
            ACTIVE.add(this);
        }
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        ACTIVE.remove(this);
    }

    public EnergyStorage energy() {
        return master().energy;
    }

    public void applyEmpDisable(int ticks) {
        CctvMonitorBlockEntity screen = master();
        screen.empTicks = Math.max(screen.empTicks, ticks);
        screen.energy.setStored(0L);
    }

    // --- Tiles ---

    private Direction facing() {
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    public CctvMonitorBlockEntity master() {
        return !isMaster() && level != null && level.getBlockEntity(masterPos) instanceof CctvMonitorBlockEntity m
                ? m : this;
    }

    @Override
    public boolean isMaster() {
        return masterPos.equals(getBlockPos());
    }

    @Override
    public BlockPos masterPos() {
        return masterPos;
    }

    @Override
    public int displayWidth() {
        return width;
    }

    @Override
    public int displayHeight() {
        return height;
    }

    @Override
    public boolean isIsolated() {
        return isolated;
    }

    @Override
    public void setIsolated(boolean isolated) {
        this.isolated = isolated;
        assignMultiblock(getBlockPos(), 1, 1);
    }

    @Override
    public void assignMultiblock(BlockPos newMaster, int newWidth, int newHeight) {
        masterPos = newMaster.immutable();
        width = Math.max(1, newWidth);
        height = Math.max(1, newHeight);
        linkTimer = LINK_INTERVAL;
        setChangedAndSync();
    }

    @Override
    public void inheritDisplayState(WallDisplayTile donor) {
        if (donor instanceof CctvMonitorBlockEntity other) {
            plan.copyFrom(other.plan);
            cameras = other.cameras;
            live = other.live;
            setChangedAndSync();
        }
    }

    private List<BlockPos> tilePositions() {
        return WallDisplayMultiblock.tilePositions(masterPos, facing(), width, height);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level instanceof ServerLevel server) {
            antennas.forEach(RadioRegistry.get(server)::removeReceiver);
        }
        if (level != null && !level.isClientSide() && !isolated) {
            WallDisplayMultiblock.reconfigureAround(level, pos, state.getValue(HorizontalDirectionalBlock.FACING), pos);
        }
    }

    @Override
    public String networkDeviceType() {
        return "CCTV MONITOR";
    }

    @Override
    public BlockPos networkCanonicalPos(BlockPos self) {
        return masterPos;
    }

    @Override
    public List<BlockPos> networkMultiblockTiles(BlockPos self) {
        return tilePositions();
    }

    // --- Saving ---

    private void write(ValueOutput out) {
        out.putLong("MasterPos", masterPos.asLong());
        out.putInt("DisplayW", width);
        out.putInt("DisplayH", height);
        out.putBoolean("Isolated", isolated);
        out.putBoolean("Powered", powered);
        out.putBoolean("Disrupted", disrupted);
        if (isMaster()) {
            out.putInt("Size", plan.size());
            out.putString("Group", plan.group());
            List<SavedCell> cells = new ArrayList<>();
            for (int i = 0; i < plan.size(); i++) {
                ScreenPlan.Camera c = plan.cell(i);
                if (c != null) {
                    cells.add(SavedCell.of(i, c));
                }
            }
            out.store("Cells", SavedCell.CODEC.listOf(), cells);
            out.store("Cameras", SavedCell.CODEC.listOf(), cameras.stream().map(c -> SavedCell.of(0, c)).toList());
            out.putInt("Live", live);
        }
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        write(out);
        out.putLong("Energy", energy.getAmount());
        out.putInt("Emp", empTicks);
    }

    @Override
    protected void writeClientData(ValueOutput out) {
        super.writeClientData(out);
        write(out);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        masterPos = in.getLong("MasterPos").map(BlockPos::of).orElse(getBlockPos().immutable());
        width = Math.max(1, in.getIntOr("DisplayW", 1));
        height = Math.max(1, in.getIntOr("DisplayH", 1));
        isolated = in.getBooleanOr("Isolated", false);
        powered = in.getBooleanOr("Powered", true);
        disrupted = in.getBooleanOr("Disrupted", false);
        Map<Integer, ScreenPlan.Camera> cells = new HashMap<>();
        in.read("Cells", SavedCell.CODEC.listOf()).orElse(List.of()).forEach(c -> cells.put(c.index, c.camera()));
        plan.restore(in.getIntOr("Size", 1), in.getStringOr("Group", ""), cells);
        cameras = in.read("Cameras", SavedCell.CODEC.listOf()).orElse(List.of())
                .stream().map(SavedCell::camera).toList();
        live = in.getIntOr("Live", 0);
        energy.setStored(in.getLongOr("Energy", 0L));
        empTicks = in.getIntOr("Emp", 0);
    }
}
