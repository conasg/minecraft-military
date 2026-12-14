package com.conasg.acoustics.mc.gametest;

import com.conasg.acoustics.core.AcousticLod;
import com.conasg.acoustics.mc.Acoustics;
import com.conasg.acoustics.mc.AcousticsServer;
import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Headless in-engine Fabric GameTests for {@code :acoustics:fabric}.
 */
public final class AcousticsGameTests {

    private AcousticsGameTests() {}

    public static void register() {
        reg("long_range_emission_does_not_load_chunks", AcousticsGameTests::longRangeEmissionDoesNotLoadChunks);
        reg("low_energy_emission_culled_at_long_range", AcousticsGameTests::lowEnergyEmissionCulledAtLongRange);
        reg("lod_tier_assignment_across_distances", AcousticsGameTests::lodTierAssignmentAcrossDistances);
        reg("multi_emission_burst_stress", AcousticsGameTests::multiEmissionBurstStress);
    }

    private static void reg(String name, Consumer<GameTestHelper> test) {
        Registry.register(BuiltInRegistries.TEST_FUNCTION, Acoustics.id(name), test);
    }

    /**
     * Verifies a 1,024-block energetic emission dispatches to an audible player while leaving
     * BOTH the distant origin chunk and intermediate chunks completely unloaded.
     */
    private static void longRangeEmissionDoesNotLoadChunks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 base = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        ServerPlayer listener = spawnConnectedPlayer(level, "acoustics-far", base.x, base.y, base.z);

