package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernengineering.api.ThrottledEnergyStorage;
import com.conasg.modernengineering.api.display.WallDisplayMultiblock;
import com.conasg.modernengineering.api.display.WallDisplayTile;
import com.conasg.modernwarfare.mc.ModernWarfareConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A screen on a wall that grows with the blocks of its kind beside it. The bottom-left tile is the master and does
 * all the work. Holds the size, the power, what a pulse does to it, and who can see it.
 */
public abstract class WallScreenBlockEntity extends WireTerminalBlockEntity implements WallDisplayTile {

    private static final long CAPACITY = 2_000L;
    private static final long DRAW_PER_TICK = 4L;
    private static final double VIEWING_DISTANCE = 40.0;

    private static final class Energy extends ThrottledEnergyStorage {
        Energy(WallScreenBlockEntity owner) {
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

    private static final Set<WallScreenBlockEntity> ACTIVE = ConcurrentHashMap.newKeySet();

    private BlockPos masterPos;
    private int width = 1;
    private int height = 1;
    private boolean isolated;

    private final Energy energy = new Energy(this);
    private boolean powered = true;
    private boolean disrupted;
    private int empTicks;

    protected WallScreenBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
        masterPos = pos.immutable();
    }

    /** Writes what the master shows. Goes to the players as well as to the save. */
    protected void writePicture(ValueOutput out) {
    }

    // --- Power ---

    public boolean isPowered() {
        return powered;
    }

    /** Knocked out by an electromagnetic pulse. */
    public boolean isDisrupted() {
        return disrupted;
    }

    protected boolean isWorking() {
        return powered && !disrupted;
    }

    /** Uses up a tick's power and wears off a pulse. Returns whether players should hear of it. */
    protected boolean runPower(ServerLevel server) {
        if (empTicks > 0) {
            empTicks--;
            if (empTicks % 12 == 0) {
                BlockPos pos = getBlockPos();
                server.sendParticles(ParticleTypes.ELECTRIC_SPARK, pos.getX() + 0.5, pos.getY() + 0.5,
                        pos.getZ() + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
            }
        }
        boolean nowPowered = !ModernWarfareConfig.requirePower() || energy.consume();
        boolean nowDisrupted = empTicks > 0;
        boolean changed = nowPowered != powered || nowDisrupted != disrupted;
        powered = nowPowered;
        disrupted = nowDisrupted;
        return changed;
    }

    /** Every screen running on the server, one entry per screen however many blocks it spans. */
    public static List<WallScreenBlockEntity> activeScreens() {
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
        return masterTile().energy;
    }

    public void applyEmpDisable(int ticks) {
        WallScreenBlockEntity screen = masterTile();
        screen.empTicks = Math.max(screen.empTicks, ticks);
        screen.energy.setStored(0L);
    }

    // --- Who is watching ---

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

    // --- Tiles ---

    protected Direction facing() {
        return getBlockState().getValue(HorizontalDirectionalBlock.FACING);
    }

    /** The tile that does the work. This one, if the real one cannot be found. */
    protected final WallScreenBlockEntity masterTile() {
        return !isMaster() && level != null && level.getBlockEntity(masterPos) instanceof WallScreenBlockEntity m
                && m.getType() == getType() ? m : this;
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
        setChangedAndSync();
    }

    protected List<BlockPos> tilePositions() {
        return WallDisplayMultiblock.tilePositions(masterPos, facing(), width, height);
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide() && !isolated) {
            WallDisplayMultiblock.reconfigureAround(level, pos, state.getValue(HorizontalDirectionalBlock.FACING), pos);
        }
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
            writePicture(out);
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
        energy.setStored(in.getLongOr("Energy", 0L));
        empTicks = in.getIntOr("Emp", 0);
    }
}
