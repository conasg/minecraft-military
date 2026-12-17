package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.mc.wiring.RadarLinks;
import com.conasg.modernwarfare.mc.wiring.WireTerminalBlockEntity;
import com.conasg.modernwarfare.core.sensing.Track;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.List;

/**
 * Drives the siren: re-resolves its wired radars (all of them — the fused early-warning
 * picture), and while armed wails for as long as any of those radars holds a hostile
 * (non-friendly, non-interceptor) track. Detection range is the radar's, engagement range is
 * the battery's — the gap between the two is exactly the warning time the siren buys.
 */
public class SirenBlockEntity extends WireTerminalBlockEntity {
    private static final int RELINK_INTERVAL = 20;

    private boolean armed = true;
    private boolean wailing;
    private final RadarLinks radarLinks;
    private int wailTimer;

    public SirenBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.SIREN_BE, pos, state);
        this.radarLinks = new RadarLinks(this, RELINK_INTERVAL, false, this::setChanged);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, SirenBlockEntity siren) {
        if (level instanceof ServerLevel server) {
            siren.tickServer(server, state);
        }
    }

    private void tickServer(ServerLevel level, BlockState state) {
        boolean shouldWail = !DimensionInterference.isScrambled(level)
                && armed && anyHostileTracked(level, radarLinks.tickAndResolve(level));
        if (shouldWail != wailing) {
            this.wailing = shouldWail;
            this.wailTimer = 0; // a fresh contact wails immediately
            if (state.hasProperty(SirenBlock.LIT)) {
                level.setBlock(getBlockPos(), state.setValue(SirenBlock.LIT, shouldWail), 3);
            }
        }
        if (wailing && --wailTimer <= 0) {
            wailTimer = ModernWarfareSounds.SIREN_PERIOD_TICKS;
            level.playSound(null, getBlockPos(), ModernWarfareSounds.SIREN, SoundSource.BLOCKS,
                    ModernWarfareSounds.SIREN_VOLUME, ModernWarfareSounds.SIREN_PITCH);
        }
    }

    /** Any wired radar holding a track that is neither friendly (IFF) nor one of our interceptors. */
    private boolean anyHostileTracked(ServerLevel level, List<RadarBlockEntity> radars) {
        for (RadarBlockEntity radar : radars) {
            for (Track t : radar.tracks()) {
                Entity e = level.getEntity((int) t.id());
                if (e == null || !e.isAlive()) {
                    continue;
                }
                if (e instanceof CruiseMissileEntity cm && cm.isInterceptor()) {
                    continue;
                }
                if (radar.isFriendly((int) t.id())) {
                    continue;
                }
                return true;
            }
        }
        return false;
    }

    /** Flip armed/disarmed (the operator's right-click); returns the new state. */
    public boolean toggleArmed() {
        this.armed = !armed;
        setChanged();
        return armed;
    }

    public boolean isArmed() {
        return armed;
    }

    @Override
    public String networkDeviceType() {
        return "AIR-RAID SIREN";
    }

    @Override
    public com.conasg.modernengineering.api.DeviceStatus networkStatus() {
        return armed
                ? com.conasg.modernengineering.api.DeviceStatus.ONLINE
                : com.conasg.modernengineering.api.DeviceStatus.OFFLINE;
    }

    @Override
    public String networkStatusDetail() {
        if (!armed) {
            return "DISARMED";
        }
        return wailing ? "ALARM ACTIVE" : "ARMED";
    }

    /** Currently wailing (telemetry / GameTest hook). */
    public boolean isWailing() {
        return wailing;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putBoolean("Armed", armed);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        this.armed = in.getBooleanOr("Armed", true);
    }
}
