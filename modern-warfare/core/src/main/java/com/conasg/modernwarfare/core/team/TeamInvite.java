package com.conasg.modernwarfare.core.team;

import java.util.UUID;

/** Pending invitation for a player to join a team. */
public record TeamInvite(
        String teamId,
        String teamName,
        String teamCallsign,
        UUID targetPlayer,
        UUID inviterPlayer,
        String inviterName,
        long createdTick,
        long expiresTick
) {
    public boolean isExpired(long currentTick) {
        return expiresTick > 0 && currentTick >= expiresTick;
    }
}
