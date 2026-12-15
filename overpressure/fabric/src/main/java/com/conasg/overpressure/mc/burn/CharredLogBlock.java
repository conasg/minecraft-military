package com.conasg.overpressure.mc.burn;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Scorched, fireproof wood log left behind when natural trees burn down.
 *
 * <p>Tagged in {@code #minecraft:logs} (not {@code #minecraft:logs_that_burn}) and unregistered
 * from {@code FireBlock} flammability so fire cannot destroy it again. Newly charred logs spawn
 * with {@link #SMOLDERING}{@code = true}, emitting subtle gray smoke, glowing orange ember
 * particles, and a dim pulsed warm glow (including LabPBR emissives for Iris/Complementary shaders)
 * before cooling down to {@code smoldering = false} via random ticks (~10 min dry, ~2 min in rain).
 */
public class CharredLogBlock extends RotatedPillarBlock {

    public static final BooleanProperty SMOLDERING = BooleanProperty.create("smoldering");

    /** Dry cooldown: 1/9 random ticks (~10.2 min average at default randomTickSpeed = 3). */
    private static final int DRY_COOL_ODDS = 9;
    /** Rain cooldown: 1/2 random ticks (~2.3 min average when rained on). */
    private static final int RAIN_COOL_ODDS = 2;

    public CharredLogBlock(Properties properties) {
        super(properties);
        this.registerDefaultState(this.defaultBlockState()
                .setValue(AXIS, Direction.Axis.Y)
                .setValue(SMOLDERING, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(SMOLDERING);
    }

    @Override
    protected boolean isRandomlyTicking(BlockState state) {
        return state.getValue(SMOLDERING);
    }

    @Override
    protected void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!state.getValue(SMOLDERING)) {
            return;
        }
        boolean raining = level.isRainingAt(pos.above());
        int odds = raining ? RAIN_COOL_ODDS : DRY_COOL_ODDS;
        if (random.nextInt(odds) != 0) {
            return;
        }
        level.setBlock(pos, state.setValue(SMOLDERING, false), Block.UPDATE_CLIENTS);
        if (raining) {
            level.sendParticles(ParticleTypes.SMOKE,
                    pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5,
                    4, 0.25, 0.12, 0.25, 0.015);
            level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS,
                    0.22f, 1.8f + random.nextFloat() * 0.4f);
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(SMOLDERING)) {
            return;
        }
        // Occasional lazy gray smoke rising from random points on the log
        if (random.nextInt(5) == 0) {
            double sx = pos.getX() + 0.15 + random.nextDouble() * 0.70;
            double sy = pos.getY() + 0.85 + random.nextDouble() * 0.25;
            double sz = pos.getZ() + 0.15 + random.nextDouble() * 0.70;
            level.addParticle(ParticleTypes.SMOKE, sx, sy, sz,
                    (random.nextDouble() - 0.5) * 0.012,
                    0.025 + random.nextDouble() * 0.02,
                    (random.nextDouble() - 0.5) * 0.012);
        }
        // Occasional glowing orange ember sparks popping out of exposed faces
        if (random.nextInt(12) == 0) {
            Direction face = Direction.getRandom(random);
            BlockPos adj = pos.relative(face);
            if (!level.getBlockState(adj).isSolidRender()) {
                double ex = pos.getX() + 0.5 + face.getStepX() * 0.54
                        + (face.getStepX() == 0 ? (random.nextDouble() - 0.5) * 0.75 : 0.0);
                double ey = pos.getY() + 0.5 + face.getStepY() * 0.54
                        + (face.getStepY() == 0 ? (random.nextDouble() - 0.5) * 0.75 : 0.0);
                double ez = pos.getZ() + 0.5 + face.getStepZ() * 0.54
                        + (face.getStepZ() == 0 ? (random.nextDouble() - 0.5) * 0.75 : 0.0);
                if (random.nextInt(3) == 0) {
                    level.addParticle(ParticleTypes.LAVA, ex, ey, ez, 0.0, 0.0, 0.0);
                } else {
                    level.addParticle(ParticleTypes.SMALL_FLAME, ex, ey, ez,
                            (random.nextDouble() - 0.5) * 0.008,
                            0.012 + random.nextDouble() * 0.014,
                            (random.nextDouble() - 0.5) * 0.008);
                }
            }
        }
    }
}
