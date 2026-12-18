package com.conasg.modernengineering.mc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

/**
 * Master controller BlockEntity for both 1x2 Personnel Blast Doors and 3x3 Heavy Vault Blast Doors.
 * Stores one-way salted SHA-256 PIN lock state, open/closed state, and tamper-proof authorized
 * remote switch positions (which can only be paired while the door is unlocked/open).
 * Operates completely independently of grid power so defenders are never soft-locked during blackouts.
 */
public final class BlastDoorBlockEntity extends BlockEntity {

    private static final String PIN_SALT = "modern_engineering-blastdoor-v1:";

    private boolean open;
    private String pinHash = "";
    private final Set<BlockPos> authorizedSwitches = new HashSet<>();

    public BlastDoorBlockEntity(BlockPos pos, BlockState state) {
        super(ModernEngineeringRegistries.BLAST_DOOR_BE, pos, state);
    }

    public boolean isOpen() {
        return open;
    }

    public boolean hasPin() {
        return pinHash != null && !pinHash.isEmpty();
    }

    /** True while closed with an active PIN: blocks enemy remote switch wiring & raw redstone. */
    public boolean isLockedForWiring() {
        return hasPin() && !open;
    }

    public boolean isHeavy() {
        return getBlockState().getBlock() instanceof HeavyBlastDoorBlock;
    }

    public int authorizedSwitchCount() {
        return authorizedSwitches.size();
    }

    public boolean verifyPin(String rawPin) {
        if (!hasPin()) {
            return true;
        }
        if (rawPin == null || rawPin.isEmpty()) {
            return false;
        }
        return MessageDigest.isEqual(
                pinHash.getBytes(StandardCharsets.UTF_8),
                hashPin(rawPin).getBytes(StandardCharsets.UTF_8)
        );
    }

    public boolean setPin(ServerLevel level, String rawPin) {
        if (isLockedForWiring()) {
            return false;
        }
        String trimmed = rawPin == null ? "" : rawPin.trim();
        if (trimmed.isEmpty()) {
            this.pinHash = "";
        } else {
            if (!isValidPinFormat(trimmed)) {
                return false;
            }
            this.pinHash = hashPin(trimmed);
        }
        applyStateToAllTiles(level);
        setChangedAndSync();
        return true;
    }

    public boolean clearPin(ServerLevel level) {
        if (isLockedForWiring()) {
            return false;
        }
        this.pinHash = "";
        applyStateToAllTiles(level);
        setChangedAndSync();
        return true;
    }

    public void setOpen(ServerLevel level, boolean nextOpen) {
        if (this.open == nextOpen) {
            return;
        }
        this.open = nextOpen;
        applyStateToAllTiles(level);
        setChangedAndSync();

        float pitch = isHeavy() ? (nextOpen ? 0.65f : 0.55f) : (nextOpen ? 0.95f : 0.85f);
        level.playSound(null, worldPosition,
                nextOpen ? SoundEvents.IRON_DOOR_OPEN : SoundEvents.IRON_DOOR_CLOSE,
                SoundSource.BLOCKS, isHeavy() ? 1.1f : 0.85f, pitch);
        level.playSound(null, worldPosition,
                nextOpen ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT,
                SoundSource.BLOCKS, isHeavy() ? 0.8f : 0.45f, pitch * 0.9f);
    }

    /**
     * Authorizes a Wall Switch to remotely operate this door. Only succeeds when the door is
     * currently unlocked (no PIN set) or open — preventing attackers from wiring a switch to a
     * sealed door.
     */
    public boolean authorizeSwitch(BlockPos switchPos) {
        if (isLockedForWiring()) {
            return false;
        }
        if (authorizedSwitches.add(switchPos.immutable())) {
            setChangedAndSync();
        }
        return true;
    }

    public boolean isSwitchAuthorized(Level level, BlockPos switchPos) {
        if (!hasPin()) {
            return true;
        }
        if (!authorizedSwitches.contains(switchPos)) {
            return false;
        }
        if (!(level.getBlockState(switchPos).getBlock() instanceof LightSwitchBlock)) {
            authorizedSwitches.remove(switchPos);
            setChangedAndSync();
            return false;
        }
        return true;
    }

    public void revokeSwitch(BlockPos switchPos) {
        if (authorizedSwitches.remove(switchPos)) {
            setChangedAndSync();
        }
    }

    public void pruneMissingSwitches(Level level) {
        boolean removed = authorizedSwitches.removeIf(p ->
                level.hasChunkAt(p) && !(level.getBlockState(p).getBlock() instanceof LightSwitchBlock));
        if (removed) {
            setChangedAndSync();
        }
    }

    private void applyStateToAllTiles(ServerLevel level) {
        BlockState state = getBlockState();
        boolean locked = hasPin();
        if (state.getBlock() instanceof BlastDoorBlock) {
            BlastDoorBlock.syncDoorStates(level, worldPosition, open, locked);
        } else if (state.getBlock() instanceof HeavyBlastDoorBlock) {
            HeavyBlastDoorBlock.syncDoorStates(level, worldPosition, state, open, locked);
        }
    }

    public static boolean isValidPinFormat(String pin) {
        if (pin == null || pin.length() < 4 || pin.length() > 6) {
            return false;
        }
        for (int i = 0; i < pin.length(); i++) {
            char c = pin.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    public static String hashPin(String rawPin) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest((PIN_SALT + rawPin).getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    /** Resolves the master BlastDoorBlockEntity from any tile of a 1x2 or 3x3 blast door. */
    @Nullable
    public static BlastDoorBlockEntity findMaster(Level level, BlockPos anyTilePos) {
        BlockState state = level.getBlockState(anyTilePos);
        BlockPos masterPos = null;
        if (state.getBlock() instanceof BlastDoorBlock) {
            masterPos = BlastDoorBlock.masterPos(anyTilePos, state);
        } else if (state.getBlock() instanceof HeavyBlastDoorBlock) {
            masterPos = HeavyBlastDoorBlock.masterPos(anyTilePos, state);
        }
        if (masterPos == null) {
            return null;
        }
        return level.getBlockEntity(masterPos) instanceof BlastDoorBlockEntity be ? be : null;
    }

    private void setChangedAndSync() {
        setChanged();
        if (level != null && !level.isClientSide()) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, registries);
        out.putBoolean("Open", open);
        out.putBoolean("Locked", hasPin());
        out.putInt("AuthCount", authorizedSwitches.size());
        return out.buildResult();
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putBoolean("Open", open);
        out.putString("PinHash", pinHash == null ? "" : pinHash);
        StringBuilder sb = new StringBuilder();
        for (BlockPos p : authorizedSwitches) {
            if (!sb.isEmpty()) {
                sb.append(',');
            }
            sb.append(p.asLong());
        }
        out.putString("AuthSwitches", sb.toString());
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        this.open = in.getBooleanOr("Open", false);
        this.pinHash = in.getStringOr("PinHash", "");
        authorizedSwitches.clear();
        String raw = in.getStringOr("AuthSwitches", "");
        if (!raw.isEmpty()) {
            for (String token : raw.split(",")) {
                try {
                    authorizedSwitches.add(BlockPos.of(Long.parseLong(token.trim())));
                } catch (NumberFormatException ignored) {
                    // Skip malformed switch position token
                }
            }
        }
    }
}
