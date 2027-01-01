package com.conasg.modernwarfare.mc.ragdoll;

import com.conasg.modernwarfare.core.ragdoll.BodyPart;
import com.conasg.modernwarfare.core.ragdoll.BodyPose;
import com.conasg.modernwarfare.core.ragdoll.GetUp;
import com.conasg.modernwarfare.core.ragdoll.Obstacles;
import com.conasg.modernwarfare.core.ragdoll.Ragdoll;
import com.conasg.modernwarfare.core.vehicle.Box;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.medic.Wounds;
import com.conasg.modernwarfare.mc.parachute.Parachutes;
import com.conasg.modernwarfare.mc.stance.Lying;
import com.conasg.modernwarfare.mc.vehicle.OnFoot;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * People who were knocked off their feet, or who died. The server works out how each body falls, moves the player along with
 * it and tells everybody how it lies, every tick. Their own game has no say in where they are until they stand again.
 */
public final class Ragdolls {

    /** Kept by every player, in every game. */
    public interface Holder {
        boolean modernWarfare$isDown();

        void modernWarfare$setDown(boolean down);
    }

    private static final ResourceKey<DamageType> RUN_OVER = ResourceKey.create(Registries.DAMAGE_TYPE, ModernWarfare.id("run_over"));
    /** An explosion that pushes less than this, in blocks per second, only makes them stagger. */
    private static final double BLAST_FELLS = 5.5;
    private static final double BLAST_MOST = 17;
    /** Seconds they stay down after they lie still. */
    private static final double DAZED = 0.55;
    /** The same for somebody who was brought back, and how hard the shock makes them start, in kilograms times blocks per second. */
    private static final double COMES_TO = 1.3;
    private static final double JOLT = 75;
    /** They try to get up after this long, whatever they lie on. */
    private static final double LONG = 7;
    private static final double SWIMS_AFTER = 0.7;
    private static final int HURT_AGAIN = 10;
    /** Someone who falls further than this, in blocks, is hurt. */
    private static final double HARMLESS_FALL = 2.5;
    private static final double RUN_OVER_HURTS = 4;
    private static final int CLEAR_OF_WRECK = 30;
    private static final Map<UUID, Down> ALL = new ConcurrentHashMap<>();

    private static final class Down {
        private final ServerPlayer player;
        private Ragdoll doll;
        @Nullable
        private GetUp up;
        private BodyPose pose;
        private double since;
        private double swims;
        private double dazed;
        private int sinceHurt;
        private int sinceHeard = 100;
        private int asleep;
        @Nullable
        private VehicleEntity leaves;
        private int leavesFor;

        private Down(ServerPlayer player, BodyPose pose) {
            this.player = player;
            this.pose = pose;
            this.doll = new Ragdoll(pose, !isLimp(player), player.getRandom().nextLong());
            this.dazed = DAZED + player.getRandom().nextDouble() * 0.4;
        }
    }

    private Ragdolls() {
    }

