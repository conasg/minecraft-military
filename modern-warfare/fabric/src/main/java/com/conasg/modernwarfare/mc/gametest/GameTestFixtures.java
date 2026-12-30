package com.conasg.modernwarfare.mc.gametest;

import com.conasg.modernwarfare.mc.vehicle.Shells;
import com.conasg.modernwarfare.mc.munition.ChaffDecoyManager;
import com.conasg.modernengineering.api.EngineeringNetworkApi;
import com.conasg.modernengineering.core.CableType;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.mc.BatteryBlockEntity;
import com.conasg.modernwarfare.mc.CiwsBlockEntity;
import com.conasg.modernwarfare.mc.CruiseMissileEntity;
import com.conasg.modernwarfare.mc.CruiseMissileItem;
import com.conasg.modernwarfare.mc.DroneEntity;
import com.conasg.modernwarfare.mc.DroneType;
import com.conasg.modernwarfare.mc.LaserTurretBlockEntity;
import com.conasg.modernwarfare.mc.ModernWarfareRegistries;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.network.FpvSessions;
import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;
import team.reborn.energy.api.EnergyStorage;

/** Shared scenario builders used across the in-engine integration suites. */
final class GameTestFixtures {
    private GameTestFixtures() {
    }

    static GameTestAssertException assertFail(String message) {
        return new GameTestAssertException(Component.literal(message), 0);
    }

    static long insertEnergy(RadarBlockEntity radar, long amount) {
        return insertEnergy(radar.getEnergy(), amount);
    }

    static long insertEnergy(EnergyStorage storage, long amount) {
        try (Transaction tx = Transaction.openOuter()) {
            long inserted = storage.insert(amount, tx);
            tx.commit();
            return inserted;
        }
    }

