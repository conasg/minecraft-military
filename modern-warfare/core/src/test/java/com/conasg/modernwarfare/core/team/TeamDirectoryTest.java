package com.conasg.modernwarfare.core.team;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TeamDirectoryTest {

    private static final UUID ALICE = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID BOB = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID CHARLIE = UUID.fromString("00000000-0000-0000-0000-000000000003");

    @Test
    void soloTeamAutoCreatedAndReplacedOnCreate() {
        TeamDirectory dir = new TeamDirectory();
        TeamRecord solo = dir.ensurePlayerTeam(ALICE, "Alice", 100L);
        assertTrue(solo.solo());
        assertTrue(solo.isCommander(ALICE));
        assertEquals(solo.id(), dir.teamIdOf(ALICE));

        var created = dir.createTeam(ALICE, "Alice", "Alpha Company", "ALPHA", TeamColor.GREEN, 200L);
        assertTrue(created.ok());
        assertFalse(created.value().solo());
        assertEquals("Alpha Company", created.value().name());
        assertEquals("ALPHA", created.value().callsign());
        assertEquals(TeamColor.GREEN, created.value().color());
        assertEquals(solo.id(), created.replacedSoloTeamId());
        assertTrue(dir.teamById(solo.id()).isEmpty(), "empty solo team should be cleaned up");
    }

    @Test
    void inviteRankAndSuccession() {
        TeamDirectory dir = new TeamDirectory();
        dir.ensurePlayerTeam(ALICE, "Alice", 0L);
        dir.ensurePlayerTeam(BOB, "Bob", 0L);
        dir.ensurePlayerTeam(CHARLIE, "Charlie", 0L);

        var alpha = dir.createTeam(ALICE, "Alice", "Alpha", "ALP", TeamColor.CYAN, 10L);
        assertTrue(alpha.ok());

        // Invite Bob & Charlie
        assertTrue(dir.invitePlayer(ALICE, "Alice", BOB, 20L).ok());
        assertTrue(dir.invitePlayer(ALICE, "Alice", CHARLIE, 25L).ok());
        assertEquals(1, dir.pendingInvitesFor(BOB, 30L).size());

        // Bob accepts by callsign
        var bobJoin = dir.acceptInvite(BOB, "Bob", "ALP", 40L);
        assertTrue(bobJoin.ok());
        assertTrue(dir.sameTeam(ALICE, BOB));
        assertFalse(bobJoin.replacedSoloTeamId().isEmpty());

        // Member cannot invite
        assertFalse(dir.invitePlayer(BOB, "Bob", CHARLIE, 50L).ok());

        // As an officer Bob can invite players and remove those below them
        assertTrue(dir.setRank(ALICE, BOB, TeamRank.LIEUTENANT).ok());
        assertTrue(dir.acceptInvite(CHARLIE, "Charlie", "", 60L).ok());
        assertEquals(3, dir.teamOf(ALICE).orElseThrow().memberCount());

        assertEquals(BOB, dir.teamOf(ALICE).orElseThrow().nextGeneral().orElseThrow());
        // Alice leaves, so Bob, who has the highest rank, takes over
        var left = dir.leaveTeam(ALICE, "Alice", 70L);
        assertTrue(left.ok());
        assertTrue(left.value().solo());
        TeamRecord remaining = dir.teamOf(BOB).orElseThrow();
        assertTrue(remaining.isCommander(BOB));
        assertEquals(TeamRank.PRIVATE, remaining.rankOf(CHARLIE));

        // Bob kicks Charlie -> Charlie gets a fresh solo team
        var kicked = dir.kickMember(BOB, CHARLIE, "Charlie", 80L);
        assertTrue(kicked.ok());
        assertFalse(dir.sameTeam(BOB, CHARLIE));
        assertTrue(dir.teamOf(CHARLIE).orElseThrow().solo());
    }

    private static TeamDirectory threeOfThem() {
        TeamDirectory dir = new TeamDirectory();
        dir.createTeam(ALICE, "Alice", "Alpha", "ALP", TeamColor.CYAN, 0L);
        for (UUID one : List.of(BOB, CHARLIE)) {
            dir.invitePlayer(ALICE, "Alice", one, 0L);
            dir.acceptInvite(one, "x", "ALP", 0L);
        }
        return dir;
    }

    private static List<UUID> generals(TeamRecord team) {
        return team.members().entrySet().stream().filter(e -> e.getValue() == TeamRank.GENERAL).map(Map.Entry::getKey).toList();
    }

    @Test
    void founderIsGeneralAndOthersStartAsPrivates() {
        TeamRecord team = threeOfThem().teamOf(ALICE).orElseThrow();
        assertEquals(List.of(ALICE), generals(team));
        assertEquals(TeamRank.PRIVATE, team.rankOf(BOB));
        assertEquals(TeamRank.PRIVATE, team.rankOf(CHARLIE));
    }

    @Test
    void onlyTheGeneralRunsTheTeam() {
        TeamDirectory dir = threeOfThem();
        assertTrue(dir.setRank(ALICE, BOB, TeamRank.CAPTAIN).ok());
        assertFalse(dir.setRank(BOB, CHARLIE, TeamRank.SERGEANT).ok());
        assertFalse(dir.setRank(BOB, BOB, TeamRank.GENERAL).ok());
        assertFalse(dir.updateSettings(BOB, "Bravo", "BRV", TeamColor.RED, true, true).ok());
        assertFalse(dir.kickMember(BOB, ALICE, "Alice", 0L).ok());
        assertTrue(dir.setRank(ALICE, CHARLIE, TeamRank.CAPTAIN).ok());
        assertFalse(dir.kickMember(BOB, CHARLIE, "Charlie", 0L).ok(), "they have the same rank");
        assertTrue(dir.setRank(ALICE, CHARLIE, TeamRank.SERGEANT).ok());
        assertTrue(dir.kickMember(BOB, CHARLIE, "Charlie", 0L).ok());
    }

    @Test
    void sergeantsCannotRemoveAnybody() {
        TeamDirectory dir = threeOfThem();
        dir.setRank(ALICE, BOB, TeamRank.SERGEANT);
        assertFalse(dir.kickMember(BOB, CHARLIE, "Charlie", 0L).ok());
        assertFalse(dir.teamOf(BOB).orElseThrow().mayInvite(BOB));
    }

    @Test
    void anotherGeneralTakesOver() {
        TeamDirectory dir = threeOfThem();
        assertFalse(dir.setRank(ALICE, ALICE, TeamRank.CAPTAIN).ok(), "a team is never without a general");
        assertTrue(dir.setRank(ALICE, CHARLIE, TeamRank.GENERAL).ok());
        TeamRecord team = dir.teamOf(ALICE).orElseThrow();
        assertEquals(List.of(CHARLIE), generals(team));
        assertEquals(TeamRank.CAPTAIN, team.rankOf(ALICE));
        assertFalse(dir.setRank(ALICE, BOB, TeamRank.SERGEANT).ok(), "Alice gave the team away");
    }

    @Test
    void amongEqualsTheOneWhoJoinedFirstTakesOver() {
        TeamDirectory dir = threeOfThem();
        assertEquals(BOB, dir.teamOf(ALICE).orElseThrow().nextGeneral().orElseThrow());
        dir.leaveTeam(ALICE, "Alice", 0L);
        assertTrue(dir.teamOf(BOB).orElseThrow().isCommander(BOB));
    }

    @Test
    void rolesFromOldWorldsBecomeRanks() {
        assertEquals(TeamRank.GENERAL, TeamRank.byName("LEADER"));
        assertEquals(TeamRank.LIEUTENANT, TeamRank.byName("OFFICER"));
        assertEquals(TeamRank.PRIVATE, TeamRank.byName("MEMBER"));
        // Whatever a world holds, there is one general afterwards
        TeamDirectory dir = new TeamDirectory();
        dir.loadAll(List.of(new TeamRecord("t_1", "Alpha", "ALP", TeamColor.CYAN, false, true, true,
                Map.of(ALICE, TeamRank.LIEUTENANT, BOB, TeamRank.CAPTAIN), Map.of(), 0L),
                new TeamRecord("t_2", "Bravo", "BRV", TeamColor.CYAN, false, true, true,
                        Map.of(CHARLIE, TeamRank.GENERAL, new UUID(0, 9), TeamRank.GENERAL), Map.of(), 0L)), List.of());
        assertEquals(List.of(BOB), generals(dir.teamOf(ALICE).orElseThrow()));
        assertEquals(1, generals(dir.teamOf(CHARLIE).orElseThrow()).size());
    }

    @Test
    void everySymbolFitsItsPatch() {
        for (TeamRank rank : TeamRank.values()) {
            int dots = 0;
            for (int y = 0; y < TeamRank.SYMBOL_HEIGHT; y++) {
                for (int x = 0; x < TeamRank.SYMBOL_WIDTH; x++) {
                    dots += rank.hasDot(x, y) ? 1 : 0;
                    assertEquals(rank.hasDot(x, y), rank.hasDot(TeamRank.SYMBOL_WIDTH - 1 - x, y), rank + " is lopsided");
                }
            }
            assertTrue(dots > 8, rank + " is empty");
        }
    }

    @Test
    void expiredInvitesArePruned() {
        TeamDirectory dir = new TeamDirectory();
        dir.createTeam(ALICE, "Alice", "Bravo", "BRV", TeamColor.AMBER, 0L);
        var inv = dir.invitePlayer(ALICE, "Alice", BOB, 100L);
        assertTrue(inv.ok());
        assertEquals(1, dir.pendingInvitesFor(BOB, 100L + TeamDirectory.DEFAULT_INVITE_TTL_TICKS - 1).size());
        assertTrue(dir.pendingInvitesFor(BOB, 100L + TeamDirectory.DEFAULT_INVITE_TTL_TICKS).isEmpty());
        assertFalse(dir.acceptInvite(BOB, "Bob", "Bravo", 100L + TeamDirectory.DEFAULT_INVITE_TTL_TICKS).ok());
    }

    @Test
    void snapshotLoadAllRoundTripsState() {
        TeamDirectory dir = new TeamDirectory();
        dir.createTeam(ALICE, "Alice", "Task Force 1", "TF1", TeamColor.RED, 50L);
        dir.invitePlayer(ALICE, "Alice", BOB, 60L);
        dir.updateSettings(ALICE, "Task Force 1", "TF1", TeamColor.PURPLE, false, false);

        TeamDirectory restored = new TeamDirectory();
        restored.loadAll(dir.allTeams(), dir.allInvites());

        TeamRecord rec = restored.teamOf(ALICE).orElseThrow();
        assertEquals("Task Force 1", rec.name());
        assertEquals("TF1", rec.callsign());
        assertEquals(TeamColor.PURPLE, rec.color());
        assertFalse(rec.friendlyFire());
        assertFalse(rec.nameTags());
        assertEquals(List.of(dir.allInvites().getFirst()), restored.pendingInvitesFor(BOB, 70L));
    }
}