    public static void register() {
        RagdollPayloads.register();
        ServerTickEvents.END_SERVER_TICK.register(server -> tick());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> ALL.clear());
        ServerLivingEntityEvents.AFTER_DEATH.register((who, source) -> {
            if (who instanceof ServerPlayer player) {
                die(player);
            }
        });
    }

    /** Whether somebody is off their feet, in any game. */
    public static boolean is(@Nullable Entity who) {
        return who instanceof Holder holder && holder.modernWarfare$isDown();
    }

    public static void mark(Player player, boolean down) {
        if (player instanceof Holder holder) {
            holder.modernWarfare$setDown(down);
        }
    }

    /** How somebody lies, as the server knows it. */
    @Nullable
    public static BodyPose pose(Entity who) {
        Down down = ALL.get(who.getUUID());
        return down == null || down.player != who ? null : down.pose;
    }

    /** What falls there, for the body that stays. */
    @Nullable
    public static Ragdoll doll(ServerPlayer who) {
        Down down = ALL.get(who.getUUID());
        return down == null || down.player != who ? null : down.doll;
    }

    public static boolean canFall(ServerPlayer player) {
        return !player.isSpectator() && !player.isPassenger() && !player.isSleeping() && !player.isFallFlying() && !player.getAbilities().flying
                && OnFoot.of(player) == null && Parachutes.of(player) == null;
    }

    // --- What fells them -----------------------------------------------------------------------

    /**
     * Something knocks them down, or throws them about once more.
     *
     * @param velocity blocks per second
     * @param low      how low it catches them, see {@link Ragdoll#hurl}
     * @return whether they fell
     */
    public static boolean knock(ServerPlayer player, Vec3 velocity, double low) {
        Down down = fall(player);
        if (down == null) {
            return false;
        }
        down.doll.hurl(Conv.core(velocity), low);
        return true;
    }

    /**
     * An explosion pushes them.
     *
     * @param push blocks per tick, as the game counts it.
     * @return whether it threw them over
     */
    public static boolean blast(ServerPlayer player, Vec3 push) {
        if (push.length() * 20 < (is(player) ? 1 : BLAST_FELLS)) {
            return false;
        }
        return knock(player, thrown(push), 0.45);
    }

    /** How fast an explosion throws a body, in blocks per second, that pushes it by so many blocks per tick. */
    public static Vec3 thrown(Vec3 push) {
        double thrown = Math.min(BLAST_MOST, 2 + push.length() * 20 * 0.65);
        Vec3 way = push.normalize();
        return new Vec3(way.x * thrown, Math.max(way.y * thrown, 1.5 + thrown * 0.28), way.z * thrown);
    }

    /** Somebody is thrown out of a vehicle that breaks up. */
    public static void throwFrom(VehicleEntity vehicle, ServerPlayer player) {
        var random = player.getRandom();
        Vec3 middle = vehicle.getBoundingBox().getCenter();
        Vec3 out = player.position().subtract(middle).multiply(1, 0, 1);
        out = out.lengthSqr() < 0.01 ? new Vec3(random.nextGaussian(), 0, random.nextGaussian()) : out;
        Vec3 velocity = Conv.mc(vehicle.state().velocity()).scale(0.8).add(out.normalize().scale(3.5 + random.nextDouble() * 3)).add(0, 5.5 + random.nextDouble() * 3, 0);
        if (knock(player, velocity, random.nextDouble() - 0.5)) {
            Down down = ALL.get(player.getUUID());
            down.leaves = vehicle;
            down.leavesFor = CLEAR_OF_WRECK;
        }
    }

    /**
     * A bullet or the like strikes a body that lies or falls there.
     *
     * @param push kilograms times blocks per second
     */
    public static void strike(Entity who, Vec3 where, Vec3 push) {
        Down down = ALL.get(who.getUUID());
        if (down != null && down.player == who && down.up == null) {
            down.doll.strike(Conv.core(where), Conv.core(push));
            down.asleep = 0;
        }
    }

    /** Whether they have no strength left: dead, or as good as dead. */
    private static boolean isLimp(Player player) {
        return !player.isAlive() || Wounds.is(player);
    }

    /** Somebody who is wounded goes limp. */
    public static void fell(ServerPlayer player) {
        Down down = fall(player);
        if (down != null) {
            down.up = null;
            down.doll.die();
        }
    }

    /** A shock brings them back. They come to, and then get up. */
    public static void wake(ServerPlayer player) {
        Down down = ALL.get(player.getUUID());
        if (down != null && down.player == player) {
            down.doll = new Ragdoll(down.pose, true, player.getRandom().nextLong());
            down.doll.strike(down.pose.at(BodyPart.TORSO), new com.conasg.modernwarfare.core.math.Vec3(0, JOLT, 0));
            down.since = 0;
            down.asleep = 0;
            down.dazed = COMES_TO;
        }
    }

    private static void die(ServerPlayer player) {
        VehicleEntity wreck = player.getVehicle() instanceof VehicleEntity vehicle && vehicle.damage().isWreck() ? vehicle : null;
        if (wreck != null) {
            player.stopRiding();
            throwFrom(wreck, player);
        }
        Down down = fall(player);
        if (down != null) {
            down.doll.die();
        }
    }

    @Nullable
    private static Down fall(ServerPlayer player) {
        Down down = ALL.get(player.getUUID());
        if (down != null && down.player == player) {
            if (down.up != null) { // knocked down again while getting up
                down.doll = new Ragdoll(down.pose, !isLimp(player), player.getRandom().nextLong());
                down.up = null;
            }
            down.since = 0;
            down.asleep = 0;
            return down;
        }
        if (!canFall(player)) {
            return null;
        }
        double yaw = -Math.toRadians(player.yBodyRot);
        BodyPose pose = Lying.is(player) ? BodyPose.lying(Conv.core(player.position()), yaw) : BodyPose.standing(Conv.core(player.position()), yaw);
        down = new Down(player, pose);
        down.doll.carry(Conv.core(player.getKnownMovement().scale(20)));
        ALL.put(player.getUUID(), down);
        mark(player, true);
        Lying.want(player, false);
        player.stopUsingItem();
        player.setSprinting(false);
        player.closeContainer();
        return down;
    }

    // --- Falling and getting up ----------------------------------------------------------------

    private static void tick() {
        for (Iterator<Down> all = ALL.values().iterator(); all.hasNext(); ) {
            Down down = all.next();
            ServerPlayer player = down.player;
            if (player.isRemoved() || player.hasDisconnected() || player.isSpectator() || player.isPassenger()) {
                all.remove();
                end(down, player.position(), player.getYRot(), false);
            } else if (move(down)) {
                all.remove();
            }
        }
    }

    /** @return whether they are done */
    private static boolean move(Down down) {
        ServerPlayer player = down.player;
        ServerLevel level = player.level();
        down.since += Ragdoll.TICK;
        down.sinceHurt++;
        down.sinceHeard++;
        if (isLimp(player) && down.doll.isAlive()) {
            down.doll.die();
            down.up = null;
        }
        // A body that lies still is only looked at now and then, in case what it lies on is gone
        if (isLimp(player) && down.doll.calm() > 1.5 && ++down.asleep % 20 != 0) {
            if (down.asleep % 10 == 0) {
                tell(down);
            }
            return false;
        }
        List<VehicleEntity> vehicles = new ArrayList<>();
        Obstacles around = around(level, down, vehicles);
        if (down.up != null) {
            down.pose = down.up.tick(-Math.toRadians(player.getYRot()));
            place(down, around);
            if (down.up.isDone()) {
                end(down, Conv.mc(down.up.feet()), (float) -Math.toDegrees(down.up.yaw()), false);
                return true;
            }
            tell(down);
            return false;
        }
        down.doll.tick(around);
        down.pose = down.doll.pose();
        place(down, around);
        feel(level, down, vehicles);
        tell(down);
        if (isLimp(player)) {
            return false;
        }
        down.swims = down.doll.isInWater() ? down.swims + Ragdoll.TICK : 0;
        if (down.swims > SWIMS_AFTER) {
            end(down, player.position(), player.getYRot(), false);
            return true;
        }
        if (down.doll.calm() > down.dazed || (down.since > LONG && down.doll.velocity().length() < 1)) {
            return stand(down, around);
        }
        return false;
    }

    /** They begin to get up. Where there is no room for that, they go on lying there and can crawl away. */
    private static boolean stand(Down down, Obstacles around) {
        int first = down.player.getRandom().nextBoolean() ? 1 : -1;
        for (int foot : new int[] {first, -first}) {
            GetUp up = new GetUp(down.pose, around, foot);
            if (around.hasRoom(up.feet(), 0.28, 1.75)) {
                down.up = up;
                return false;
            }
        }
        var torso = down.pose.at(BodyPart.TORSO);
        Vec3 at = down.player.position();
        if (around.hasRoom(Conv.core(at), 0.3, 1.8)) {
            end(down, at, down.player.getYRot(), false);
            return true;
        }
        var spine = down.pose.turn(BodyPart.TORSO).rotate(com.conasg.modernwarfare.core.math.Vec3.UP);
        end(down, new Vec3(torso.x(), at.y, torso.z()), (float) -Math.toDegrees(Math.atan2(spine.x(), spine.z())), true);
        return true;
    }

    private static void end(Down down, Vec3 at, float yaw, boolean lie) {
        ServerPlayer player = down.player;
        mark(player, false);
        if (player.isAlive() && !player.isRemoved() && !player.isPassenger()) {
            player.setPos(at);
            player.setDeltaMovement(Vec3.ZERO);
            player.resetFallDistance();
            Lying.want(player, lie);
        }
        send(player, new RagdollPayloads.Up(player.getId(), at, yaw, lie));
    }

    /** The player is where the body is. */
    private static void place(Down down, Obstacles around) {
        ServerPlayer player = down.player;
        player.setPos(feet(down.pose, around));
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        player.level().getChunkSource().move(player);
    }

    /** Where the game should think that a body is: under its middle, on the ground. */
    public static Vec3 feet(BodyPose pose, Obstacles around) {
        var torso = pose.at(BodyPart.TORSO);
        double floor = around.floor(torso.x(), torso.z(), torso.y() - 0.1);
        double low = torso.y() - 0.15;
        for (BodyPart part : BodyPart.values()) {
            low = Math.min(low, pose.at(part).y() - 0.12);
        }
        return new Vec3(torso.x(), Double.isNaN(floor) ? low : Math.max(low, floor), torso.z());
    }

    /** What is heard and seen of a body that hits something. @return whether it was hard enough */
    public static boolean thud(ServerLevel level, Vec3 at, double slap) {
        if (slap <= 2.8) {
            return false;
        }
        float loud = (float) Math.clamp(slap * 0.09, 0.2, 1.0);
        level.playSound(null, at.x, at.y, at.z, slap > 8 ? SoundEvents.PLAYER_BIG_FALL : SoundEvents.PLAYER_SMALL_FALL,
                SoundSource.PLAYERS, loud, 0.75f + level.getRandom().nextFloat() * 0.15f);
        BlockPos under = BlockPos.containing(at.x, at.y - 0.3, at.z);
        BlockState ground = level.getBlockState(under);
        if (!ground.isAir()) {
            level.playSound(null, under, ground.getSoundType().getFallSound(), SoundSource.PLAYERS, loud, 0.7f);
            if (slap > 5) {
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z,
                        (int) Math.min(40, slap * 2.5), 0.35, 0.05, 0.35, 0.05);
            }
        }
        return true;
    }

    /** What it does to them to land, hit a wall or go under a wheel, and what is heard of it. */
    private static void feel(ServerLevel level, Down down, List<VehicleEntity> vehicles) {
        ServerPlayer player = down.player;
        if (down.sinceHeard > 4 && thud(level, player.position(), down.doll.slap())) {
            down.sinceHeard = 0;
        }
        if (!player.isAlive() || down.sinceHurt < HURT_AGAIN) {
            return;
        }
        double over = down.doll.runOver();
        double fell = down.doll.blow() * down.doll.blow() / (2 * Ragdoll.GRAVITY) - HARMLESS_FALL;
        if (over > RUN_OVER_HURTS && !vehicles.isEmpty()) {
            VehicleEntity vehicle = vehicles.getFirst();
            for (VehicleEntity other : vehicles) {
                vehicle = other.distanceToSqr(player) < vehicle.distanceToSqr(player) ? other : vehicle;
            }
            down.sinceHurt = 0;
            player.hurtServer(level, new DamageSource(level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(RUN_OVER), vehicle, vehicle.driverSeat()),
                    (float) ((over - RUN_OVER_HURTS) * 1.1));
        } else if (fell > 0) {
            down.sinceHurt = 0;
            player.hurtServer(level, level.damageSources().fall(), (float) fell);
        }
    }

    /** They were hurt by what threw them, so not again by the same blow. */
    public static void spare(ServerPlayer player) {
        Down down = ALL.get(player.getUUID());
        if (down != null) {
            down.sinceHurt = 0;
        }
    }

    private static Obstacles around(ServerLevel level, Down down, List<VehicleEntity> vehicles) {
        if (down.leavesFor > 0) {
            down.leavesFor--;
        } else {
            down.leaves = null;
        }
        return around(level, down.pose, down.up == null ? down.doll.velocity().scale(Ragdoll.TICK * 1.5) : com.conasg.modernwarfare.core.math.Vec3.ZERO, down.leaves, vehicles);
    }

    /**
     * Everything that a body could meet in the next tick.
     *
     * @param ahead    how far it will move
     * @param leaves   a vehicle it is just falling out of
     * @param vehicles gets all that are near
     */
    public static Obstacles around(ServerLevel level, BodyPose pose, com.conasg.modernwarfare.core.math.Vec3 ahead, @Nullable VehicleEntity leaves, List<VehicleEntity> vehicles) {
        var middle = pose.at(BodyPart.TORSO);
        AABB room = new AABB(middle.x(), middle.y(), middle.z(), middle.x(), middle.y(), middle.z()).expandTowards(Conv.mc(ahead)).inflate(1.7, 2.1, 1.7);
        List<Box> blocks = new ArrayList<>();
        double water = Obstacles.DRY;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(room.getMinPosition()), BlockPos.containing(room.getMaxPosition()))) {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            if (chunk == null) {
                blocks.add(new Box(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY() + 1, pos.getZ() + 1)); // as good as a wall
                continue;
            }
            BlockState block = chunk.getBlockState(pos);
            if (block.isAir()) {
                continue;
            }
            for (AABB b : block.getCollisionShape(level, pos).toAabbs()) {
                blocks.add(new Box(pos.getX() + b.minX, pos.getY() + b.minY, pos.getZ() + b.minZ, pos.getX() + b.maxX, pos.getY() + b.maxY, pos.getZ() + b.maxZ));
            }
            FluidState fluid = block.getFluidState();
            if (fluid.is(FluidTags.WATER) && Math.abs(pos.getX() + 0.5 - middle.x()) < 0.8 && Math.abs(pos.getZ() + 0.5 - middle.z()) < 0.8) {
                water = Math.max(water, pos.getY() + fluid.getHeight(level, pos));
            }
        }
        List<Obstacles.Mover> movers = new ArrayList<>();
        for (VehicleEntity vehicle : level.getEntitiesOfClass(VehicleEntity.class, room.inflate(1), v -> v != leaves)) {
            vehicles.add(vehicle);
            movers.add(new Obstacles.Mover(vehicle.spec(), vehicle.state()));
        }
        return new Obstacles(blocks, movers, water);
    }

    private static void tell(Down down) {
        send(down.player, new RagdollPayloads.Lies(down.player.getId(), down.player.position(), down.pose));
    }

    private static void send(ServerPlayer about, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        for (ServerPlayer viewer : PlayerLookup.tracking(about)) {
            if (viewer != about && ServerPlayNetworking.canSend(viewer, payload.type())) {
                ServerPlayNetworking.send(viewer, payload);
            }
        }
        if (ServerPlayNetworking.canSend(about, payload.type())) {
            ServerPlayNetworking.send(about, payload);
        }
    }
}