    static CompoundTag saveEntity(Entity entity) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, entity.registryAccess());
        entity.saveWithoutId(out);
        return out.buildResult();
    }

    static void loadEntity(Entity entity, CompoundTag tag) {
        entity.load(TagValueInput.create(ProblemReporter.DISCARDING, entity.registryAccess(), tag));
    }

    static void loadBlockEntity(BlockEntity be, CompoundTag tag, HolderLookup.Provider registries) {
        be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, registries, tag));
    }

    static BlockEntity blockEntity(GameTestHelper helper, BlockPos relPos) {
        return helper.getLevel().getBlockEntity(helper.absolutePos(relPos));
    }

    static void connectData(GameTestHelper helper, BlockPos relA, BlockPos relB) {
        EngineeringNetworkApi.connectBlocks(
                helper.getLevel(), helper.absolutePos(relA), helper.absolutePos(relB), CableType.DATA);
    }

    static void connectPower(GameTestHelper helper, BlockPos relA, BlockPos relB) {
        EngineeringNetworkApi.connectBlocks(
                helper.getLevel(), helper.absolutePos(relA), helper.absolutePos(relB), CableType.POWER);
    }

    static void connectCombined(GameTestHelper helper, BlockPos relA, BlockPos relB) {
        EngineeringNetworkApi.connectBlocks(
                helper.getLevel(), helper.absolutePos(relA), helper.absolutePos(relB), CableType.COMBINED);
    }

    /** Put radars left behind by earlier test batches into EMCON so they don't intercept our test flight. */
    static void silenceForeignRadars(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        int cx0 = (origin.getX() - 256) >> 4;
        int cx1 = (origin.getX() + 256) >> 4;
        int cz0 = (origin.getZ() - 256) >> 4;
        int cz1 = (origin.getZ() + 256) >> 4;
        for (int cx = cx0; cx <= cx1; cx++) {
            for (int cz = cz0; cz <= cz1; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be instanceof RadarBlockEntity radar) {
                        radar.applyConfig(false, 0);
                    }
                }
            }
        }
    }

    static MissileConfig demoConfig() {
        return MissileConfig.builder()
                .gravity(20).maxThrustAccel(14).dragCoeff(0.07).aeroTurnCoeff(0.25).maxLateralG(8)
                .ejectSpeed(9).ignitionDelay(0.25).clearanceHeight(2).tipOverTime(0.4)
                .acquisitionExitSpeed(11)
                .cruiseClearance(4).lookAhead(8)
                .maxClimbAngleRad(Math.toRadians(35)).maxDescentAngleRad(Math.toRadians(25))
                .terminalRange(16).popUpHeight(5).commitRange(9)
                .hitRadius(2.5).maxFlightTime(25).minWorldY(-2048)
                .build();
    }

    static CruiseMissileEntity spawnHoverTarget(GameTestHelper helper, BlockPos relPos) {
        ServerLevel level = helper.getLevel();
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(relPos));
        CruiseMissileEntity target = new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        target.setPos(at.x, at.y, at.z);
        level.addFreshEntity(target);
        return target;
    }

    static void assertWarhead(Item round, String expectedId) {
        String got = CruiseMissileItem.warheadOf(new ItemStack(round)).id();
        if (!expectedId.equals(got)) {
            throw assertFail("round should carry " + expectedId + " warhead, got " + got);
        }
    }

    /**
     * Takes away shells and decoys in the air, and the guns, lasers and batteries that finished tests have left standing
     * nearby. They are still loaded and
     * shoot at anything that flies. Only for batches in which no other test has any.
     */
    static void clearTheAir(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Shells.clear(level);
        ChaffDecoyManager.clear(level);
        removeForeignGuns(helper);
        // Land with an old battery on it may be loaded only later
        for (int ticks = 5; ticks <= 60; ticks += 5) {
            helper.runAfterDelay(ticks, () -> removeForeignGuns(helper));
        }
    }

    /** The same for the whole test. Whatever flies far loads land with old batteries on it all the way. */
    static void keepTheAirClear(GameTestHelper helper) {
        clearTheAir(helper);
        helper.onEachTick(() -> {
            if (helper.getTick() % 5 == 0) {
                removeForeignGuns(helper);
            }
        });
    }

    private static void removeForeignGuns(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos middle = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO));
        for (int cx = middle.x() - 16; cx <= middle.x() + 16; cx++) {
            for (int cz = middle.z() - 16; cz <= middle.z() + 16; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : List.copyOf(level.getChunk(cx, cz).getBlockEntities().values())) {
                    if ((be instanceof CiwsBlockEntity || be instanceof LaserTurretBlockEntity || be instanceof BatteryBlockEntity)
                            && !helper.getBounds().contains(Vec3.atCenterOf(be.getBlockPos()))) {
                        level.removeBlock(be.getBlockPos(), false);
                    }
                }
            }
        }
    }

    static void loadRockets(BatteryBlockEntity battery, int count) {
        for (int i = 0; i < count; i++) {
            battery.magazine().setItem(i, new ItemStack(ModernWarfareRegistries.INTERCEPTOR_ROCKET_ITEM));
        }
    }

    static BallisticConfig demoBallisticConfig() {
        return BallisticConfig.builder()
                .gravity(20).boostAccel(30).burnTime(2.0).pitchOverStart(0.4)
                .dragCoeff(0.0001).ejectSpeed(8)
                .hitRadius(3).maxFlightTime(30).minWorldY(-2048).reentryHandoff(30)
                .build();
    }

    static com.conasg.modernwarfare.core.math.Vec3 corePos(Vec3 value) {
        return new com.conasg.modernwarfare.core.math.Vec3(value.x, value.y, value.z);
    }

    /** Teams go by name, so two players must never share one. */
    private static final AtomicInteger PLAYERS = new AtomicInteger();

    /** Creates a creative player with a real server-side connection and player-list entry. */
    static ServerPlayer connectedPlayer(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(UUID.randomUUID(), "mw-test-" + PLAYERS.incrementAndGet()), false);
        ServerPlayer player = new ServerPlayer(
                level.getServer(), level, cookie.gameProfile(), cookie.clientInformation()) {
            @Override
            public boolean isSpectator() {
                return false;
            }

            @Override
            public boolean isCreative() {
                return true;
            }
        };
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        // Such a channel keeps or queues whatever is sent through it, and these players stay until the server stops: that is
        // gigabytes. So nothing may get as far as the channel itself
        new EmbeddedChannel(connection).pipeline().addFirst(new ChannelOutboundHandlerAdapter() {
            @Override
            public void write(ChannelHandlerContext context, Object message, ChannelPromise promise) {
                ReferenceCountUtil.release(message);
                promise.setSuccess();
            }
        });
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        return player;
    }

    static DroneEntity pilotedDrone(GameTestHelper helper, BlockPos droneRel) {
        return pilotedDrone(helper, droneRel, DroneType.SURVEILLANCE);
    }

    static DroneEntity pilotedDrone(GameTestHelper helper, BlockPos droneRel, DroneType type) {
        ServerLevel level = helper.getLevel();
        DroneEntity drone = new DroneEntity(ModernWarfareRegistries.DRONE, level);
        drone.setDroneType(type);
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(droneRel));
        drone.setPos(at.x, at.y, at.z);
        level.addFreshEntity(drone);

        ServerPlayer pilot = connectedPlayer(helper);
        Vec3 stand = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        pilot.setPos(stand.x, stand.y, stand.z);
        ItemStack controller = new ItemStack(ModernWarfareRegistries.DRONE_CONTROLLER);
        controller.set(ModernWarfareRegistries.PAIRED_DRONE, drone.getUUID());
        pilot.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, controller);
        if (!FpvSessions.start(pilot, drone)) {
            throw assertFail("FPV session should start");
        }
        if (!FpvSessions.isPiloting(pilot)) {
            throw assertFail("others should see the pilot in goggles");
        }
        return drone;
    }
}
