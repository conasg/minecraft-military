package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.sensing.Track;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.core.warhead.InertWarhead;
import com.conasg.modernwarfare.core.warhead.MarkerWarhead;
import com.conasg.modernwarfare.core.warhead.Warhead;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.FlightChunkTickets;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import com.conasg.modernwarfare.mc.munition.MunitionConfig;
import com.conasg.modernwarfare.mc.munition.WarheadKind;
import com.conasg.modernwarfare.mc.radar.ActiveRadars;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * {@code /modern_warfare fire [cruise|owa|ballistic|mirv] [<from>] <target> [warhead] [chaff|count]},
 * {@code /modern_warfare inspect <owa|cruise|ballistic> [pitch]},
 * {@code /modern_warfare radar}, and {@code /modern_warfare reload}.
 */
public final class ModernWarfareCommand {

    private ModernWarfareCommand() {
    }

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(
                        Commands.literal("modern_warfare")
                                .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                .then(Commands.literal("fire")
                                        .then(fireAirframeBranch("owa"))
                                        .then(fireAirframeBranch("cruise"))
                                        .then(fireBallisticBranch("ballistic", false))
                                        .then(fireBallisticBranch("mirv", true))
                                        .then(withWarheadAndChaff(
                                                Commands.argument("target", Vec3Argument.vec3()),
                                                "cruise", false)
                                                .then(withWarheadAndChaff(
                                                        Commands.argument("to", Vec3Argument.vec3()),
                                                        "cruise", true))))
                                .then(Commands.literal("inspect")
                                        .then(Commands.literal("owa")
                                                .executes(ctx -> inspect(ctx, "owa", 0.0f))
                                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-85.0f, 85.0f))
                                                        .executes(ctx -> inspect(ctx, "owa", FloatArgumentType.getFloat(ctx, "pitch")))))
                                        .then(Commands.literal("cruise")
                                                .executes(ctx -> inspect(ctx, "cruise", 0.0f))
                                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-85.0f, 85.0f))
                                                        .executes(ctx -> inspect(ctx, "cruise", FloatArgumentType.getFloat(ctx, "pitch")))))
                                        .then(Commands.literal("ballistic")
                                                .executes(ctx -> inspect(ctx, "ballistic", 0.0f))
                                                .then(Commands.argument("pitch", FloatArgumentType.floatArg(-85.0f, 85.0f))
                                                        .executes(ctx -> inspect(ctx, "ballistic", FloatArgumentType.getFloat(ctx, "pitch"))))))
                                .then(Commands.literal("cctv")
                                        .then(Commands.literal("off").executes(ModernWarfareCommand::closeFeed))
                                        .then(Commands.argument("camera", Vec3Argument.vec3(false))
                                                .then(Commands.argument("yaw", FloatArgumentType.floatArg(-360.0f, 360.0f))
                                                        .then(Commands.argument("pitch", FloatArgumentType.floatArg(-90.0f, 90.0f))
                                                                .executes(ModernWarfareCommand::showFeed)))))
                                .then(Commands.literal("radar").executes(ModernWarfareCommand::reportRadar))
                                .then(Commands.literal("reload").executes(ModernWarfareCommand::reloadConfig))));
    }

    /** The wall monitor the player is looking at, or null. */
    @org.jetbrains.annotations.Nullable
    private static BlockPos screenLookedAt(net.minecraft.server.level.ServerPlayer player) {
        if (player.pick(48.0, 1.0f, false) instanceof net.minecraft.world.phys.BlockHitResult hit
                && player.level().getBlockEntity(hit.getBlockPos()) instanceof PanelBlockEntity panel) {
            PanelBlockEntity master = panel.master();
            return master != null ? master.getBlockPos() : hit.getBlockPos();
        }
        return null;
    }

    private static int showFeed(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = ctx.getSource().getPlayerOrException();
        BlockPos screen = screenLookedAt(player);
        if (screen == null) {
            ctx.getSource().sendFailure(Component.literal("Look at a wall monitor first."));
            return 0;
        }
        Vec3 at = Vec3Argument.getVec3(ctx, "camera");
        var panel = (PanelBlockEntity) player.level().getBlockEntity(screen);
        com.conasg.modernwarfare.mc.cctv.FeedSessions.show(player, screen,
                new com.conasg.modernwarfare.core.cctv.CameraView(
                        new com.conasg.modernwarfare.core.math.Vec3(at.x, at.y, at.z),
                        FloatArgumentType.getFloat(ctx, "yaw"), FloatArgumentType.getFloat(ctx, "pitch"), 50.0,
                        (double) panel.displayWidth() / panel.displayHeight(),
                        com.conasg.modernwarfare.mc.cctv.FeedSessions.DEFAULT_RANGE));
        return 1;
    }

    private static int closeFeed(CommandContext<CommandSourceStack> ctx)
            throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var player = ctx.getSource().getPlayerOrException();
        BlockPos screen = screenLookedAt(player);
        return screen != null && com.conasg.modernwarfare.mc.cctv.FeedSessions.close(player, screen) ? 1 : 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> fireAirframeBranch(String airframe) {
        return Commands.literal(airframe)
                .then(withWarheadAndChaff(Commands.argument("target", Vec3Argument.vec3()), airframe, false)
                        .then(withWarheadAndChaff(Commands.argument("to", Vec3Argument.vec3()), airframe, true)));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> fireBallisticBranch(String literal, boolean isMirv) {
        return Commands.literal(literal)
                .then(withBallisticWarhead(Commands.argument("target", Vec3Argument.vec3()), isMirv, false)
                        .then(withBallisticWarhead(Commands.argument("to", Vec3Argument.vec3()), isMirv, true)));
    }

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> withBallisticWarhead(
            com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> node,
            boolean isMirv, boolean hasFrom) {
        int defaultCount = isMirv ? 4 : 1;
        node.executes(ctx -> fireBallisticFromArgs(ctx, isMirv, hasFrom, "inert", defaultCount, false))
                .then(Commands.literal("marv")
                        .executes(ctx -> fireBallisticFromArgs(ctx, isMirv, hasFrom, "inert", defaultCount, true)));
        for (String wh : FIRE_WARHEADS) {
            var whNode = Commands.literal(wh)
                    .executes(ctx -> fireBallisticFromArgs(ctx, isMirv, hasFrom, wh, defaultCount, false))
                    .then(Commands.literal("marv")
                            .executes(ctx -> fireBallisticFromArgs(ctx, isMirv, hasFrom, wh, defaultCount, true)));
            if (isMirv) {
                whNode.then(Commands.argument("count", IntegerArgumentType.integer(2, MunitionConfig.MAX_MIRV_SLOTS))
                        .executes(ctx -> fireBallisticFromArgs(ctx, true, hasFrom, wh,
                                IntegerArgumentType.getInteger(ctx, "count"), false))
                        .then(Commands.literal("marv")
                                .executes(ctx -> fireBallisticFromArgs(ctx, true, hasFrom, wh,
                                        IntegerArgumentType.getInteger(ctx, "count"), true))));
            }
            node.then(whNode);
        }
        return node;
    }

    private static int fireBallisticFromArgs(CommandContext<CommandSourceStack> ctx, boolean isMirv,
                                             boolean hasFrom, String warheadId, int rvCount, boolean marv) {
        Vec3 from = hasFrom ? Vec3Argument.getVec3(ctx, "target") : null;
        Vec3 target = hasFrom ? Vec3Argument.getVec3(ctx, "to") : Vec3Argument.getVec3(ctx, "target");
        return fireBallistic(ctx, isMirv, from, target, warheadId, rvCount, marv);
    }

    private static final String[] FIRE_WARHEADS = {
            "inert", "marker", "he", "cluster", "napalm", "thermobaric", "bunker_buster", "nuke", "nuke_airburst"
    };

    private static com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> withWarheadAndChaff(
            com.mojang.brigadier.builder.RequiredArgumentBuilder<CommandSourceStack, ?> node,
            String airframe, boolean hasFrom) {
        node.executes(ctx -> fireFromArgs(ctx, airframe, hasFrom, "inert", false))
                .then(Commands.literal("chaff")
                        .executes(ctx -> fireFromArgs(ctx, airframe, hasFrom, "inert", true)));
        for (String wh : FIRE_WARHEADS) {
            node.then(Commands.literal(wh)
                    .executes(ctx -> fireFromArgs(ctx, airframe, hasFrom, wh, false))
                    .then(Commands.literal("chaff")
                            .executes(ctx -> fireFromArgs(ctx, airframe, hasFrom, wh, true))));
        }
        return node;
    }

    private static int fireFromArgs(CommandContext<CommandSourceStack> ctx, String airframe,
                                    boolean hasFrom, String warheadId, boolean testMidpointChaff) {
        Vec3 from = hasFrom ? Vec3Argument.getVec3(ctx, "target") : null;
        Vec3 target = hasFrom ? Vec3Argument.getVec3(ctx, "to") : Vec3Argument.getVec3(ctx, "target");
        return fire(ctx, airframe, from, target, warheadId, testMidpointChaff);
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx, String kind, float pitchDeg) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        Vec3 forward = Vec3.directionFromRotation(0.0f, src.getRotation().y);
        Vec3 pos = src.getPosition().add(forward.scale(3.5)).add(0.0, 1.0, 0.0);

        CruiseMissileEntity entity = switch (kind) {
            case "owa" -> new OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
            case "ballistic" -> new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
            default -> new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        };
        entity.setPos(pos.x, pos.y, pos.z);
        // Point side-on / angled cleanly relative to the viewer; CruiseMissileEntity uses atan2(vx, vz) yaw
        float yaw = (float) Math.toDegrees(Math.atan2(forward.x, forward.z));
        entity.setYRot(yaw);
        entity.yRotO = yaw;
        entity.setXRot(pitchDeg);
        entity.xRotO = pitchDeg;
        level.addFreshEntity(entity);

        src.sendSuccess(() -> Component.literal("Spawned stationary " + kind + " for inspection (F3+B for hitbox)."), false);
        return 1;
    }

    private static int reloadConfig(CommandContext<CommandSourceStack> ctx) {
        ModernWarfareConfig.load();
        ctx.getSource().sendSuccess(() -> Component.literal("Reloaded Modern Warfare config."), true);
        return 1;
    }

    private static int reportRadar(CommandContext<CommandSourceStack> ctx) {
        CommandSourceStack src = ctx.getSource();
        if (DimensionInterference.isScrambled(src.getLevel())) {
            src.sendFailure(DimensionInterference.scrambledMessage(src.getLevel(), "RADAR"));
            return 0;
        }
        Vec3 from = src.getPosition();

        RadarBlockEntity radar = ActiveRadars.nearest(src.getLevel(), from).orElse(null);
        if (radar == null) {
            src.sendFailure(Component.translatable("command.modern_warfare.radar.none"));
            return 0;
        }

        var tracks = radar.tracks();
        src.sendSuccess(() -> Component.translatable("command.modern_warfare.radar.summary",
                radar.getBlockPos().toShortString(), tracks.size()), false);
        for (Track t : tracks) {
            src.sendSuccess(() -> Component.translatable("command.modern_warfare.radar.track",
                    t.id(), (int) t.position().x(), (int) t.position().y(), (int) t.position().z(),
                    String.format("%.2f", t.confidence())), false);
        }
        return tracks.size();
    }

    private static int fire(CommandContext<CommandSourceStack> ctx, String airframe,
                            Vec3 fromOverride, Vec3 target, String warheadId, boolean testMidpointChaff) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        if (DimensionInterference.isScrambled(level)) {
            src.sendFailure(DimensionInterference.scrambledMessage(level, "GUIDANCE"));
            return 0;
        }
        Vec3 launch = fromOverride != null
                ? fromOverride.add(0.0, 1.0, 0.0)
                : src.getPosition().add(0.0, 1.0, 0.0);

        // Prewarm the launch chunk BEFORE spawning so remote launches (e.g. ~-280 beyond simulation distance)
        // immediately enter entity-ticking state and never spawn buried inside an unloaded hill.
        FlightChunkTickets.prewarmMissileLaunch(level, ChunkPos.containing(BlockPos.containing(launch)), 4);
        double launchGround = new LevelTerrainSampler(level).groundHeight(launch.x, launch.z);
        if (launch.y < launchGround + 1.0) {
            launch = new Vec3(launch.x, launchGround + 1.0, launch.z);
        }

        Warhead warhead = switch (warheadId) {
            // Match the airframe: Storm Shadow's ~450 kg BROACH warhead (≈1.8 GJ) vs the default medium HE
            case "he" -> "owa".equals(airframe) ? new HighExplosiveWarhead() : new HighExplosiveWarhead(6.0, 9.0, true);
            case "inert" -> new InertWarhead();
            case "cluster" -> WarheadKind.CLUSTER.createWarhead(false);
            case "napalm" -> WarheadKind.NAPALM.createWarhead(false);
            case "thermobaric" -> ("owa".equals(airframe) ? WarheadKind.THERMOBARIC_LIGHT : WarheadKind.THERMOBARIC)
                    .createWarhead(false);
            case "bunker_buster" -> WarheadKind.BUNKER_BUSTER.createWarhead(false);
            case "nuke" -> WarheadKind.NUCLEAR.createWarhead(false);
            case "nuke_airburst" -> WarheadKind.NUCLEAR_AIRBURST.createWarhead(false);
            default -> new MarkerWarhead();
        };

        boolean isOwa = "owa".equals(airframe);
        CruiseMissileEntity missile = isOwa
                ? new OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level)
                : new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        MissileConfig config = isOwa
                ? ModernWarfareRegistries.OWA_DRONE_ITEM.airframeConfig()
                : CruiseMissileItem.STORM_SHADOW_CONFIG;

        missile.setPos(launch.x, launch.y, launch.z);
        missile.launch(target, config, warhead);
        if (!isOwa) {
            missile.enableBuiltInChaff();
        }
        if (testMidpointChaff) {
            missile.scheduleMidpointChaff(launch, target);
        }
        level.addFreshEntity(missile);

        src.sendSuccess(() -> Component.translatable("command.modern_warfare.fire.success",
                (int) target.x, (int) target.y, (int) target.z), true);
        return 1;
    }

    private static int fireBallistic(CommandContext<CommandSourceStack> ctx, boolean isMirv,
                                     Vec3 fromOverride, Vec3 target, String warheadId, int rvCount, boolean marv) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        if (DimensionInterference.isScrambled(level)) {
            src.sendFailure(DimensionInterference.scrambledMessage(level, "GUIDANCE"));
            return 0;
        }
        BallisticConfig config = BallisticLauncherBlockEntity.ballisticConfig();

        Vec3 launch;
        if (fromOverride != null) {
            launch = fromOverride.add(0.0, 1.0, 0.0);
        } else {
            Vec3 caller = src.getPosition();
            double horiz = Math.hypot(target.x - caller.x, target.z - caller.z);
            if (horiz >= 180.0) {
                launch = caller.add(0.0, 1.0, 0.0);
            } else {
                // Auto-position a standoff launch point ~440 blocks away so players can watch impacts up close
                Vec3 back = Vec3.directionFromRotation(0.0f, src.getRotation().y).scale(-440.0);
                launch = new Vec3(target.x + back.x, target.y + 1.0, target.z + back.z);
            }
        }

        FlightChunkTickets.prewarmMissileLaunch(level, ChunkPos.containing(BlockPos.containing(launch)), 4);
        LevelTerrainSampler sampler = new LevelTerrainSampler(level);
        double launchGround = sampler.groundHeight(launch.x, launch.z);
        launch = new Vec3(launch.x, Math.max(launch.y, launchGround + 1.0), launch.z);

        var aim = BallisticLaunches.surfaceTarget(BlockPos.containing(target), sampler);
        Optional<BallisticSolver.Solution> solution = BallisticSolver.solve(Conv.core(launch), aim, config);
        if (solution.isEmpty()) {
            double[] env = BallisticSolver.envelope(Conv.core(launch), aim.y(), config, false);
            double range = Conv.core(launch).horizontalDistance(aim);
            src.sendFailure(Component.literal(String.format(
                    "No ballistic fire solution: range %.0f blocks (valid envelope %.0f–%.0f blocks)",
                    range, env[0], env[1])));
            return 0;
        }

        WarheadKind kind = switch (warheadId) {
            case "he" -> WarheadKind.HE;
            case "cluster" -> WarheadKind.CLUSTER;
            case "napalm" -> WarheadKind.NAPALM;
            case "thermobaric" -> WarheadKind.THERMOBARIC;
            case "bunker_buster" -> WarheadKind.BUNKER_BUSTER;
            case "nuke" -> WarheadKind.NUCLEAR;
            case "nuke_airburst" -> WarheadKind.NUCLEAR_AIRBURST;
            default -> WarheadKind.DUMMY;
        };
        Warhead warhead = "marker".equals(warheadId) && !isMirv ? new MarkerWarhead() : kind.createWarhead(true);
        Item round = isMirv
                ? ModernWarfareRegistries.MIRV_BALLISTIC_MISSILE_ITEM
                : ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM;

        BallisticMissileEntity missile = BallisticLaunches.spawn(
                level, launch, solution.get(), aim, config, round, warhead, sampler, "");
        String marvTag = marv ? " + MaRV" : "";
        if (isMirv) {
            List<WarheadKind> rvs = Collections.nCopies(Math.max(2, Math.min(MunitionConfig.MAX_MIRV_SLOTS, rvCount)), kind);
            MunitionConfig cfg = new MunitionConfig(rvs, false, false, false, marv);
            missile.setMunitionConfig(cfg);
            BallisticFlightManager.get(level).setMunitionConfig(missile.missionId(), cfg);
            src.sendSuccess(() -> Component.literal(String.format(
                    "Launched %d-RV MIRV (%s%s) at %d, %d, %d (apogee %.0f, TOF %.1fs)",
                    rvs.size(), kind.displayName(), marvTag,
                    (int) aim.x(), (int) aim.y(), (int) aim.z(),
                    solution.get().apogee(), solution.get().flightTime())), true);
        } else {
            if (marv) {
                MunitionConfig cfg = new MunitionConfig(List.of(kind), false, false, false, true);
                missile.setMunitionConfig(cfg);
                BallisticFlightManager.get(level).setMunitionConfig(missile.missionId(), cfg);
            }
            src.sendSuccess(() -> Component.literal(String.format(
                    "Launched ballistic missile (%s%s) at %d, %d, %d (apogee %.0f, TOF %.1fs)",
                    "marker".equals(warheadId) ? "Marker" : kind.displayName(), marvTag,
                    (int) aim.x(), (int) aim.y(), (int) aim.z(),
                    solution.get().apogee(), solution.get().flightTime())), true);
        }
        return 1;
    }
}
