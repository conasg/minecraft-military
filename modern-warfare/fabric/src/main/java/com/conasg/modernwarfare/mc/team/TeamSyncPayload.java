package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * S2C snapshot of the local player's current team, pending invites, and online invite candidates.
 */
public record TeamSyncPayload(
        TeamRecord team,
        List<TeamInvite> invites,
        List<Candidate> onlineCandidates,
        String statusMessage,
        boolean statusError
) implements CustomPacketPayload {

    public record Candidate(UUID uuid, String name, String teamCallsign) {
    }

    public static final Type<TeamSyncPayload> TYPE = new Type<>(ModernWarfare.id("team_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, TeamSyncPayload> CODEC =
            new StreamCodec<>() {
                @Override
                public TeamSyncPayload decode(RegistryFriendlyByteBuf buf) {
                    TeamRecord team = readTeam(buf);
                    int invCount = Math.min(64, Math.max(0, buf.readVarInt()));
                    List<TeamInvite> invites = new ArrayList<>(invCount);
                    for (int i = 0; i < invCount; i++) {
                        invites.add(new TeamInvite(
                                buf.readUtf(),
                                buf.readUtf(),
                                buf.readUtf(),
                                buf.readUUID(),
                                buf.readUUID(),
                                buf.readUtf(),
                                buf.readVarLong(),
                                buf.readVarLong()));
                    }
                    int candCount = Math.min(256, Math.max(0, buf.readVarInt()));
                    List<Candidate> cands = new ArrayList<>(candCount);
                    for (int i = 0; i < candCount; i++) {
                        cands.add(new Candidate(buf.readUUID(), buf.readUtf(), buf.readUtf()));
                    }
                    String msg = buf.readUtf();
                    boolean err = buf.readBoolean();
                    return new TeamSyncPayload(team, invites, cands, msg, err);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, TeamSyncPayload p) {
                    writeTeam(buf, p.team);
                    buf.writeVarInt(p.invites.size());
                    for (TeamInvite inv : p.invites) {
                        buf.writeUtf(inv.teamId());
                        buf.writeUtf(inv.teamName());
                        buf.writeUtf(inv.teamCallsign());
                        buf.writeUUID(inv.targetPlayer());
                        buf.writeUUID(inv.inviterPlayer());
                        buf.writeUtf(inv.inviterName());
                        buf.writeVarLong(inv.createdTick());
                        buf.writeVarLong(inv.expiresTick());
                    }
                    buf.writeVarInt(p.onlineCandidates.size());
                    for (Candidate c : p.onlineCandidates) {
                        buf.writeUUID(c.uuid());
                        buf.writeUtf(c.name());
                        buf.writeUtf(c.teamCallsign());
                    }
                    buf.writeUtf(p.statusMessage == null ? "" : p.statusMessage);
                    buf.writeBoolean(p.statusError);
                }
            };

    private static TeamRecord readTeam(RegistryFriendlyByteBuf buf) {
        String id = buf.readUtf();
        String name = buf.readUtf();
        String callsign = buf.readUtf();
        TeamColor color = TeamColor.byId(buf.readUtf());
        boolean solo = buf.readBoolean();
        boolean ff = buf.readBoolean();
        boolean nameTags = buf.readBoolean();
        long created = buf.readVarLong();
        int count = Math.min(256, Math.max(0, buf.readVarInt()));
        Map<UUID, TeamRank> members = new LinkedHashMap<>();
        Map<UUID, String> names = new LinkedHashMap<>();
        for (int i = 0; i < count; i++) {
            UUID pid = buf.readUUID();
            TeamRank rank = buf.readEnum(TeamRank.class);
            String pname = buf.readUtf();
            members.put(pid, rank);
            names.put(pid, pname);
        }
        return new TeamRecord(id, name, callsign, color, solo, ff, nameTags, members, names, created);
    }

    private static void writeTeam(RegistryFriendlyByteBuf buf, TeamRecord team) {
        buf.writeUtf(team.id());
        buf.writeUtf(team.name());
        buf.writeUtf(team.callsign());
        buf.writeUtf(team.color().id());
        buf.writeBoolean(team.solo());
        buf.writeBoolean(team.friendlyFire());
        buf.writeBoolean(team.nameTags());
        buf.writeVarLong(team.createdTick());
        buf.writeVarInt(team.members().size());
        for (Map.Entry<UUID, TeamRank> entry : team.members().entrySet()) {
            buf.writeUUID(entry.getKey());
            buf.writeEnum(entry.getValue());
            buf.writeUtf(team.nameOf(entry.getKey()));
        }
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
