package com.conasg.modernwarfare.mc.flag;

import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.team.TeamManager;
import com.conasg.modernwarfare.mc.team.TeamSavedData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Remembers whose flag or banner it is. What that looks like is the team's business, and may change at any time. */
public final class FlagBlockEntity extends BlockEntity {
    private static final int NOBODY = 0xFFB8B8B0;

    private String team = "";
    /** Of the team when the flag went up, for when there is no such team any more. */
    private int colour = NOBODY;

    public FlagBlockEntity(BlockPos pos, BlockState state) {
        super(Flags.BLOCK_ENTITY, pos, state);
    }

    public String team() {
        return team;
    }

    public int colour() {
        return colour;
    }

    public void raiseFor(ServerPlayer player) {
        TeamRecord mine = TeamManager.ensurePlayerTeam(player);
        team = mine.id();
        colour = mine.color().argb();
        setChanged();
        player.level().sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    /** Whether it belongs to a team that has a flag of its own. Somebody who plays alone has none. */
    public boolean isTaken(ServerPlayer asking) {
        return TeamSavedData.get(asking.level()).directory().allTeams().stream()
                .anyMatch(one -> one.id().equals(team) && !one.solo());
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("Team", team);
        out.putInt("Colour", colour);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        team = in.getStringOr("Team", "");
        colour = in.getIntOr("Colour", NOBODY);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
