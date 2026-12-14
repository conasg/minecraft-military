package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernwarfare.mc.RadarBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Cached set of radars reachable from one installation consumer. */
public final class RadarLinks {

    private static final String RADARS_KEY = "Radars";
    private static final String LEGACY_RADAR_KEY = "Radar";

    private final BlockEntity owner;
    private final int refreshInterval;
    private final Runnable onChanged;
    private final List<BlockPos> positions = new ArrayList<>();
    private int refreshTimer;

    public RadarLinks(BlockEntity owner, int refreshInterval, boolean refreshImmediately, Runnable onChanged) {
        this.owner = owner;
        this.refreshInterval = refreshInterval;
        this.refreshTimer = refreshImmediately ? refreshInterval : 0;
        this.onChanged = onChanged;
    }

    public List<RadarBlockEntity> tickAndResolve(ServerLevel level) {
        if (++refreshTimer >= refreshInterval) {
            refreshTimer = 0;
            refresh();
        }
        return resolve(level);
    }

    public void refresh() {
        Level level = owner.getLevel();
        if (level == null || level.isClientSide()) {
            return;
        }
        List<BlockPos> resolved = CableNetwork.findRadars(level, owner.getBlockPos());
        if (!resolved.equals(positions)) {
            positions.clear();
            positions.addAll(resolved);
            onChanged.run();
        }
    }

    public List<RadarBlockEntity> resolve(ServerLevel level) {
        List<RadarBlockEntity> radars = new ArrayList<>(positions.size());
        for (BlockPos pos : positions) {
            if (level.getBlockEntity(pos) instanceof RadarBlockEntity radar) {
                radars.add(radar);
            }
        }
        return radars;
    }

    @Nullable
    public BlockPos primary() {
        return positions.isEmpty() ? null : positions.get(0);
    }

    public List<BlockPos> positions() {
        return List.copyOf(positions);
    }

    public boolean contains(BlockPos radar) {
        return positions.contains(radar);
    }

    public boolean sharesRadarWith(RadarLinks other) {
        for (BlockPos radar : positions) {
            if (other.positions.contains(radar)) {
                return true;
            }
        }
        return false;
    }

    public void save(ValueOutput out) {
        out.store(RADARS_KEY, BlockPos.CODEC.listOf(), List.copyOf(positions));
    }

    public void load(ValueInput in) {
        positions.clear();
        in.read(RADARS_KEY, BlockPos.CODEC.listOf()).ifPresent(list -> {
            for (BlockPos pos : list) {
                positions.add(pos.immutable());
            }
        });
        if (positions.isEmpty()) {
            in.getLong(LEGACY_RADAR_KEY).ifPresent(packed -> positions.add(BlockPos.of(packed)));
        }
    }
}
