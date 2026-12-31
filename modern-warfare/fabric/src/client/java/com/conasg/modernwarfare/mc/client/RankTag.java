package com.conasg.modernwarfare.mc.client;

import com.conasg.modernwarfare.core.team.TeamRank;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.mc.ModernWarfare;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

/**
 * The name over a teammate's head: the symbol of their rank and their name, in the team's colour. Nobody else's name is ever
 * shown. The game sees to that, as {@code VanillaTeamMirror} tells it to.
 */
public final class RankTag {
    /** Its letters do not widen the background of a text, see {@code PreparedTextBuilderMixin}. */
    public static final FontDescription FONT = new FontDescription.Resource(ModernWarfare.id("ranks"));

    /** The symbols are letters of a font that {@code build_rank_patches.py} paints. */
    private static final char FIRST = '\uE000';
    /** The tag has a border left of its text. This moves the patch over it. */
    private static final char BACK = '\uE010';
    /** A narrow gap before the name, as a space would be too wide. */
    private static final char GAP = '\uE011';
    private static final Style PATCH = Style.EMPTY.withColor(ChatFormatting.WHITE).withFont(FONT);

    private RankTag() {
    }

    /** What to show instead of the game's own tag, or null to leave that as it is. */
    @Nullable
    public static Component of(Player player) {
        TeamRecord team = ClientTeamState.team();
        TeamRank rank = team == null ? null : team.rankOf(player.getUUID());
        if (team == null || rank == null) {
            return null;
        }
        return Component.empty()
                .append(Component.literal("" + BACK + (char) (FIRST + rank.ordinal()) + GAP).withStyle(PATCH))
                .append(Component.literal(player.getName().getString()).withColor(team.color().argb() & 0xFFFFFF));
    }
}
