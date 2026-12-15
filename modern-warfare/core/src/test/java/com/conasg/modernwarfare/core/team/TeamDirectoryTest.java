package com.conasg.modernwarfare.core.team;

import org.junit.jupiter.api.Test;

import java.util.List;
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
        assertEquals(TeamRole.LEADER, solo.roleOf(ALICE));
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
    void inviteAcceptRoleAndLeaderSuccession() {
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

        // Promote Bob to officer; Bob can now invite & kick members
        assertTrue(dir.setRole(ALICE, BOB, TeamRole.OFFICER).ok());
        assertTrue(dir.acceptInvite(CHARLIE, "Charlie", "", 60L).ok());
        assertEquals(3, dir.teamOf(ALICE).orElseThrow().memberCount());

        // Alice leaves -> Bob (OFFICER) becomes LEADER
        var left = dir.leaveTeam(ALICE, "Alice", 70L);
        assertTrue(left.ok());
        assertTrue(left.value().solo());
        TeamRecord remaining = dir.teamOf(BOB).orElseThrow();
        assertEquals(TeamRole.LEADER, remaining.roleOf(BOB));
        assertEquals(TeamRole.MEMBER, remaining.roleOf(CHARLIE));

        // Bob kicks Charlie -> Charlie gets a fresh solo team
        var kicked = dir.kickMember(BOB, CHARLIE, "Charlie", 80L);
        assertTrue(kicked.ok());
        assertFalse(dir.sameTeam(BOB, CHARLIE));
        assertTrue(dir.teamOf(CHARLIE).orElseThrow().solo());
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
        dir.updateSettings(ALICE, "Task Force 1", "TF1", TeamColor.PURPLE, false);

        TeamDirectory restored = new TeamDirectory();
        restored.loadAll(dir.allTeams(), dir.allInvites());

        TeamRecord rec = restored.teamOf(ALICE).orElseThrow();
        assertEquals("Task Force 1", rec.name());
        assertEquals("TF1", rec.callsign());
        assertEquals(TeamColor.PURPLE, rec.color());
        assertFalse(rec.friendlyFire());
        assertEquals(List.of(dir.allInvites().getFirst()), restored.pendingInvitesFor(BOB, 70L));
    }
}
