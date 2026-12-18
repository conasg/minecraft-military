package com.conasg.acoustics.mc;

import com.conasg.acoustics.core.AcousticPhysics;
import com.conasg.acoustics.mc.network.AcousticDebugPayload;
import com.conasg.acoustics.mc.network.AcousticsNetwork;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Developer &amp; operator testing harness for Acoustics:
 * <ul>
 *   <li>{@code /acoustics emit <pos> [energyMJ]} — emits an explosion acoustic impulse at any
 *       coordinates (including 1,000+ blocks away in unloaded chunks) without loading chunks.</li>
 *   <li>{@code /acoustics debug [on|off|rays|clear]} — toggles the client telemetry HUD and
 *       3D terrain reflector / slap-back bounce ray visualization.</li>
 * </ul>
 */
public final class AcousticsCommand {

    private static final double DEFAULT_ENERGY_MJ = 100.0;

    private AcousticsCommand() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(
                        Commands.literal("acoustics")
                                .then(Commands.literal("emit")
                                        .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> emit(ctx, Vec3Argument.getVec3(ctx, "pos"), DEFAULT_ENERGY_MJ))
                                                .then(Commands.argument("energyMJ", DoubleArgumentType.doubleArg(0.05, 5_000_000.0))
                                                        .executes(ctx -> emit(
                                                                ctx,
                                                                Vec3Argument.getVec3(ctx, "pos"),
                                                                DoubleArgumentType.getDouble(ctx, "energyMJ"))))))
                                .then(Commands.literal("debug")
                                        .executes(ctx -> sendDebug(ctx, AcousticDebugPayload.ACTION_TOGGLE_HUD, "Toggled debug HUD"))
                                        .then(Commands.literal("on")
                                                .executes(ctx -> sendDebug(ctx, AcousticDebugPayload.ACTION_HUD_ON, "Debug HUD: ON")))
                                        .then(Commands.literal("off")
                                                .executes(ctx -> sendDebug(ctx, AcousticDebugPayload.ACTION_HUD_OFF, "Debug HUD: OFF")))
                                        .then(Commands.literal("rays")
                                                .executes(ctx -> sendDebug(ctx, AcousticDebugPayload.ACTION_TOGGLE_RAYS, "Toggled 3D reflector & bounce rays")))
                                        .then(Commands.literal("clear")
                                                .executes(ctx -> sendDebug(ctx, AcousticDebugPayload.ACTION_CLEAR, "Cleared acoustic telemetry & active wavefronts"))))
                                .then(Commands.literal("reload")
                                        .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                        .executes(ctx -> {
                                            AcousticsConfig.load();
                                            ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                                    Locale.ROOT,
                                                    "[Acoustics] Reloaded config/acoustics.json (enabled=%s, maxRangeCap=%.0fm)",
                                                    AcousticsConfig.enabled(),
                                                    AcousticsConfig.maxAudibleRangeCapBlocks())), true);
                                            return 1;
                                        }))));
    }

    private static int emit(CommandContext<CommandSourceStack> ctx, Vec3 pos, double energyMJ) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        long seed = level.getRandom().nextLong();

        AcousticsServer.DispatchSummary summary = AcousticsServer.emitExplosion(
                level, pos.x, pos.y, pos.z, energyMJ, seed);

        StringBuilder sb = new StringBuilder();
        String terrainNote = "";
        int bx = (int) Math.floor(pos.x);
        int bz = (int) Math.floor(pos.z);
        if (level.hasChunk(bx >> 4, bz >> 4)) {
            int surfY = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, bx, bz);
            if (pos.y < surfY - 1.5) {
                terrainNote = String.format(Locale.ROOT, " [underground: %.0fm below surface Y=%d]", surfY - pos.y, surfY);
            }
        }
        sb.append(String.format(Locale.ROOT,
                "[Acoustics] Emitted #%d at (%.1f, %.1f, %.1f)%s | %.1f MJ | maxRange %.0fm | audible %d (culled %d)",
                summary.eventId(), pos.x, pos.y, pos.z, terrainNote, energyMJ,
                summary.maxAudibleRangeBlocks(), summary.audibleCount(), summary.culledPlayerCount()));

        int shown = 0;
        for (AcousticsServer.Recipient r : summary.audibleRecipients()) {
            if (shown >= 4) {
                sb.append(" ...");
                break;
            }
            double etaSec = AcousticPhysics.propagationTimeSeconds(summary.spec(), r.distanceBlocks());
            sb.append('\n').append(String.format(Locale.ROOT,
                    "  -> %s: %.0fm, %.1f dB, LOD=%s, ETA=%.2fs",
                    r.playerName(), r.distanceBlocks(), r.receivedSplDb(), r.lod().name(), etaSec));
            shown++;
        }

        String msg = sb.toString();
        src.sendSuccess(() -> Component.literal(msg), false);
        return Math.max(1, summary.audibleCount());
    }

    private static int sendDebug(CommandContext<CommandSourceStack> ctx, byte action, String feedback) {
        CommandSourceStack src = ctx.getSource();
        if (!(src.getEntity() instanceof ServerPlayer player)) {
            src.sendFailure(Component.literal("[Acoustics] /acoustics debug must be run by a player."));
            return 0;
        }
        AcousticsNetwork.sendDebug(player, action);
        src.sendSuccess(() -> Component.literal("[Acoustics] " + feedback), false);
        return 1;
    }
}