        try {
            // Pick a target 1,024 blocks away on +X in guaranteed-unloaded space
            double targetX = base.x + 1_024.0;
            double targetY = base.y;
            double targetZ = base.z;
            double midX = base.x + 512.0;

            int targetCx = ((int) Math.floor(targetX)) >> 4;
            int targetCz = ((int) Math.floor(targetZ)) >> 4;
            int midCx = ((int) Math.floor(midX)) >> 4;

            if (level.hasChunk(targetCx, targetCz)) {
                throw fail("Precondition failed: target chunk (" + targetCx + "," + targetCz + ") was already loaded");
            }
            if (level.hasChunk(midCx, targetCz)) {
                throw fail("Precondition failed: intermediate chunk (" + midCx + "," + targetCz + ") was already loaded");
            }

            AcousticsServer.DispatchSummary summary =
                    AcousticsServer.emitExplosion(level, targetX, targetY, targetZ, 500.0, 42L);

            AcousticsServer.Recipient rec = findRecipient(summary, listener.getUUID());
            if (rec == null) {
                throw fail("500 MJ explosion at 1,024 blocks should be audible to listener");
            }
            if (rec.lod() != AcousticLod.LOW) {
                throw fail("Expected LOW LOD at 1,024 blocks, got " + rec.lod());
            }
            if (Math.abs(rec.distanceBlocks() - 1_024.0) > 4.0) {
                throw fail("Expected distance ~1024 blocks, got " + rec.distanceBlocks());
            }

            if (level.hasChunk(targetCx, targetCz)) {
                throw fail("Origin chunk was loaded by long-range acoustic emission!");
            }
            if (level.hasChunk(midCx, targetCz)) {
                throw fail("Intermediate chunk was loaded by long-range acoustic emission!");
            }
            helper.succeed();
        } finally {
            disconnectPlayer(level, listener);
        }
    }

    /**
     * Verifies a low-energy (0.5 MJ) impulse 1,000 blocks away is cleanly culled on the server
     * without loading the distant chunk.
     */
    private static void lowEnergyEmissionCulledAtLongRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 base = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        ServerPlayer listener = spawnConnectedPlayer(level, "acoustics-cull", base.x, base.y, base.z);

        try {
            double targetX = base.x + 1_000.0;
            double targetY = base.y;
            double targetZ = base.z;
            int targetCx = ((int) Math.floor(targetX)) >> 4;
            int targetCz = ((int) Math.floor(targetZ)) >> 4;

            AcousticsServer.DispatchSummary summary =
                    AcousticsServer.emitExplosion(level, targetX, targetY, targetZ, 0.5, 7L);

            if (findRecipient(summary, listener.getUUID()) != null) {
                throw fail("0.5 MJ explosion at 1,000 blocks should be culled on server");
            }
            if (summary.culledPlayerCount() < 1) {
                throw fail("Expected at least 1 culled player, got " + summary.culledPlayerCount());
            }
            if (level.hasChunk(targetCx, targetCz)) {
                throw fail("Culled long-range emission loaded target chunk!");
            }
            helper.succeed();
        } finally {
            disconnectPlayer(level, listener);
        }
    }

    /**
     * Verifies exact LOD tiering across close (30 b -> HIGH), mid (220 b -> MEDIUM), and far
     * (950 b -> LOW) listeners for a 100 MJ emission.
     */
    private static void lodTierAssignmentAcrossDistances(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));

        ServerPlayer close = spawnConnectedPlayer(level, "acoustics-30", origin.x + 30.0, origin.y, origin.z);
        ServerPlayer mid = spawnConnectedPlayer(level, "acoustics-220", origin.x + 220.0, origin.y, origin.z);
        ServerPlayer far = spawnConnectedPlayer(level, "acoustics-950", origin.x + 950.0, origin.y, origin.z);

        try {
            AcousticsServer.DispatchSummary summary =
                    AcousticsServer.emitExplosion(level, origin.x, origin.y, origin.z, 100.0, 101L);

            assertLod(summary, close, AcousticLod.HIGH, "30 b");
            assertLod(summary, mid, AcousticLod.MEDIUM, "220 b");
            assertLod(summary, far, AcousticLod.LOW, "950 b");
            helper.succeed();
        } finally {
            disconnectPlayer(level, close);
            disconnectPlayer(level, mid);
            disconnectPlayer(level, far);
        }
    }

    /**
     * Verifies a 16-emission simultaneous burst stress test across close, mid, and 1,200+ block
     * ranges completes cleanly with monotonic event IDs and zero exceptions.
     */
    private static void multiEmissionBurstStress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 base = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));

        List<ServerPlayer> players = new ArrayList<>();
        players.add(spawnConnectedPlayer(level, "acoustics-burst-1", base.x, base.y, base.z));
        players.add(spawnConnectedPlayer(level, "acoustics-burst-2", base.x + 40.0, base.y, base.z + 25.0));

        try {
            int prevId = 0;
            int totalAudibleDispatches = 0;
            double[] energies = {
                    0.5, 2.0, 15.0, 100.0, 250.0, 1_000.0, 5_000.0, 50_000.0,
                    0.5, 10.0, 80.0, 150.0, 500.0, 2_000.0, 10_000.0, 500_000.0
            };
            double[] offsets = {
                    20, 60, 120, 240, 400, 650, 900, 1250,
                    1100, 180, 320, 520, 780, 1050, 1400, 2200
            };

            for (int i = 0; i < 16; i++) {
                double ang = i * (Math.PI / 8.0);
                double ex = base.x + Math.cos(ang) * offsets[i];
                double ez = base.z + Math.sin(ang) * offsets[i];
                AcousticsServer.DispatchSummary s =
                        AcousticsServer.emitExplosion(level, ex, base.y, ez, energies[i], 1000L + i);
                if (s.eventId() <= prevId) {
                    throw fail("Event IDs must strictly increase: prev=" + prevId + " got=" + s.eventId());
                }
                prevId = s.eventId();
                totalAudibleDispatches += s.audibleCount();
            }

            if (totalAudibleDispatches < 24) {
                throw fail("Expected at least 24 audible player dispatches across 16-event burst, got " + totalAudibleDispatches);
            }
            helper.succeed();
        } finally {
            for (ServerPlayer p : players) {
                disconnectPlayer(level, p);
            }
        }
    }

    private static void assertLod(
            AcousticsServer.DispatchSummary summary, ServerPlayer player, AcousticLod expected, String label) {
        AcousticsServer.Recipient r = findRecipient(summary, player.getUUID());
        if (r == null) {
            throw fail("Player at " + label + " was not dispatched");
        }
        if (r.lod() != expected) {
            throw fail("Expected " + expected + " at " + label + ", got " + r.lod()
                    + " (dist=" + r.distanceBlocks() + ")");
        }
    }

    private static AcousticsServer.Recipient findRecipient(AcousticsServer.DispatchSummary summary, UUID id) {
        for (AcousticsServer.Recipient r : summary.audibleRecipients()) {
            if (r.playerId().equals(id)) {
                return r;
            }
        }
        return null;
    }

    private static ServerPlayer spawnConnectedPlayer(
            ServerLevel level, String name, double x, double y, double z) {
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(
                new GameProfile(UUID.randomUUID(), name), false);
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
        new EmbeddedChannel(connection);
        level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.setPos(x, y, z);
        return player;
    }

    private static void disconnectPlayer(ServerLevel level, ServerPlayer player) {
        if (player != null && level.getServer() != null) {
            level.getServer().getPlayerList().remove(player);
        }
    }

    private static GameTestAssertException fail(String message) {
        return new GameTestAssertException(Component.literal(message), 0);
    }
}
