package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.core.world.Outward;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Starts the land round an explosion a few chunks at a time, from the middle outwards. Land that has never run before has a lot
 * waiting to be done, mostly leaves, and hundreds of such chunks starting in the same tick stop the server for a moment.
 */
final class LandWaker {

    /** Chunks started in one tick, over all explosions. More than a dozen can be felt where there is forest. */
    static final int PER_TICK = 12;
    /** A ticket of this radius makes the one chunk in its middle run in full, creatures too. */
    private static final int ONE_CHUNK = 2;
    /** Whoever wants the land asks again every {@link BlastChunkTickets#REFRESH_INTERVAL_TICKS}. */
    private static final int FORGOTTEN_AFTER = BlastChunkTickets.REFRESH_INTERVAL_TICKS + 5;

    private static final List<Wave> WAVES = new ArrayList<>();

    private LandWaker() {
    }

    static void ask(ServerLevel level, ChunkPos middle, int radius) {
        int now = level.getServer().getTickCount();
        for (Wave wave : WAVES) {
            if (wave.level == level && wave.radius == radius && wave.middle.equals(middle)) {
                wave.askedAt = now;
                return;
            }
        }
        WAVES.add(new Wave(level, middle, radius, now));
    }

    static void tick(MinecraftServer server) {
        if (WAVES.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        WAVES.removeIf(wave -> now - wave.askedAt > FORGOTTEN_AFTER);
        for (Wave wave : WAVES) {
            if ((now - wave.startedAt) % BlastChunkTickets.REFRESH_INTERVAL_TICKS == 0) {
                wave.keep();
            }
        }
        // In turn, so that the middle of each explosion comes before the edge of any
        List<Wave> going = new ArrayList<>(WAVES);
        int left = PER_TICK;
        while (left > 0 && !going.isEmpty()) {
            Iterator<Wave> turn = going.iterator();
            while (left > 0 && turn.hasNext()) {
                if (turn.next().startNext()) {
                    left--;
                } else {
                    turn.remove();
                }
            }
        }
    }

    static void clear() {
        WAVES.clear();
    }

    private static final class Wave {
        private final ServerLevel level;
        private final ChunkPos middle;
        private final int radius;
        private final int startedAt;
        private final List<Outward.Step> steps;
        private int askedAt;
        private int started;

        private Wave(ServerLevel level, ChunkPos middle, int radius, int now) {
            this.level = level;
            this.middle = middle;
            this.radius = radius;
            this.startedAt = now;
            this.askedAt = now;
            this.steps = Outward.within(radius);
        }

        /** Starts the next chunk that does not run yet. False once all of them do. */
        private boolean startNext() {
            while (started < steps.size()) {
                ChunkPos chunk = chunk(started++);
                boolean runs = level.isPositionEntityTicking(chunk.getWorldPosition());
                start(chunk);
                if (!runs) {
                    return true;
                }
            }
            return false;
        }

        private void keep() {
            if (started == steps.size()) {
                level.getChunkSource().addTicketWithRadius(BlastChunkTickets.BLAST, middle, radius);
                return;
            }
            for (int i = 0; i < started; i++) {
                start(chunk(i));
            }
        }

        private void start(ChunkPos chunk) {
            level.getChunkSource().addTicketWithRadius(BlastChunkTickets.BLAST, chunk, ONE_CHUNK);
        }

        private ChunkPos chunk(int step) {
            Outward.Step by = steps.get(step);
            return new ChunkPos(middle.x() + by.x(), middle.z() + by.z());
        }
    }
}
