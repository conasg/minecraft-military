package com.conasg.modernwarfare.mc.vehicle;

import com.conasg.modernwarfare.core.vehicle.TreeFall;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricEntityDataRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializer;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A tree on its way down, after a tank has driven into it. It turns about the foot of its trunk, and breaks up into logs
 * where it lands. {@link TreeFall} says how fast; every game works that out for itself.
 */
public final class FallingTreeEntity extends Entity {

    /** Two numbers for each block. */
    private static final int MOST_NUMBERS = 1024;
    private static final int HALF = 32;
    private static final double WIDTH = 1.4;
    private static final float CRUSH = 12.0f;

    private static final EntityDataSerializer<List<Integer>> SERIALIZER =
            EntityDataSerializer.forValueType(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list(MOST_NUMBERS)));
    private static final EntityDataAccessor<List<Integer>> DATA_BLOCKS = SynchedEntityData.defineId(FallingTreeEntity.class, SERIALIZER);
    /** How tall it is, and how hard it was struck. */
    private static final EntityDataAccessor<Float> DATA_HEIGHT =
            SynchedEntityData.defineId(FallingTreeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DATA_PUSH =
            SynchedEntityData.defineId(FallingTreeEntity.class, EntityDataSerializers.FLOAT);

    /** A block of it, and where that was from the block at its foot. */
    public record Piece(BlockPos from, BlockState state) {
    }

    @Nullable
    private TreeFall fall;
    private double angleBefore;
    private List<Piece> pieces = List.of();

    public FallingTreeEntity(EntityType<? extends FallingTreeEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static void register() {
        FabricEntityDataRegistry.register(com.conasg.modernwarfare.mc.ModernWarfare.id("tree"), SERIALIZER);
    }

    /**
     * Breaks off the tree that a log belongs to.
     *
     * @param way  which way it goes, level and one block long
     * @param push how fast what struck it was going, in blocks per second
     */
    static void fell(ServerLevel level, BlockPos log, Vec3 way, double push) {
        Map<BlockPos, BlockState> tree = Trees.whole(level, log);
        if (tree.isEmpty()) {
            return;
        }
        BlockPos foot = log;
        int top = log.getY();
        for (Map.Entry<BlockPos, BlockState> each : tree.entrySet()) {
            BlockPos at = each.getKey();
            if (each.getValue().is(BlockTags.LOGS) && at.getY() < foot.getY()) {
                foot = at;
            }
            top = Math.max(top, at.getY());
        }
        List<Integer> numbers = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> each : tree.entrySet()) {
            BlockPos from = each.getKey().subtract(foot);
            if (numbers.size() < MOST_NUMBERS && from.getY() < HALF * 2) {
                numbers.add((from.getX() + HALF) | (from.getZ() + HALF) << 6 | from.getY() << 12);
                numbers.add(Block.getId(each.getValue()));
            }
            level.setBlock(each.getKey(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        FallingTreeEntity falling = new FallingTreeEntity(ModernWarfareRegistries.FALLING_TREE, level);
        falling.entityData.set(DATA_BLOCKS, List.copyOf(numbers));
        falling.entityData.set(DATA_HEIGHT, (float) (top - foot.getY() + 1));
        falling.entityData.set(DATA_PUSH, (float) push);
        falling.setPos(Vec3.atBottomCenterOf(foot));
        falling.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        level.addFreshEntity(falling);
        level.playSound(null, foot, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 1.4f, 0.6f);
        chips(level, falling.position().add(0, 0.8, 0), level.getBlockState(foot).isAir() ? tree.getOrDefault(foot, Blocks.OAK_LOG.defaultBlockState()) : Blocks.OAK_LOG.defaultBlockState(), 40, 0.4);
    }

    private static void chips(ServerLevel level, Vec3 at, BlockState what, int count, double spread) {
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, what), at.x, at.y, at.z, count, spread, spread, spread, 0.12);
    }

    public List<Piece> pieces() {
        return pieces;
    }

    /** How far over it is, in radians. */
    public double angle(float partialTick) {
        TreeFall falling = fall;
        return falling == null ? 0 : angleBefore + (falling.angle() - angleBefore) * partialTick;
    }

    /** Which way it falls. */
    private Vec3 way() {
        double yaw = Math.toRadians(getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> data) {
        super.onSyncedDataUpdated(data);
        if (DATA_BLOCKS.equals(data)) {
            List<Integer> in = entityData.get(DATA_BLOCKS);
            List<Piece> read = new ArrayList<>();
            for (int i = 0; i + 1 < in.size(); i += 2) {
                int at = in.get(i);
                read.add(new Piece(new BlockPos((at & 63) - HALF, at >> 12, (at >> 6 & 63) - HALF), Block.stateById(in.get(i + 1))));
            }
            pieces = List.copyOf(read);
        }
    }

    @Override
    public void tick() {
        super.tick();
        TreeFall falling = fall;
        if (falling == null) {
            falling = new TreeFall(entityData.get(DATA_HEIGHT), entityData.get(DATA_PUSH));
            fall = falling;
        }
        angleBefore = falling.angle();
        falling.tick();
        if (falling.isDown() && level() instanceof ServerLevel level) {
            land(level);
        }
    }

    /** Where a piece is once the tree lies flat. */
    private Vec3 lying(Piece piece) {
        Vec3 way = way();
        Vec3 aside = new Vec3(way.z, 0, -way.x);
        double along = piece.from.getX() * way.x + piece.from.getZ() * way.z;
        double across = piece.from.getX() * aside.x + piece.from.getZ() * aside.z;
        return position().add(way.scale(piece.from.getY() + 1.0)).add(aside.scale(across)).add(0, Math.max(0.2, 0.5 - along), 0);
    }

    private void land(ServerLevel level) {
        Map<Item, Integer> logs = new HashMap<>();
        for (int i = 0; i < pieces.size(); i++) {
            Piece piece = pieces.get(i);
            boolean log = piece.state.is(BlockTags.LOGS);
            if (log) {
                logs.merge(piece.state.getBlock().asItem(), 1, Integer::sum);
            }
            if (log || i % 3 == 0) {
                chips(level, lying(piece), piece.state, log ? 14 : 8, 0.4);
            }
        }
        double height = entityData.get(DATA_HEIGHT);
        Vec3 way = way();
        Vec3 middle = position().add(way.scale(height / 2)).add(0, 0.5, 0);
        for (Map.Entry<Item, Integer> each : logs.entrySet()) {
            for (int left = each.getValue(); left > 0; left -= each.getKey().getDefaultMaxStackSize()) {
                level.addFreshEntity(new ItemEntity(level, middle.x, middle.y, middle.z,
                        new ItemStack(each.getKey(), Math.min(left, each.getKey().getDefaultMaxStackSize()))));
            }
        }
        DamageSource source = level.damageSources().fallingBlock(this);
        for (LivingEntity under : level.getEntitiesOfClass(LivingEntity.class, new AABB(position(), position().add(way.scale(height))).inflate(WIDTH, 2, WIDTH),
                e -> !(e.getVehicle() instanceof VehicleEntity))) {
            Vec3 to = under.position().subtract(position());
            double along = to.dot(way);
            if (along > 0 && along < height && Math.abs(to.x * way.z - to.z * way.x) < WIDTH) {
                under.hurtServer(level, source, CRUSH);
            }
        }
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0f, 0.5f);
        level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.GENERIC_BIG_FALL, SoundSource.BLOCKS, 1.6f, 0.5f);
        discard();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        return false;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_BLOCKS, List.of());
        builder.define(DATA_HEIGHT, 1.0f);
        builder.define(DATA_PUSH, 0.0f);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
    }
}
