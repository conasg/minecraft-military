package com.conasg.modernwarfare.mc.team;

import com.conasg.modernwarfare.core.team.TeamColor;
import com.conasg.modernwarfare.core.team.TeamDirectory;
import com.conasg.modernwarfare.core.team.TeamInvite;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * World-wide persistent team store saved on the Overworld's {@link net.minecraft.world.level.storage.DimensionDataStorage}.
 * Wraps the pure-Java {@link TeamDirectory}.
 */
public final class TeamSavedData extends SavedData {

    private static final Logger LOGGER = LoggerFactory.getLogger(TeamSavedData.class);
    public static final int SCHEMA_VERSION = 2;

    private static final Codec<TeamSavedData> CODEC = RecordCodecBuilder.create(instance ->
            instance.group(
                    Codec.INT.optionalFieldOf("schemaVersion", SCHEMA_VERSION).forGetter(d -> SCHEMA_VERSION),
                    CompoundTag.CODEC.listOf().optionalFieldOf("Teams", List.of())
                            .forGetter(TeamSavedData::encodeTeams),
                    CompoundTag.CODEC.listOf().optionalFieldOf("Invites", List.of())
                            .forGetter(TeamSavedData::encodeInvites)
            ).apply(instance, TeamSavedData::fromSaved));

    private static final SavedDataType<TeamSavedData> TYPE = new SavedDataType<>(
            ModernWarfare.id("teams"),
            TeamSavedData::new,
            CODEC,
            DataFixTypes.LEVEL);

    private final TeamDirectory directory = new TeamDirectory();

    public TeamSavedData() {
    }

    public static TeamSavedData get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE);
    }

    public static TeamSavedData get(ServerLevel level) {
        return get(level.getServer());
    }

    public TeamDirectory directory() {
        return directory;
    }

    public void markDirty() {
        setDirty();
    }

    private static TeamSavedData fromSaved(int schemaVersion, List<CompoundTag> teamTags, List<CompoundTag> inviteTags) {
        if (schemaVersion > SCHEMA_VERSION) {
            LOGGER.warn("Loading TeamSavedData schema v{} with v{} reader; attempting forward-compatible load",
                    schemaVersion, SCHEMA_VERSION);
        }
        TeamSavedData data = new TeamSavedData();
        List<TeamRecord> records = new ArrayList<>(teamTags.size());
        for (CompoundTag tag : teamTags) {
            String id = tag.getStringOr("Id", "");
            if (id.isEmpty()) {
                continue;
            }
            String name = tag.getStringOr("Name", "TEAM");
            String callsign = tag.getStringOr("Callsign", "UNIT");
            TeamColor color = TeamColor.byId(tag.getStringOr("Color", "cyan"));
            boolean solo = tag.getBooleanOr("Solo", false);
            boolean ff = tag.getBooleanOr("FriendlyFire", true);
            boolean nameTags = tag.getBooleanOr("NameTags", true);
            long created = tag.getLongOr("Created", 0L);

            Map<UUID, TeamRank> members = new LinkedHashMap<>();
            Map<UUID, String> names = new LinkedHashMap<>();
            ListTag memberList = tag.getListOrEmpty("Members");
            for (int i = 0; i < memberList.size(); i++) {
                Tag raw = memberList.get(i);
                if (raw instanceof CompoundTag mt) {
                    try {
                        UUID pid = UUID.fromString(mt.getStringOr("Uuid", ""));
                        TeamRank rank = TeamRank.byName(mt.getStringOr("Rank", mt.getStringOr("Role", "")));
                        String pname = mt.getStringOr("Name", pid.toString().substring(0, 8));
                        members.put(pid, rank);
                        names.put(pid, pname);
                    } catch (IllegalArgumentException ignored) {
                        // Skip malformed member UUID entry
                    }
                }
            }
            if (!members.isEmpty()) {
                records.add(new TeamRecord(id, name, callsign, color, solo, ff, nameTags, members, names, created));
            }
        }

        List<TeamInvite> invites = new ArrayList<>(inviteTags.size());
        for (CompoundTag tag : inviteTags) {
            try {
                String teamId = tag.getStringOr("TeamId", "");
                String teamName = tag.getStringOr("TeamName", "");
                String teamCallsign = tag.getStringOr("TeamCallsign", "");
                UUID target = UUID.fromString(tag.getStringOr("Target", ""));
                UUID inviter = UUID.fromString(tag.getStringOr("Inviter", ""));
                String inviterName = tag.getStringOr("InviterName", "");
                long created = tag.getLongOr("Created", 0L);
                long expires = tag.getLongOr("Expires", 0L);
                if (!teamId.isEmpty()) {
                    invites.add(new TeamInvite(teamId, teamName, teamCallsign, target, inviter, inviterName, created, expires));
                }
            } catch (IllegalArgumentException ignored) {
                // Skip malformed invite UUID entry
            }
        }
        data.directory.loadAll(records, invites);
        return data;
    }

    private List<CompoundTag> encodeTeams() {
        List<CompoundTag> out = new ArrayList<>();
        for (TeamRecord rec : directory.allTeams()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("Id", rec.id());
            tag.putString("Name", rec.name());
            tag.putString("Callsign", rec.callsign());
            tag.putString("Color", rec.color().id());
            tag.putBoolean("Solo", rec.solo());
            tag.putBoolean("FriendlyFire", rec.friendlyFire());
            tag.putBoolean("NameTags", rec.nameTags());
            tag.putLong("Created", rec.createdTick());
            ListTag members = new ListTag();
            for (Map.Entry<UUID, TeamRank> entry : rec.members().entrySet()) {
                CompoundTag mt = new CompoundTag();
                mt.putString("Uuid", entry.getKey().toString());
                mt.putString("Rank", entry.getValue().name());
                mt.putString("Name", rec.nameOf(entry.getKey()));
                members.add(mt);
            }
            tag.put("Members", members);
            out.add(tag);
        }
        return out;
    }

    private List<CompoundTag> encodeInvites() {
        List<CompoundTag> out = new ArrayList<>();
        for (TeamInvite inv : directory.allInvites()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("TeamId", inv.teamId());
            tag.putString("TeamName", inv.teamName());
            tag.putString("TeamCallsign", inv.teamCallsign());
            tag.putString("Target", inv.targetPlayer().toString());
            tag.putString("Inviter", inv.inviterPlayer().toString());
            tag.putString("InviterName", inv.inviterName());
            tag.putLong("Created", inv.createdTick());
            tag.putLong("Expires", inv.expiresTick());
            out.add(tag);
        }
        return out;
    }
}
