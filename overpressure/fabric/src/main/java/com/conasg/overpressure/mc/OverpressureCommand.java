package com.conasg.overpressure.mc;

import com.conasg.overpressure.core.math.Vec3;
import com.conasg.overpressure.core.physics.BlastPhysics;
import com.conasg.overpressure.core.physics.BlastRadii;
import com.conasg.overpressure.core.spec.BlastProfile;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.core.spec.BurstGeometry;
import com.conasg.overpressure.core.spec.NuclearVariant;
import com.conasg.overpressure.core.spec.PlumeSpec;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.engine.OverpressureEngine;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.radiation.RadiationManager;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Locale;

/**
 * Operator &amp; developer testing harness for Overpressure's parametric blast, plume, and radiation APIs.
 */
public final class OverpressureCommand {

    private static final List<String> PRESETS = List.of(
            "bomblet", "drone", "cruise_small", "mirv", "cruise_medium",
            "ballistic", "cruise_large", "airburst", "bunker_buster",
            "thermobaric", "napalm", "thermite", "thermite_shell", "toxic_gas", "tactical_smoke",
            "nuke_500t", "nuke_500t_airburst", "nuke_500t_emp", "nuke_500t_underground",
            "nuke_500t_salted", "nuke_500t_neutron", "nuke_500t_chernobyl"
    );

    private static final List<String> GEOMETRIES = List.of("surface", "airburst", "subsurface");

    private static final SuggestionProvider<CommandSourceStack> PRESET_SUGGESTIONS =
            (ctx, builder) -> SharedSuggestionProvider.suggest(PRESETS, builder);

    private static final SuggestionProvider<CommandSourceStack> GEOM_SUGGESTIONS =
            (ctx, builder) -> SharedSuggestionProvider.suggest(GEOMETRIES, builder);

