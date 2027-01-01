package com.conasg.modernwarfare.mc;

import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.SharedSuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.conasg.modernwarfare.mc.team.TeamSavedData;
import com.conasg.modernwarfare.mc.emblem.Emblems;
import com.conasg.modernwarfare.core.team.TeamRecord;
import com.conasg.modernwarfare.core.vehicle.VehicleSpec;
import com.conasg.modernwarfare.core.vehicle.Vehicles;
import com.conasg.modernwarfare.mc.vehicle.VehicleEntity;
import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.MissileConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.sensing.Track;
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

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

/**
 * {@code /modern_warfare fire [cruise|owa|ballistic|mirv] [<from>] <target> [warhead] [chaff|count]},
 * {@code /modern_warfare inspect <owa|cruise|ballistic|sam|abm|artillery> [pitch]},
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
                                .then(inspectBranch())
                                .then(vehicleBranch())
                                .then(Commands.literal("radar").executes(ModernWarfareCommand::reportRadar))
                                .then(Commands.literal("ragdoll").executes(ctx -> ragdoll(ctx, 8))
                                        .then(Commands.argument("speed", FloatArgumentType.floatArg(0, 40)).executes(ctx -> ragdoll(ctx, FloatArgumentType.getFloat(ctx, "speed")))))
                                .then(Commands.literal("flag").then(Commands.literal("remove")
                                        .then(Commands.argument("team", StringArgumentType.greedyString())
                                                .suggests(ModernWarfareCommand::suggestTeams)
                                                .executes(ModernWarfareCommand::removeEmblems))))
                                .then(Commands.literal("reload").executes(ModernWarfareCommand::reloadConfig))));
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
            "inert", "marker", "he", "airburst", "cluster", "napalm", "thermobaric", "bunker_buster", "nuke", "nuke_airburst"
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

    private static LiteralArgumentBuilder<CommandSourceStack> inspectBranch() {
        LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal("inspect");
        for (String kind : new String[] {"owa", "cruise", "ballistic", "sam", "abm", "artillery"}) {
            node.then(Commands.literal(kind)
                    .executes(ctx -> inspect(ctx, kind, 0.0f))
                    .then(Commands.argument("pitch", FloatArgumentType.floatArg(-85.0f, 85.0f))
                            .executes(ctx -> inspect(ctx, kind, FloatArgumentType.getFloat(ctx, "pitch")))));
        }
        return node;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> vehicleBranch() {
        LiteralArgumentBuilder<CommandSourceStack> node = Commands.literal("vehicle");
        for (VehicleSpec vehicle : List.of(Vehicles.UTILITY_TRUCK, Vehicles.LARS, Vehicles.HIMARS, Vehicles.BRADLEY, Vehicles.LEOPARD, Vehicles.PZH, Vehicles.GEPARD, Vehicles.APACHE, Vehicles.CHINOOK, Vehicles.A400M, Vehicles.GRIPEN, Vehicles.RIB, Vehicles.VBAT, Vehicles.TB2)) {
            node.then(Commands.literal(vehicle.id()).executes(ctx -> spawnVehicle(ctx.getSource(), vehicle)));
        }
        return node;
    }

    /** Sets one down in front of the player, side on, without building it at a vehicle bay. */
    private static int spawnVehicle(CommandSourceStack src, VehicleSpec spec) {
        ServerLevel level = src.getLevel();
        float yaw = src.getRotation().y;
        VehicleEntity truck = VehicleEntity.create(level, spec);
        if (truck == null) {
            return 0;
        }
        truck.fillUp();
        truck.park(src.getPosition().add(Vec3.directionFromRotation(0.0f, yaw).scale(4.5)).add(0.0, 0.3, 0.0), yaw - 90.0f);
        if (src.getPlayer() != null) {
            truck.markFor(VehicleEntity.markingsOf(level, src.getPlayer().getUUID()));
        }
        level.addFreshEntity(truck);
        src.sendSuccess(() -> Component.translatable("command.modern_warfare.vehicle", truck.getDisplayName()), false);
        return 1;
    }

    private static int inspect(CommandContext<CommandSourceStack> ctx, String kind, float pitchDeg) {
        CommandSourceStack src = ctx.getSource();
        ServerLevel level = src.getLevel();
        Vec3 forward = Vec3.directionFromRotation(0.0f, src.getRotation().y);
        Vec3 pos = src.getPosition().add(forward.scale(3.5)).add(0.0, 1.0, 0.0);

        CruiseMissileEntity entity = switch (kind) {
            case "owa" -> new OwaDroneEntity(ModernWarfareRegistries.OWA_DRONE, level);
            case "ballistic", "artillery" -> new BallisticMissileEntity(ModernWarfareRegistries.BALLISTIC_MISSILE, level);
            default -> new CruiseMissileEntity(ModernWarfareRegistries.CRUISE_MISSILE, level);
        };
        if (kind.equals("sam") || kind.equals("abm")) {
            entity.showAsInterceptor(kind.equals("abm"));
        } else if (kind.equals("artillery") && entity instanceof BallisticMissileEntity rocket) {
            rocket.showAsArtilleryRocket();
        }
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

    private static CompletableFuture<Suggestions> suggestTeams(CommandContext<CommandSourceStack> ctx, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(TeamSavedData.get(ctx.getSource().getServer()).directory().allTeams().stream()
                .filter(team -> !team.solo()).map(TeamRecord::name), builder);
    }

    /** Takes the flag and emblem from a team, and keeps pictures its players sent from coming back. */
    private static int removeEmblems(CommandContext<CommandSourceStack> ctx) {
        MinecraftServer server = ctx.getSource().getServer();
        TeamRecord team = TeamSavedData.get(server).directory()
                .findByNameOrCallsign(StringArgumentType.getString(ctx, "team")).orElse(null);
        if (team == null || !Emblems.takeAway(server, team.id())) {
            ctx.getSource().sendFailure(Component.literal(team == null ? "There is no such team" : "That team has not chosen a flag or emblem"));
            return 0;
        }
        ctx.getSource().sendSuccess(() -> Component.literal("Removed the flag and emblem of " + team.name()), true);
        return 1;
    }

    private static int reloadConfig(CommandContext<CommandSourceStack> ctx) {
        ModernWarfareConfig.load();
        Emblems.reload(ctx.getSource().getServer());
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

        WarheadKind.AirframeKind carrier = "owa".equals(airframe) ? WarheadKind.AirframeKind.OWA : WarheadKind.AirframeKind.CRUISE;
        WarheadKind kind = warheadKind(warheadId, carrier);
        if (kind != null && !kind.fits(carrier)) {
            src.sendFailure(doesNotFit(kind, carrier));
            return 0;
        }
        Warhead warhead = "inert".equals(warheadId) ? new InertWarhead() : kind == null ? new MarkerWarhead() : kind.createWarhead(carrier);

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

    /** @return null for a test round that carries nothing */
    @Nullable
    private static WarheadKind warheadKind(String id, WarheadKind.AirframeKind carrier) {
        return switch (id) {
            case "he" -> WarheadKind.HE;
            case "airburst" -> WarheadKind.AIRBURST;
            case "cluster" -> WarheadKind.CLUSTER;
            case "napalm" -> WarheadKind.NAPALM;
            case "thermobaric" -> carrier == WarheadKind.AirframeKind.OWA ? WarheadKind.THERMOBARIC_LIGHT : WarheadKind.THERMOBARIC;
            case "bunker_buster" -> WarheadKind.BUNKER_BUSTER;
            case "nuke" -> WarheadKind.NUCLEAR;
            case "nuke_airburst" -> WarheadKind.NUCLEAR_AIRBURST;
            default -> null;
        };
    }

    private static Component doesNotFit(WarheadKind kind, WarheadKind.AirframeKind carrier) {
        return Component.translatable("command.modern_warfare.fire.does_not_fit", kind.displayName(), carrier.displayName());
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

        WarheadKind.AirframeKind carrier = isMirv ? WarheadKind.AirframeKind.MIRV : WarheadKind.AirframeKind.BALLISTIC;
        WarheadKind asked = warheadKind(warheadId, carrier);
        WarheadKind kind = asked == null ? WarheadKind.DUMMY : asked;
        if (!kind.fits(carrier)) {
            src.sendFailure(doesNotFit(kind, carrier));
            return 0;
        }
        Warhead warhead = "marker".equals(warheadId) && !isMirv ? new MarkerWarhead() : kind.createWarhead(carrier);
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

    /** Throws whoever asks for it where they look. */
    private static int ragdoll(CommandContext<CommandSourceStack> ctx, float speed) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        net.minecraft.server.level.ServerPlayer player = ctx.getSource().getPlayerOrException();
        return com.conasg.modernwarfare.mc.ragdoll.Ragdolls.knock(player, player.getLookAngle().scale(speed), 0.4) ? 1 : 0;
    }
}
