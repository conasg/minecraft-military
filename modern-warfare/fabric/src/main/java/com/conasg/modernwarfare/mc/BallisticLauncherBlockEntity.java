package com.conasg.modernwarfare.mc;

import com.conasg.modernengineering.api.DimensionInterference;
import com.conasg.modernwarfare.core.ballistic.BallisticConfig;
import com.conasg.modernwarfare.core.ballistic.BallisticSolver;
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
 * The ballistic launch tube: the cruise tube's loading/targeting/firing plumbing (designator,
 * redstone edge, console salvo, hopper/Create reload, IFF key-fill — all inherited), but firing
 * runs the {@link BallisticSolver} first. No solution — target beyond maximum range or inside the
 * minimum that even a near-vertical shot overflies — means the tube holds fire and keeps its
 * round. A solved shot opens a manager mission, so the console board and radar picture follow the
 * missile across the midcourse despawn.
 */
public class BallisticLauncherBlockEntity extends LauncherBlockEntity {

    public BallisticLauncherBlockEntity(BlockPos pos, BlockState state) {
        super(ModernWarfareRegistries.BALLISTIC_LAUNCHER_BE, pos, state);
    }

    @Override
    public boolean acceptsRound(ItemStack stack) {
        return stack.getItem() instanceof BallisticMissileItem;
    }

    @Override
    public String networkDeviceType() {
        return "BALLISTIC SILO";
    }

    /** The airframe this tube fires — the central tuning point for the standard ballistic round. */
    public static BallisticConfig ballisticConfig() {
        return BallisticConfig.defaults();
    }

    @Nullable
    @Override
    public CruiseMissileEntity fireAt(@Nullable BlockPos target) {
        if (target == null || !(getLevel() instanceof ServerLevel server) || !isLoaded()) {
            return null;
        }
        if (DimensionInterference.isScrambled(server)) {
            Broadcasts.nearby(server, DimensionInterference.scrambledMessage(server, "BALLISTIC SILO"),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 0.55f);
            return null;
        }
        Vec3 muzzle = Vec3.atCenterOf(getBlockPos().above());
        BallisticConfig config = ballisticConfig();

        // A buried aim-point resolves up to its ground column, like the cruise launch.
        LevelTerrainSampler sampler = new LevelTerrainSampler(server);
        var aim = BallisticLaunches.surfaceTarget(target, sampler);

        Optional<BallisticSolver.Solution> solution =
                BallisticSolver.solve(Conv.core(muzzle), aim, config);
        if (solution.isEmpty()) {
            // Hold fire, keep the round; tell anyone at the site why nothing happened — with numbers.
            double[] envelope = BallisticSolver.envelope(Conv.core(muzzle), aim.y(), config, false);
            double range = Conv.core(muzzle).horizontalDistance(aim);
            Broadcasts.nearby(server, Component.translatable(
                    "message.modern_warfare.broadcast.ballistic_no_solution",
                    Math.round(range), Math.round(envelope[0]), Math.round(envelope[1])),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS,
                    1.0f, 0.6f);
            return null;
        }

        ItemStack round = getItemHandler().getStackInSlot(0);
        com.conasg.modernwarfare.mc.munition.MunitionConfig cfg = com.conasg.modernwarfare.mc.munition.MunitionConfig.of(round);
        boolean isModularBallistic = round.is(ModernWarfareRegistries.BALLISTIC_MISSILE_ITEM)
                || round.is(ModernWarfareRegistries.MIRV_BALLISTIC_MISSILE_ITEM);
        if (isModularBallistic && !cfg.hasWarhead()) {
            Broadcasts.nearby(server, Component.literal(
                            "Ballistic tube: no warhead installed — load a warhead or Dummy RV at the Assembly Bench"),
                    Vec3.atCenterOf(getBlockPos()));
            server.playSound(null, getBlockPos(), ModernWarfareSounds.CONSOLE_CLICK, SoundSource.BLOCKS, 1.0f, 0.55f);
            return null;
        }

        String effectiveIff = resolveOutboundIff(cfg);
        BallisticMissileEntity missile = BallisticLaunches.spawn(
                server, muzzle, solution.get(), aim, config, round.getItem(),
                CruiseMissileItem.warheadOf(round), sampler, effectiveIff);
        missile.setMunitionConfig(cfg);
        BallisticFlightManager.get(server).setMunitionConfig(missile.missionId(), cfg);
        getItemHandler().extractItem(0, 1, false);
        server.playSound(null, getBlockPos(), ModernWarfareSounds.MISSILE_LAUNCH, SoundSource.BLOCKS,
                ModernWarfareSounds.LAUNCH_VOLUME, ModernWarfareSounds.MISSILE_LAUNCH_PITCH * 0.7f);
        return missile;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.modern_warfare.ballistic_launcher");
    }
}