    private OverpressureCommand() {}

    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(
                        Commands.literal("blast")
                                .requires(src -> src.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER))
                                // Quick CBRN test kit (Iodine + Geiger Counter + full CBRN Hazmat Suit)
                                .then(Commands.literal("reload").executes(ctx -> {
                                    OverpressureConfig.load();
                                    ctx.getSource().sendSuccess(() -> Component.literal(String.format(
                                            Locale.ROOT,
                                            "[Overpressure] Reloaded config/overpressure.json (terrain=%s, maxRadius=%.0fm, chunkLoadRadius=%d, radiation=%s)",
                                            OverpressureConfig.allowTerrainDestruction(),
                                            OverpressureConfig.maxBlastRadiusCapBlocks(),
                                            OverpressureConfig.maxBlastChunkLoadRadius(),
                                            OverpressureConfig.enableFalloutAndRadiation())), true);
                                    return 1;
                                }))
                                .then(Commands.literal("kit").executes(ctx -> {
                                    if (!(ctx.getSource().getEntity() instanceof ServerPlayer player)) {
                                        ctx.getSource().sendFailure(Component.literal("[Overpressure] This command must be run by a player."));
                                        return 0;
                                    }
                                    player.getInventory().add(new ItemStack(OverpressureItems.GEIGER_COUNTER));
                                    player.getInventory().add(new ItemStack(OverpressureItems.IODINE_TABLETS, 16));
                                    player.getInventory().add(new ItemStack(OverpressureItems.CBRN_HELMET));
                                    player.getInventory().add(new ItemStack(OverpressureItems.CBRN_CHESTPLATE));
                                    player.getInventory().add(new ItemStack(OverpressureItems.CBRN_LEGGINGS));
                                    player.getInventory().add(new ItemStack(OverpressureItems.CBRN_BOOTS));
                                    ctx.getSource().sendSuccess(() -> Component.literal(
                                            "[Overpressure] Granted Geiger Counter, Iodine Tablets, and full CBRN Suit."), false);
                                    return 1;
                                }))
                                // Non-explosive parametric gas & tactical smoke releases
                                .then(Commands.literal("smoke")
                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.SMOKE, 30, 14))
                                        .then(Commands.argument("durationSec", IntegerArgumentType.integer(5, 300))
                                                .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.SMOKE,
                                                        IntegerArgumentType.getInteger(ctx, "durationSec"), 14))
                                                .then(Commands.argument("radius", IntegerArgumentType.integer(4, 28))
                                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.SMOKE,
                                                                IntegerArgumentType.getInteger(ctx, "durationSec"),
                                                                IntegerArgumentType.getInteger(ctx, "radius"))))))
                                .then(Commands.literal("gas")
                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TOXIC_GAS, 45, 16))
                                        .then(Commands.argument("durationSec", IntegerArgumentType.integer(5, 300))
                                                .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TOXIC_GAS,
                                                        IntegerArgumentType.getInteger(ctx, "durationSec"), 16))
                                                .then(Commands.argument("radius", IntegerArgumentType.integer(4, 28))
                                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TOXIC_GAS,
                                                                IntegerArgumentType.getInteger(ctx, "durationSec"),
                                                                IntegerArgumentType.getInteger(ctx, "radius"))))))
                                .then(Commands.literal("tear_gas")
                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TEAR_GAS, 30, 12))
                                        .then(Commands.argument("durationSec", IntegerArgumentType.integer(5, 300))
                                                .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TEAR_GAS,
                                                        IntegerArgumentType.getInteger(ctx, "durationSec"), 12))
                                                .then(Commands.argument("radius", IntegerArgumentType.integer(4, 28))
                                                        .executes(ctx -> triggerPlume(ctx, PlumeSpec.Kind.TEAR_GAS,
                                                                IntegerArgumentType.getInteger(ctx, "durationSec"),
                                                                IntegerArgumentType.getInteger(ctx, "radius"))))))
                                // Radiation tools & debug outline overlay
                                .then(Commands.literal("radiation")
                                        .then(Commands.literal("debug").executes(ctx -> {
                                            if (!(ctx.getSource().getEntity() instanceof ServerPlayer sp)) {
                                                ctx.getSource().sendFailure(Component.literal("[Overpressure] This command must be run by a player."));
                                                return 0;
                                            }
                                            boolean on = RadiationManager.toggleDebugViewer(sp);
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "[Overpressure] Radioactive block debug outlines: " + (on ? "ON" : "OFF")), false);
                                            return 1;
                                        }))
                                        .then(Commands.literal("clear").executes(ctx -> {
                                            int n = OverpressureRadiation.clearAll(ctx.getSource().getLevel());
                                            ctx.getSource().sendSuccess(() -> Component.literal(
                                                    "[Overpressure] Cleared " + n + " radioactive blocks in this dimension."), true);
                                            return 1;
                                        }))
                                        .then(Commands.literal("check").executes(ctx -> {
                                            var src = ctx.getSource();
                                            if (src.getEntity() instanceof ServerPlayer sp) {
                                                var sample = RadiationManager.samplePlayerExposure(src.getLevel(), sp, true);
                                                src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                                                        "[Overpressure] Exposed: %s (effective: %s) | Visible hot blocks: %d",
                                                        OverpressureRadiation.formatDoseRate(sample.rawExposedUSvH()),
                                                        OverpressureRadiation.formatDoseRate(sample.effectiveExposedUSvH()),
                                                        sample.exposedBlockCount())), false);
                                            }
                                            return 1;
                                        }))
                                        .then(Commands.literal("set")
                                                .then(Commands.argument("uSvPerHour", FloatArgumentType.floatArg(5.0f, 2_000_000.0f))
                                                        .executes(ctx -> setBlockRad(ctx, FloatArgumentType.getFloat(ctx, "uSvPerHour"), 0.0f))
                                                        .then(Commands.argument("halfLifeSec", FloatArgumentType.floatArg(0.0f, 86400.0f))
                                                                .executes(ctx -> setBlockRad(ctx,
                                                                        FloatArgumentType.getFloat(ctx, "uSvPerHour"),
                                                                        FloatArgumentType.getFloat(ctx, "halfLifeSec"))))))
                                        .then(Commands.literal("test_item")
                                                .then(Commands.argument("uSvPerHour", FloatArgumentType.floatArg(0.0f, 2_000_000.0f))
                                                        .executes(ctx -> setHeldItemRad(ctx, FloatArgumentType.getFloat(ctx, "uSvPerHour"))))))
                                .then(Commands.literal("info")
                                        .then(Commands.argument("preset", StringArgumentType.word())
                                                .suggests(PRESET_SUGGESTIONS)
                                                .executes(ctx -> showInfo(ctx, BlastSpec.DEFAULT_WORLD_SCALE))
                                                .then(Commands.argument("scale", DoubleArgumentType.doubleArg(0.1, 3.0))
                                                        .executes(ctx -> showInfo(ctx, DoubleArgumentType.getDouble(ctx, "scale"))))))
                                .then(Commands.literal("custom")
                                        .then(Commands.argument("energyMJ", DoubleArgumentType.doubleArg(0.5, 10_000_000.0))
                                                .then(Commands.argument("geometry", StringArgumentType.word())
                                                        .suggests(GEOM_SUGGESTIONS)
                                                        .executes(ctx -> detonateCustom(ctx, ctx.getSource().getPosition(), BlastSpec.DEFAULT_WORLD_SCALE))
                                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                                .executes(ctx -> detonateCustom(ctx, Vec3Argument.getVec3(ctx, "pos"), BlastSpec.DEFAULT_WORLD_SCALE))
                                                                .then(Commands.argument("scale", DoubleArgumentType.doubleArg(0.1, 3.0))
                                                                        .executes(ctx -> detonateCustom(ctx, Vec3Argument.getVec3(ctx, "pos"), DoubleArgumentType.getDouble(ctx, "scale"))))))))
                                .then(Commands.argument("preset", StringArgumentType.word())
                                        .suggests(PRESET_SUGGESTIONS)
                                        .executes(ctx -> detonatePreset(ctx, ctx.getSource().getPosition(), BlastSpec.DEFAULT_WORLD_SCALE))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(ctx -> detonatePreset(ctx, Vec3Argument.getVec3(ctx, "pos"), BlastSpec.DEFAULT_WORLD_SCALE))
                                                .then(Commands.argument("scale", DoubleArgumentType.doubleArg(0.1, 3.0))
                                                        .executes(ctx -> detonatePreset(ctx, Vec3Argument.getVec3(ctx, "pos"), DoubleArgumentType.getDouble(ctx, "scale"))))))));
    }

    private static int triggerPlume(CommandContext<CommandSourceStack> ctx, PlumeSpec.Kind kind, int durationSec, int radius) {
        var mcPos = ctx.getSource().getPosition();
        ServerLevel level = ctx.getSource().getLevel();
        PlumeSpec spec = PlumeSpec.builder(mcPos.x, mcPos.y + 0.5, mcPos.z, kind)
                .radiusBlocks(radius)
                .durationTicks(durationSec * 20)
                .emitterTicks(Math.min(240, (durationSec * 20) / 3))
                .seed(level.getRandom().nextLong())
                .build();
        OverpressureEngine.releasePlume(level, spec);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[Overpressure] Released %s (radius %dm, duration %ds, door-seeping 3D plume)",
                kind.id(), radius, durationSec)), true);
        return 1;
    }

    private static int setBlockRad(CommandContext<CommandSourceStack> ctx, float rateUSvH, float halfLifeSec) {
        var src = ctx.getSource();
        BlockPos target = BlockPos.containing(src.getPosition()).below();
        OverpressureRadiation.irradiateBlock(src.getLevel(), target, rateUSvH, halfLifeSec);
        String decayStr = halfLifeSec <= 0.0f ? "permanent" : String.format(Locale.ROOT, "half-life %.0fs", halfLifeSec);
        src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[Overpressure] Marked block (%d, %d, %d) radioactive: %s (%s)",
                target.getX(), target.getY(), target.getZ(),
                OverpressureRadiation.formatDoseRate(rateUSvH), decayStr)), true);
        return 1;
    }

    private static int setHeldItemRad(CommandContext<CommandSourceStack> ctx, float rateUSvH) {
        var src = ctx.getSource();
        if (!(src.getEntity() instanceof ServerPlayer sp)) {
            src.sendFailure(Component.literal("[Overpressure] Must be run by a player holding an item."));
            return 0;
        }
        ItemStack held = sp.getMainHandItem();
        if (held.isEmpty()) {
            src.sendFailure(Component.literal("[Overpressure] Hold any item in your main hand first."));
            return 0;
        }
        if (rateUSvH <= 0.0f) {
            RadiationManager.unregisterRadioactiveItem(held.getItem());
            src.sendSuccess(() -> Component.literal(
                    "[Overpressure] Cleared test radioactivity from item: " + held.getHoverName().getString()), true);
        } else {
            OverpressureRadiation.registerRadioactiveItem(held.getItem(), rateUSvH);
            src.sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                    "[Overpressure] Registered %s as radioactive (%s per item) for inventory & chest testing.",
                    held.getHoverName().getString(), OverpressureRadiation.formatDoseRate(rateUSvH))), true);
        }
        return 1;
    }

    private static int detonatePreset(CommandContext<CommandSourceStack> ctx,
                                      net.minecraft.world.phys.Vec3 mcPos, double scale) {
        String name = StringArgumentType.getString(ctx, "preset").toLowerCase(Locale.ROOT);
        Vec3 origin = new Vec3(mcPos.x, mcPos.y, mcPos.z);
        BlastSpec spec = buildPreset(name, origin, scale, ctx.getSource().getLevel().getRandom().nextLong());
        if (spec == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown blast preset: " + name));
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        if (spec.profile().isFuelAir()) {
            OverpressureEngine.detonateFuelAir(level, spec);
        } else {
            OverpressureEngine.detonate(level, spec);
        }
        BlastRadii r = BlastPhysics.characteristicRadii(spec);
        double empR = BlastPhysics.empRadiusBlocks(spec);
        String empSuffix = empR > 0.0 ? String.format(Locale.ROOT, ", EMP %.0fm", empR) : "";
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[Overpressure] Detonated %s (%.1f MJ, scale %.2f) — crater %.1fm soil, lethal %.1fm, glass %.1fm%s",
                name, spec.energyMJ(), scale, r.craterRadiusSoil(), r.lethalOpenRadius(), r.fragileGlassRadius(), empSuffix)), true);
        return 1;
    }

    private static int detonateCustom(CommandContext<CommandSourceStack> ctx,
                                      net.minecraft.world.phys.Vec3 mcPos, double scale) {
        double energyMJ = DoubleArgumentType.getDouble(ctx, "energyMJ");
        String geomStr = StringArgumentType.getString(ctx, "geometry").toLowerCase(Locale.ROOT);
        BurstGeometry geom = switch (geomStr) {
            case "surface" -> BurstGeometry.SURFACE;
            case "airburst" -> BurstGeometry.airburst(14.0);
            case "subsurface" -> BurstGeometry.subsurface(4.0);
            default -> null;
        };
        if (geom == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown geometry: " + geomStr + " (use surface|airburst|subsurface)"));
            return 0;
        }
        Vec3 origin = new Vec3(mcPos.x, mcPos.y, mcPos.z);
        BlastSpec spec = BlastSpec.builder(origin)
                .energyMJ(energyMJ)
                .burstGeometry(geom)
                .profile(energyMJ >= 250_000.0 ? BlastProfile.TACTICAL_NUCLEAR : BlastProfile.HIGH_EXPLOSIVE)
                .worldScale(scale)
                .seed(ctx.getSource().getLevel().getRandom().nextLong())
                .build();

        OverpressureEngine.detonate(ctx.getSource().getLevel(), spec);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[Overpressure] Detonated custom %.1f MJ (%s, scale %.2f)", energyMJ, geomStr, scale)), true);
        return 1;
    }

    private static int showInfo(CommandContext<CommandSourceStack> ctx, double scale) {
        String name = StringArgumentType.getString(ctx, "preset").toLowerCase(Locale.ROOT);
        BlastSpec spec = buildPreset(name, Vec3.ZERO, scale, 0L);
        if (spec == null) {
            ctx.getSource().sendFailure(Component.literal("Unknown blast preset: " + name));
            return 0;
        }
        BlastRadii r = BlastPhysics.characteristicRadii(spec);
        ctx.getSource().sendSuccess(() -> Component.literal(String.format(Locale.ROOT,
                "[Overpressure] %s (%.1f MJ / %.1f kg TNT, scale %.2f): fireball=%.1f, soilCrater=%.1f/%.1f, "
                        + "rockCrater=%.1f/%.1f, struct=%.1f, lethal=%.1f, glass=%.1f, thermal=%.1f, blind=%.1f, plume=%.1f",
                name, spec.energyMJ(), spec.tntEquivalentKg(), scale,
                r.fireballRadius(), r.craterRadiusSoil(), r.craterDepthSoil(),
                r.craterRadiusStone(), r.craterDepthStone(),
                r.moderateStructuralRadius(), r.lethalOpenRadius(),
                r.fragileGlassRadius(), r.thermalIgnitionRadius(),
                r.flashBlindnessRadius(), r.plumeHeight())), false);
        return 1;
    }

    private static BlastSpec buildPreset(String name, Vec3 origin, double scale, long seed) {
        return switch (name) {
            case "bomblet" -> BlastSpec.builder(origin).tntEquivalentKg(1.0)
                    .profile(BlastProfile.FRAG_BOMBLET).worldScale(scale).seed(seed).build();
            case "drone" -> BlastSpec.builder(origin).energyMJ(150.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "cruise_small" -> BlastSpec.builder(origin).energyMJ(500.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "mirv" -> BlastSpec.builder(origin).energyMJ(600.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "cruise_medium" -> BlastSpec.builder(origin).energyMJ(1_700.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "ballistic" -> BlastSpec.builder(origin).energyMJ(2_100.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "cruise_large" -> BlastSpec.builder(origin).energyMJ(3_800.0)
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "airburst" -> BlastSpec.builder(origin.add(0, 12, 0)).energyMJ(1_700.0)
                    .burstGeometry(BurstGeometry.airburst(12.0))
                    .profile(BlastProfile.HIGH_EXPLOSIVE).worldScale(scale).seed(seed).build();
            case "bunker_buster" -> BlastSpec.builder(origin.add(0, -4, 0)).energyMJ(1_700.0)
                    .burstGeometry(BurstGeometry.subsurface(4.0))
                    .profile(BlastProfile.BUNKER_BUSTER).worldScale(scale).seed(seed).build();
            case "thermobaric" -> BlastSpec.builder(origin).energyMJ(1_200.0)
                    .profile(BlastProfile.THERMOBARIC).worldScale(scale).seed(seed).build();
            case "napalm" -> BlastSpec.builder(origin).energyMJ(200.0)
                    .profile(BlastProfile.NAPALM).worldScale(scale).seed(seed).build();
            case "thermite" -> BlastSpec.builder(origin.add(0, 26, 0)).energyMJ(150.0)
                    .burstGeometry(BurstGeometry.airburst(26.0))
                    .profile(BlastProfile.THERMITE).worldScale(scale).seed(seed).build();
            case "thermite_shell" -> BlastSpec.builder(origin).energyMJ(30.0)
                    .burstGeometry(BurstGeometry.SURFACE).destroysTerrain(false)
                    .profile(BlastProfile.THERMITE).worldScale(scale).seed(seed).build();
            case "toxic_gas" -> BlastSpec.builder(origin).energyMJ(50.0)
                    .profile(BlastProfile.TOXIC_GAS).worldScale(scale).seed(seed).build();
            case "tactical_smoke", "smoke" -> BlastSpec.builder(origin).energyMJ(20.0)
                    .profile(BlastProfile.TACTICAL_SMOKE).worldScale(scale).seed(seed).build();
            case "nuke_500t" -> BlastSpec.builder(origin).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.SURFACE)
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_salted" -> BlastSpec.builder(origin).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.SURFACE)
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .nuclearVariant(NuclearVariant.SALTED)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_neutron" -> BlastSpec.builder(origin.add(0, 32, 0)).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.airburst(32.0))
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .nuclearVariant(NuclearVariant.NEUTRON)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_chernobyl" -> BlastSpec.builder(origin).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.SURFACE)
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .nuclearVariant(NuclearVariant.PERSISTENT)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_airburst" -> BlastSpec.builder(origin.add(0, 48, 0)).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.airburst(48.0))
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_emp" -> BlastSpec.builder(origin.add(0, 140, 0)).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.airburst(140.0))
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .worldScale(scale).destroysTerrain(false).maxEffectRadiusBlocks(180.0).seed(seed).build();
            case "nuke_500t_underground" -> BlastSpec.builder(origin.add(0, -18, 0)).tntEquivalentKg(500_000.0)
                    .burstGeometry(BurstGeometry.subsurface(18.0))
                    .profile(BlastProfile.TACTICAL_NUCLEAR)
                    .worldScale(scale).maxEffectRadiusBlocks(180.0).seed(seed).build();
            default -> null;
        };
    }
}
