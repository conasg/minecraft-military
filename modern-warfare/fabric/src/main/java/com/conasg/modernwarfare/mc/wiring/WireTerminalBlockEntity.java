package com.conasg.modernwarfare.mc.wiring;

import com.conasg.modernengineering.api.DeviceStatus;
import com.conasg.modernengineering.api.NetworkDevice;
import com.conasg.modernengineering.core.NetworkIdentity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Shared lifecycle, callsign persistence, inventory drop hook, client sync, and
 * {@link NetworkDevice} integration for ModernWarfare networked block entities.
 */
public abstract class WireTerminalBlockEntity extends BlockEntity implements NetworkDevice {
    private static final int MAX_CALLSIGN_LEN = 16;

    private String callsign = "";
    private String teamId = "";

    protected WireTerminalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public String teamId() {
        return teamId;
    }

    public void setTeamId(String id) {
        String cleaned = id == null ? "" : id.trim();
        if (!cleaned.equals(this.teamId)) {
            this.teamId = cleaned;
            setChangedAndSync();
        }
    }

    public String callsign() {
        return callsign;
    }

    public void setCallsign(String name) {
        String cleaned = name == null ? "" : name.trim();
        if (cleaned.length() > MAX_CALLSIGN_LEN) {
            cleaned = cleaned.substring(0, MAX_CALLSIGN_LEN).trim();
        }
        if (!cleaned.equals(this.callsign)) {
            this.callsign = cleaned;
            setChangedAndSync();
        }
    }

    // --- ModernEngineering NetworkDevice integration ---

    @Override
    public String networkDeviceType() {
        return "TACTICAL UNIT";
    }

    @Override
    public String networkDisplayName() {
        return callsign.isEmpty() ? networkDeviceType() : callsign;
    }

    @Override
    public NetworkIdentity networkIdentity() {
        return NetworkIdentity.OPEN;
    }

    @Override
    public DeviceStatus networkStatus() {
        return DeviceStatus.ONLINE;
    }

    @Override
    public String networkStatusDetail() {
        return "";
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (level != null && !level.isClientSide()) {
            dropOwnedContents(level, pos);
        }
    }

    /** Subclasses with inventories override this to drop contents when the block is broken. */
    protected void dropOwnedContents(Level level, BlockPos pos) {
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (!callsign.isEmpty()) {
            out.putString("Callsign", callsign);
        }
        if (!teamId.isEmpty()) {
            out.putString("TeamId", teamId);
        }
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        callsign = in.getStringOr("Callsign", "");
        teamId = in.getStringOr("TeamId", "");
    }

    /** Writes data synced to clients (defaults to callsign &amp; teamId; subclasses add live UI snapshots). */
    protected void writeClientData(ValueOutput out) {
        if (!callsign.isEmpty()) {
            out.putString("Callsign", callsign);
        }
        if (!teamId.isEmpty()) {
            out.putString("TeamId", teamId);
        }
    }

    /** Mark durable state dirty and push the current client snapshot when server-side. */
    protected final void setChangedAndSync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public final CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        writeClientData(out);
        return out.buildResult();
    }

    @Override
    public final ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
