package com.conasg.overpressure.mc.engine;

import com.conasg.overpressure.mc.world.LandNews;
import com.conasg.overpressure.mc.world.LoadedLand;
import com.conasg.overpressure.core.math.BlockCoord;
import com.conasg.overpressure.core.sim.CraterGeologyPlanner;
import com.conasg.overpressure.core.sim.TreeBlastPlanner;
import com.conasg.overpressure.core.sim.WavefrontSolver;
import com.conasg.overpressure.core.spec.BlastSpec;
import com.conasg.overpressure.mc.api.OverpressureEvents;
import com.conasg.overpressure.mc.api.OverpressureEvents.BlastModificationKind;
import com.conasg.overpressure.mc.burn.AshLayerBlock;
import com.conasg.overpressure.mc.burn.CharredLogBlock;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import com.conasg.overpressure.mc.radiation.RadiationSavedData;
import com.conasg.overpressure.mc.world.BlockMaterialMapper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Server-thread world block mutator for one detonation: executes crater excavation,
 * water/ice evaporation, crater geology (floor alteration, rim piling, scorching), whole-tree
 * blast actions, fragile shattering, and thermal fire ignition — all consistently guarded by
 * {@link OverpressureEvents#BLOCK_MODIFICATION}.
 */
final class BlastTerrainMutator {

    static final int BULK_SET_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    /** Rubble thrown up round the crater. What lands on a wall comes down with it. */
    private final Set<BlockPos> heaped = new HashSet<>();
    /** A whole warehouse of it at once would stop the server. The rest is only blown apart. */
    private static final int MOST_COOKED_OFF = 128;
    private static final int SHORTEST_FUSE = 2;
    private static final int FUSE_SPREAD = 12;

    private int cookedOff;
    private final ServerLevel level;
    private final BlastSpec spec;

    BlastTerrainMutator(ServerLevel level, BlastSpec spec) {
        this.level = level;
        this.spec = spec;
    }

    /** Every change goes through here, so that players far away hear of it. */
    private void change(BlockPos pos, BlockState state, int flags) {
        LandNews.note(level, pos);
        level.setBlock(pos, state, flags);
    }

    boolean canModify(BlockPos pos, BlastModificationKind kind) {
        return OverpressureEvents.canModifyBlock(level, pos, spec, kind);
    }

    void evaporateWater(BlockCoord wc) {
        BlockPos pos = new BlockPos(wc.x(), wc.y(), wc.z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.WATER_EVAPORATE)) {
            return;
        }
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.WATER)) {
            boolean touchesFluid = hasAdjacentFluid(pos);
            change(pos, Blocks.AIR.defaultBlockState(), touchesFluid ? Block.UPDATE_ALL : BULK_SET_FLAGS);
            if (touchesFluid) {
                wakeAdjacentFluids(pos);
            }
        }
    }

    void thawLakeIce(BlockCoord ic) {
        BlockPos pos = new BlockPos(ic.x(), ic.y(), ic.z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.WATER_EVAPORATE)) {
            return;
        }
        BlockState st = level.getBlockState(pos);
        if (st.is(Blocks.ICE) || st.is(Blocks.FROSTED_ICE)) {
            if (isLiveWaterLevelIce(pos)) {
                change(pos, Blocks.WATER.defaultBlockState(), BULK_SET_FLAGS);
                BlockPos abovePos = pos.above();
                BlockState above = level.getBlockState(abovePos);
                if (above.is(Blocks.SNOW)) {
                    change(abovePos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                }
            } else {
                change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }
    }

    void excavateCraterBlock(BlockCoord coord, int setFlags) {
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.CRATER_EXCAVATE)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (!state.isAir() && !BlockMaterialMapper.classify(state).isIndestructible()) {
            boolean wasFallout = state.is(OverpressureItems.FALLOUT_ASH);
            boolean touchesFluid = hasAdjacentFluid(pos);
            change(pos, Blocks.AIR.defaultBlockState(), touchesFluid || setFlags == Block.UPDATE_ALL ? LoadedLand.updateFlags(level, pos) : setFlags);
            cookOff(pos, state);
            if (wasFallout) {
                RadiationSavedData.get(level).clearBlock(pos);
            }
            if (touchesFluid) {
                wakeAdjacentFluids(pos);
            }
        }
    }

    /** TNT that the blast reaches goes off a moment later, as with the game's own explosions. */
    private void cookOff(BlockPos pos, BlockState was) {
        if (was.is(Blocks.TNT) && cookedOff < MOST_COOKED_OFF && level.getGameRules().get(GameRules.TNT_EXPLODES)) {
            cookedOff++;
            PrimedTnt tnt = new PrimedTnt(level, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, null);
            tnt.setFuse(SHORTEST_FUSE + level.getRandom().nextInt(FUSE_SPREAD));
            level.addFreshEntity(tnt);
        }
    }

    void shatterFragileBlock(WavefrontSolver.FragileHit hit, boolean hugeFragile) {
        BlockPos pos = new BlockPos(hit.pos().x(), hit.pos().y(), hit.pos().z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.FRAGILE_SHATTER)) {
            return;
        }
        BlockState state = level.getBlockState(pos);
        if (state.is(OverpressureItems.ASH) || state.is(OverpressureItems.FALLOUT_ASH)) {
            boolean wasFallout = state.is(OverpressureItems.FALLOUT_ASH);
            int curLayers = state.getValue(AshLayerBlock.LAYERS);
            int stripped = hit.pressureKPa() >= 14.0f
                    ? curLayers
                    : Math.max(1, (int) Math.ceil((hit.pressureKPa() - 4.0f) * 0.5f));
            int remaining = curLayers - stripped;
            if (remaining <= 0) {
                change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                if (wasFallout) {
                    RadiationSavedData.get(level).clearBlock(pos);
                }
            } else {
                change(pos, state.setValue(AshLayerBlock.LAYERS, remaining), BULK_SET_FLAGS);
            }
        } else if (BlockMaterialMapper.classify(state).breaksUnderPressure()
                // Rubble the crater made of part of a wall goes down with the rest of it
                || state.getBlock() instanceof FallingBlock) {
            if (hugeFragile || !LoadedLand.hasAround(level, pos)) {
                change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            } else {
                LandNews.note(level, pos);
                level.destroyBlock(pos, false);
            }
            cookOff(pos, state);
            for (BlockPos up = pos.above(); heaped.remove(up); up = up.above()) {
                change(up, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }
    }

    void applyFloorAlteration(CraterGeologyPlanner.FloorAlteration alt) {
        BlockPos pos = new BlockPos(alt.pos().x(), alt.pos().y(), alt.pos().z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.CRATER_FLOOR_ALTER)) {
            return;
        }
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir() || BlockMaterialMapper.classify(cur).isIndestructible()) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 31 + pos.getY() * 17 + pos.getZ() * 13, 100);
        BlockState next = switch (alt.kind()) {
            case MOLTEN_LAVA -> Blocks.LAVA.defaultBlockState();
            case MAGMA_CRUST -> Blocks.MAGMA_BLOCK.defaultBlockState();
            case VITRIFIED_OBSIDIAN -> h < 82 ? Blocks.OBSIDIAN.defaultBlockState()
                    : (h < 94 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.CRYING_OBSIDIAN.defaultBlockState());
            case TRINITITE_GLASS -> h < 70 ? Blocks.TINTED_GLASS.defaultBlockState()
                    : Blocks.GLASS.defaultBlockState();
            case CHARRED_ROCK -> h < 45 ? Blocks.BASALT.defaultBlockState()
                    : (h < 80 ? Blocks.BLACKSTONE.defaultBlockState() : Blocks.TUFF.defaultBlockState());
            case CRACKED_RUBBLE -> h < 55 ? Blocks.COBBLESTONE.defaultBlockState()
                    : (h < 85 ? Blocks.GRAVEL.defaultBlockState() : Blocks.ANDESITE.defaultBlockState());
            case SCORCHED_SOIL -> h < 55 ? Blocks.COARSE_DIRT.defaultBlockState()
                    : (h < 85 ? Blocks.PODZOL.defaultBlockState() : Blocks.ROOTED_DIRT.defaultBlockState());
        };
        int flags = alt.kind() == CraterGeologyPlanner.FloorKind.MOLTEN_LAVA ? LoadedLand.updateFlags(level, pos) : BULK_SET_FLAGS;
        change(pos, next, flags);
    }

    void applyRimPlacement(CraterGeologyPlanner.RimPlacement rim) {
        BlockPos pos = new BlockPos(rim.pos().x(), rim.pos().y(), rim.pos().z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)) {
            return;
        }
        for (int drop = 0; drop < 6; drop++) {
            BlockState below = level.getBlockState(pos.below());
            if (!below.getFluidState().isEmpty()) {
                return;
            }
            var belowMat = BlockMaterialMapper.classify(below);
            if (belowMat.solid() && !belowMat.isFragile() && !belowMat.flammable()) {
                break;
            }
            pos = pos.below();
            if (pos.getY() <= level.getMinY() + 1) {
                return;
            }
        }
        BlockState finalBelow = level.getBlockState(pos.below());
        var finalBelowMat = BlockMaterialMapper.classify(finalBelow);
        if (!finalBelow.getFluidState().isEmpty()
                || !finalBelowMat.solid() || finalBelowMat.isFragile() || finalBelowMat.flammable()) {
            return;
        }

        BlockState cur = level.getBlockState(pos);
        if (!cur.getFluidState().isEmpty()) {
            return;
        }
        var curMat = BlockMaterialMapper.classify(cur);
        if (!cur.isAir() && curMat.solid() && !curMat.isFragile()) {
            return;
        }
        if (!canModify(pos, BlastModificationKind.CRATER_RIM_PLACE)) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 37 + pos.getY() * 19 + pos.getZ() * 23, 100);
        BlockState placed = switch (rim.kind()) {
            case SOIL -> h < 60 ? Blocks.COARSE_DIRT.defaultBlockState()
                    : (h < 85 ? Blocks.DIRT.defaultBlockState() : Blocks.GRAVEL.defaultBlockState());
            case RUBBLE -> h < 50 ? Blocks.COBBLESTONE.defaultBlockState()
                    : (h < 80 ? Blocks.GRAVEL.defaultBlockState() : Blocks.ANDESITE.defaultBlockState());
            case SAND -> h < 70 ? Blocks.SAND.defaultBlockState() : Blocks.SANDSTONE.defaultBlockState();
            case SCORCHED_RUBBLE -> h < 40 ? Blocks.BASALT.defaultBlockState()
                    : (h < 75 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.BLACKSTONE.defaultBlockState());
        };
        change(pos, placed, BULK_SET_FLAGS);
        heaped.add(pos);
    }

    void applySurfaceScorch(CraterGeologyPlanner.SurfaceScorch sc) {
        BlockPos pos = new BlockPos(sc.pos().x(), sc.pos().y(), sc.pos().z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.SURFACE_SCORCH)) {
            return;
        }
        BlockState cur = level.getBlockState(pos);
        if (cur.isAir()) {
            return;
        }
        int h = Math.floorMod(pos.getX() * 41 + pos.getZ() * 29, 100);
        switch (sc.kind()) {
            case MELT_SNOW -> {
                if (cur.is(Blocks.SNOW) || cur.is(Blocks.SNOW_BLOCK)) {
                    change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    BlockPos belowPos = pos.below();
                    BlockState below = level.getBlockState(belowPos);
                    if (below.hasProperty(BlockStateProperties.SNOWY) && below.getValue(BlockStateProperties.SNOWY)) {
                        change(belowPos, below.setValue(BlockStateProperties.SNOWY, false), BULK_SET_FLAGS);
                    }
                } else if (cur.is(Blocks.ICE) || cur.is(Blocks.FROSTED_ICE)) {
                    if (isLiveWaterLevelIce(pos)) {
                        change(pos, Blocks.WATER.defaultBlockState(), BULK_SET_FLAGS);
                    } else {
                        change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    }
                }
            }
            case VITRIFY_SAND -> {
                if (cur.is(Blocks.SAND) || cur.is(Blocks.RED_SAND)) {
                    change(pos, h < 65 ? Blocks.TINTED_GLASS.defaultBlockState()
                            : Blocks.GLASS.defaultBlockState(), BULK_SET_FLAGS);
                }
            }
            case HEAVY_SCORCH -> {
                if (cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.MOSS_BLOCK) || cur.is(Blocks.MYCELIUM)) {
                    BlockState dead = h < 55 ? Blocks.COARSE_DIRT.defaultBlockState()
                            : (h < 85 ? Blocks.PODZOL.defaultBlockState() : Blocks.DIRT.defaultBlockState());
                    change(pos, dead, BULK_SET_FLAGS);
                } else if (cur.is(Blocks.DIRT)) {
                    change(pos, Blocks.COARSE_DIRT.defaultBlockState(), BULK_SET_FLAGS);
                }
            }
            case DEAD_GRASS -> {
                if (cur.is(Blocks.GRASS_BLOCK) || cur.is(Blocks.MOSS_BLOCK) || cur.is(Blocks.MYCELIUM)) {
                    BlockState dead = h < 55 ? Blocks.DIRT.defaultBlockState()
                            : (h < 90 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.PODZOL.defaultBlockState());
                    change(pos, dead, BULK_SET_FLAGS);
                }
            }
        }
        if (sc.igniteGround()) {
            tryPlaceFire(sc.pos().offset(0, 1, 0));
        }
    }

    /** What is left to do for a tree that has lost its leaves: char or bark its trunk and lay down what fell. */
    record BareTree(TreeBlastPlanner.TreeAction action, @Nullable List<BlockState> fallen) {}

    /** Takes a tree's leaves off, and the wood that goes with them. Hand the answer to {@link #finishTree}. */
    BareTree stripTree(TreeBlastPlanner.TreeAction action) {
        List<BlockState> sampledFelledStates = null;
        if (!action.felledLogs().isEmpty()) {
            sampledFelledStates = new ArrayList<>(action.felledLogs().size());
            for (TreeBlastPlanner.FelledLogPlacement fell : action.felledLogs()) {
                Direction.Axis axis = fell.axis() == TreeBlastPlanner.FallAxis.X
                        ? Direction.Axis.X
                        : Direction.Axis.Z;
                BlockState placedState;
                if (fell.charred()) {
                    placedState = OverpressureItems.CHARRED_LOG.defaultBlockState()
                            .setValue(CharredLogBlock.SMOLDERING, true)
                            .setValue(RotatedPillarBlock.AXIS, axis);
                } else {
                    BlockPos srcPos = new BlockPos(fell.sourceLogPos().x(), fell.sourceLogPos().y(), fell.sourceLogPos().z());
                    BlockState srcState = LoadedLand.has(level, srcPos.getX() >> 4, srcPos.getZ() >> 4)
                            ? level.getBlockState(srcPos)
                            : Blocks.OAK_LOG.defaultBlockState();
                    if (!"wood_log".equals(BlockMaterialMapper.classify(srcState).id())) {
                        srcState = Blocks.OAK_LOG.defaultBlockState();
                    }
                    placedState = stripBarkIfAvailable(srcState);
                    if (placedState.hasProperty(RotatedPillarBlock.AXIS)) {
                        placedState = placedState.setValue(RotatedPillarBlock.AXIS, axis);
                    }
                }
                sampledFelledStates.add(placedState);
            }
        }

        for (BlockCoord c : action.blocksToRemove()) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                continue;
            }
            BlockState cur = level.getBlockState(pos);
            String matId = BlockMaterialMapper.classify(cur).id();
            if ("wood_log".equals(matId) || "leaves".equals(matId)) {
                change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                clearTreeAttachments(pos);
            }
        }
        return new BareTree(action, sampledFelledStates);
    }

    /** Fallen trunks need the ground they come to lie on, so near a crater that has to be dug first. */
    void finishTree(BareTree tree) {
        TreeBlastPlanner.TreeAction action = tree.action();
        List<BlockState> sampledFelledStates = tree.fallen();
        if (!action.logsToChar().isEmpty()) {
            BlockPos rootPos = new BlockPos(action.rootPos().x(), action.rootPos().y(), action.rootPos().z());
            boolean rootGrounded = LoadedLand.has(level, rootPos.getX() >> 4, rootPos.getZ() >> 4)
                    && level.getBlockState(rootPos.below()).isSolid();
            for (BlockCoord c : action.logsToChar()) {
                BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
                if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                        || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                    continue;
                }
                BlockState cur = level.getBlockState(pos);
                if (!"wood_log".equals(BlockMaterialMapper.classify(cur).id())) {
                    continue;
                }
                if (!rootGrounded) {
                    change(pos, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
                    clearTreeAttachments(pos);
                    continue;
                }
                BlockState charred = OverpressureItems.CHARRED_LOG.defaultBlockState()
                        .setValue(CharredLogBlock.SMOLDERING, true);
                if (cur.hasProperty(RotatedPillarBlock.AXIS)) {
                    charred = charred.setValue(RotatedPillarBlock.AXIS, cur.getValue(RotatedPillarBlock.AXIS));
                }
                change(pos, charred, BULK_SET_FLAGS);
                clearTreeAttachments(pos);
                extinguishAdjacentFire(pos);
            }
        }

        for (BlockCoord c : action.logsToStrip()) {
            BlockPos pos = new BlockPos(c.x(), c.y(), c.z());
            if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                    || !canModify(pos, BlastModificationKind.TREE_DAMAGE)) {
                continue;
            }
            BlockState cur = level.getBlockState(pos);
            if ("wood_log".equals(BlockMaterialMapper.classify(cur).id())) {
                BlockState stripped = stripBarkIfAvailable(cur);
                if (stripped != cur) {
                    change(pos, stripped, BULK_SET_FLAGS);
                }
                clearTreeAttachments(pos);
                extinguishAdjacentFire(pos);
            }
        }

        if (sampledFelledStates != null) {
            for (int i = 0; i < action.felledLogs().size(); i++) {
                TreeBlastPlanner.FelledLogPlacement fell = action.felledLogs().get(i);
                BlockPos target = new BlockPos(fell.targetPos().x(), fell.targetPos().y(), fell.targetPos().z());
                if (!LoadedLand.has(level, target.getX() >> 4, target.getZ() >> 4)
                        || !canModify(target, BlastModificationKind.TREE_DAMAGE)) {
                    continue;
                }
                BlockState cur = level.getBlockState(target);
                if (!cur.getFluidState().isEmpty()) {
                    continue;
                }
                String curId = BlockMaterialMapper.classify(cur).id();
                boolean replaceable = cur.isAir()
                        || cur.canBeReplaced()
                        || cur.is(Blocks.FIRE)
                        || cur.is(Blocks.SOUL_FIRE)
                        || "tall_grass".equals(curId)
                        || "leaves".equals(curId)
                        || "snow".equals(curId)
                        || "ash".equals(curId)
                        || "fallout_ash".equals(curId);
                if (!replaceable) {
                    continue;
                }
                BlockPos belowPos = target.below();
                BlockState below = level.getBlockState(belowPos);
                if (below.isAir() || !below.getFluidState().isEmpty() || !below.isSolid()) {
                    continue;
                }
                if (below.hasProperty(BlockStateProperties.SNOWY) && below.getValue(BlockStateProperties.SNOWY)) {
                    change(belowPos, below.setValue(BlockStateProperties.SNOWY, false), BULK_SET_FLAGS);
                }
                change(target, sampledFelledStates.get(i), BULK_SET_FLAGS);
                extinguishAdjacentFire(target);
            }
        }
    }

    void tryPlaceFire(BlockCoord coord) {
        BlockPos pos = new BlockPos(coord.x(), coord.y(), coord.z());
        if (!LoadedLand.has(level, pos.getX() >> 4, pos.getZ() >> 4)
                || !canModify(pos, BlastModificationKind.FIRE_IGNITE)) {
            return;
        }
        if (!level.isEmptyBlock(pos) || !LoadedLand.hasAround(level, pos)) {
            return;
        }
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) {
            change(pos, fire, Block.UPDATE_ALL);
        }
    }

    /** Like {@link #tryPlaceFire}, but hot enough to burn away the grass or snow that lies there. */
    void kindle(BlockPos pos) {
        if (!LoadedLand.hasAround(level, pos)) {
            return;
        }
        BlockState there = level.getBlockState(pos);
        if (there.getBlock() instanceof BaseFireBlock || !there.getFluidState().isEmpty() || !(there.isAir() || there.canBeReplaced())
                || !canModify(pos, BlastModificationKind.FIRE_IGNITE)) {
            return;
        }
        BlockState fire = BaseFireBlock.getState(level, pos);
        if (fire.canSurvive(level, pos)) {
            change(pos, fire, Block.UPDATE_ALL);
        }
    }

    private boolean isLiveWaterLevelIce(BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.is(Blocks.WATER)) {
            return true;
        }
        if (!below.isSolid() || below.isAir()) {
            return false;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos nPos = pos.relative(dir);
            if (!LoadedLand.has(level, nPos.getX() >> 4, nPos.getZ() >> 4)) {
                continue;
            }
            BlockState nState = level.getBlockState(nPos);
            if (nState.is(Blocks.WATER)) {
                return true;
            }
            if ((nState.is(Blocks.ICE) || nState.is(Blocks.FROSTED_ICE))
                    && level.getBlockState(nPos.below()).is(Blocks.WATER)) {
                return true;
            }
        }
        return false;
    }

    private boolean hasAdjacentFluid(BlockPos pos) {
        if (!LoadedLand.hasAround(level, pos)) {
            return false; // the edge of the land that is there
        }
        if (!level.getFluidState(pos.above()).isEmpty()) {
            return true;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!level.getFluidState(pos.relative(dir)).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private void wakeAdjacentFluids(BlockPos pos) {
        BlockPos above = pos.above();
        var aboveFluid = level.getFluidState(above);
        if (!aboveFluid.isEmpty()) {
            level.scheduleTick(above, aboveFluid.getType(), 1);
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos n = pos.relative(dir);
            var f = level.getFluidState(n);
            if (!f.isEmpty()) {
                level.scheduleTick(n, f.getType(), 1);
            }
        }
    }

    private static BlockState stripBarkIfAvailable(BlockState state) {
        Identifier key = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String path = key.getPath();
        if (path.startsWith("stripped_")) {
            return state;
        }
        Identifier strippedId = Identifier.fromNamespaceAndPath(key.getNamespace(), "stripped_" + path);
        if (!BuiltInRegistries.BLOCK.containsKey(strippedId)) {
            return state;
        }
        BlockState stripped = BuiltInRegistries.BLOCK.getValue(strippedId).defaultBlockState();
        if (state.hasProperty(RotatedPillarBlock.AXIS) && stripped.hasProperty(RotatedPillarBlock.AXIS)) {
            stripped = stripped.setValue(RotatedPillarBlock.AXIS, state.getValue(RotatedPillarBlock.AXIS));
        }
        return stripped;
    }

    private void clearTreeAttachments(BlockPos logPos) {
        for (Direction dir : Direction.values()) {
            BlockPos adj = logPos.relative(dir);
            if (!LoadedLand.hasAround(level, adj)) {
                continue;
            }
            BlockState s = level.getBlockState(adj);
            if (s.isAir() || !s.getFluidState().isEmpty()
                    || s.is(Blocks.FIRE) || s.is(Blocks.SOUL_FIRE)
                    || s.is(OverpressureItems.ASH)) {
                continue;
            }
            if (!s.canSurvive(level, adj)
                    || s.is(BlockTags.REPLACEABLE_BY_TREES)
                    || s.is(Blocks.COCOA)
                    || s.is(Blocks.VINE)
                    || s.is(Blocks.GLOW_LICHEN)
                    || s.is(Blocks.RESIN_CLUMP)
                    || s.is(Blocks.PALE_HANGING_MOSS)
                    || s.is(Blocks.BROWN_MUSHROOM)
                    || s.is(Blocks.RED_MUSHROOM)
                    || (dir.getAxis().isHorizontal() && s.getCollisionShape(level, adj).isEmpty()
                            && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES))) {
                change(adj, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }
    }

    private void extinguishAdjacentFire(BlockPos center) {
        if (!LoadedLand.has(level, center.getX() >> 4, center.getZ() >> 4)) {
            return;
        }
        for (Direction dir : Direction.values()) {
            BlockPos n = center.relative(dir);
            if (!LoadedLand.has(level, n.getX() >> 4, n.getZ() >> 4)) {
                continue;
            }
            BlockState st = level.getBlockState(n);
            if (st.is(Blocks.FIRE) || st.is(Blocks.SOUL_FIRE)) {
                change(n, Blocks.AIR.defaultBlockState(), BULK_SET_FLAGS);
            }
        }
    }
}
