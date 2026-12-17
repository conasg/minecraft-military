package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
import com.conasg.modernwarfare.core.warhead.HighExplosiveWarhead;
import com.conasg.modernwarfare.mc.flight.BallisticLaunches;
import com.conasg.modernwarfare.mc.flight.Conv;
import com.conasg.modernwarfare.mc.flight.LevelTerrainSampler;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * The rocket-artillery rack: twelve cheap unguided rockets on the <b>flat branch</b> of the
 * ballistic solve, fired as one rippling salvo with per-rocket <b>dispersion</b> — artillery
 * saturates a beaten zone, it doesn't snipe. Targeting, redstone, console salvo, designator,
 * IFF and wires are all the launch tube's, inherited; the rack loads by hand or hopper/Create
 * belt (no GUI — it's an ammo rack, not a workstation).
 */
public class MlrsBlockEntity extends LauncherBlockEntity {

    public static final int RACK_SIZE = 12;
    private static final BallisticConfig ARTILLERY_CONFIG = BallisticConfig.builder()
            .boostAccel(105).burnTime(2.0).ejectSpeed(25).railLaunch(true)
            .dragCoeff(0.00003).minLoftDeg(6).maxLoftDeg(44)
            .hitRadius(4).maxFlightTime(45).reentryHandoff(60)
            .build();

    /** Per-rocket dispersion: each rocket aims at its OWN scattered point on a disc around the
     * target and re-solves for it. The radius is a BASE plus a range-proportional term —
     * {@code 10 + 7% of range} — so even point-blank mortar missions scatter ~15 blocks wide
     * (no single big crater) and the beaten zone keeps growing with distance: ~38 at 400,
     * ~150 at max range. Proper Grad chaos. */
    private static final double DISPERSION_BASE = 10.0;
    private static final double DISPERSION_FRACTION = 0.07;
    /** Ripple spacing between rockets: a fast drumroll, not a single bang. */
    private static final int RIPPLE_MIN_TICKS = 3;
    private static final int RIPPLE_JITTER_TICKS = 5;
    /** Each rocket carries a small HE head — the area effect comes from the count. */
    private static final double ROCKET_HE_POWER = 3.0;
    private static final double ROCKET_HE_RADIUS = 4.5;
    /**
     * The charge ladder: burn-time fractions tried full-charge first. Minimum range is bound to
     * the burn distance, so close fire missions use a reduced charge — exactly how real artillery
     * manages its range bands. Together the bands cover ≈ 55–2350 with no gaps.
     */
    private static final double[] CHARGE_SCALES = {1.0, 0.6, 0.35, 0.2};
    /** The standard firing band: STEEP, like a real Grad — every mission visibly arcs, and the
     * near-vertical top end (87.5°) on the smallest charge gives a TRUE mortar shot: minimum
     * range ~15 blocks (Minecraft scale beats realism here, deliberately). The flat branch is
     * reserved for extreme range, where its loft is 30°+ anyway. */
    private static final double LOFTED_MIN_DEG = 46;
    private static final double LOFTED_MAX_DEG = 87.5;

    public MlrsBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.MLRS_BE, pos, state, RACK_SIZE);
    }

    @Override
    public boolean acceptsRound(ItemStack stack) {
        return stack.is(ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM);
    }

    @Override
    public String networkDeviceType() {
        return "MLRS RACK";
    }

    @Override
    public String networkStatusDetail() {
        return rocketsLoaded() + "/" + RACK_SIZE + " RKTS";
    }

    /** The artillery rocket: rail-launched (no pitch-over), short hot burn, flat fast arcs. */
    public static BallisticConfig artilleryConfig() {
        return ARTILLERY_CONFIG;
        // Envelope ≈ [265, 2350]: artillery has a real MINIMUM range (the burn distance) — close-in
        // defence is someone else's job. The refusal message quotes both bounds.
    }

    public int rocketsLoaded() {
        return magazine.loadedCount();
    }

    private boolean consumeOneRocket() {
        return magazine.consumeOne();
    }

    /**
     * Fire mission: solve the flat branch once, then ripple the ENTIRE rack at it, each rocket
     * with its own loft/azimuth scatter. Returns the first rocket (the console's board entry).
     */
    @Nullable
    @Override
    public CruiseMissileEntity fireAt(@Nullable BlockPos target) {
        if (target == null || !(getLevel() instanceof ServerLevel server) || !isLoaded()) {
            return null;
        }
        if (DimensionInterference.isScrambled(server)) {
            Broadcasts.nearby(server, DimensionInterference.scrambledMessage(server, "MLRS"),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 0.55f);
            return null;
        }
        Vec3 muzzle = Vec3.atCenterOf(getBlockPos().above());
        BallisticConfig config = artilleryConfig();

        LevelTerrainSampler sampler = new LevelTerrainSampler(server);
        var aim = BallisticLaunches.surfaceTarget(target, sampler);

        // Doctrine: LOFTED fire is the default — full charge first, stepping down the charge
        // ladder for closer targets, so every mission climbs and plunges like a real Grad's.
        Optional<BallisticSolver.Solution> solution = Optional.empty();
        for (double scale : CHARGE_SCALES) {
            BallisticConfig charge = config.withBurnTime(config.burnTime() * scale)
                    .withLoftBand(LOFTED_MIN_DEG, LOFTED_MAX_DEG);
            solution = BallisticSolver.solve(Conv.core(muzzle), aim, charge);
            if (solution.isPresent()) {
                config = charge;
                break;
            }
        }
        boolean flatBranch = false;
        if (solution.isEmpty()) {
            // Beyond the lofted reach: the flat branch stretches to maximum range (and out
            // there its loft is 30°+, so the trajectory still reads as an arc).
            solution = BallisticSolver.solveFlat(Conv.core(muzzle), aim, config);
            flatBranch = solution.isPresent();
        }
        if (solution.isEmpty()) {
            double[] full = BallisticSolver.envelope(Conv.core(muzzle), aim.y(), config, true);
            double[] reduced = BallisticSolver.envelope(Conv.core(muzzle), aim.y(),
                    config.withBurnTime(config.burnTime() * CHARGE_SCALES[CHARGE_SCALES.length - 1])
                            .withLoftBand(LOFTED_MIN_DEG, LOFTED_MAX_DEG), false);
            double range = Conv.core(muzzle).horizontalDistance(aim);
            Broadcasts.nearby(server, Component.translatable(
                    "message.modern_warfare.broadcast.mlrs_no_solution",
                    Math.round(range), Math.round(reduced[0]), Math.round(full[1])),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS,
                    1.0f, 0.6f);
            return null;
        }

        final BallisticConfig charge = config; // the ladder's pick, snapshotted for the ripple
        final BallisticSolver.Solution mission = solution.get();
        final boolean flat = flatBranch;
        int rack = rocketsLoaded();
        BlockPos rackPos = getBlockPos();
        CruiseMissileEntity first = launchOne(server, muzzle, aim, mission, charge, flat, sampler);
        int delay = 0;
        for (int i = 1; i < rack; i++) {
            delay += RIPPLE_MIN_TICKS + server.getRandom().nextInt(RIPPLE_JITTER_TICKS);
            DelayedEffects.schedule(delay, () -> {
                // The fire mission dies with the rack (broken mid-salvo = no more launches).
                if (server.getBlockEntity(rackPos) instanceof MlrsBlockEntity rackBe) {
                    rackBe.launchOne(server, muzzle, aim, mission, charge, flat, sampler);
                }
            });
        }
        return first;
    }

    /** One rocket off the rail at its OWN scattered aim point; opens a manager mission like any arc. */
    @Nullable
    private CruiseMissileEntity launchOne(ServerLevel server, Vec3 muzzle,
                                          com.conasg.modernwarfare.core.math.Vec3 aim,
                                          BallisticSolver.Solution solution, BallisticConfig config,
                                          boolean flatBranch, LevelTerrainSampler sampler) {
        if (!consumeOneRocket()) {
            return null;
        }
        // A disc of scatter around the target, scaled to range; this rocket gets a full solve
        // to its own point (falling back to the salvo's central solution at the band's edges).
        double range = Conv.core(muzzle).horizontalDistance(aim);
        double radius = (DISPERSION_BASE + range * DISPERSION_FRACTION) * Math.sqrt(server.getRandom().nextDouble());
        double angle = server.getRandom().nextDouble() * Math.PI * 2;
        double sx = aim.x() + Math.sin(angle) * radius;
        double sz = aim.z() + Math.cos(angle) * radius;
        // Re-ground the scattered point at ITS own column — a point blown off a roof aims at the
        // ground beside the building, not at a phantom plane at roof height. (Unloaded chunks
        // report the world floor; fall back to the target's elevation until the ticket loads.)
        double sy = sampler.groundHeight(sx, sz);
        if (sy <= server.getMinY() + 1) {
            sy = aim.y();
        }
        com.conasg.modernwarfare.core.math.Vec3 scatterAim = new com.conasg.modernwarfare.core.math.Vec3(sx, sy, sz);
        BallisticSolver.Solution scattered = (flatBranch
                ? BallisticSolver.solveFlat(Conv.core(muzzle), scatterAim, config)
                : BallisticSolver.solve(Conv.core(muzzle), scatterAim, config))
                .orElse(solution);

        BallisticMissileEntity rocket = BallisticLaunches.spawn(
                server, muzzle, scattered, scatterAim, config,
                ModernWarfareRegistries.ARTILLERY_ROCKET_ITEM,
                new HighExplosiveWarhead(ROCKET_HE_POWER, ROCKET_HE_RADIUS, true),
                sampler, iffCode());
        server.playSound(null, getBlockPos(), ModernWarfareSounds.INTERCEPTOR_LAUNCH, SoundSource.BLOCKS,
                ModernWarfareSounds.LAUNCH_VOLUME, 1.3f);
        return rocket;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.mlrs");
    }
}
