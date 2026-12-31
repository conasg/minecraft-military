package com.conasg.overpressure.mc.world;

import com.conasg.overpressure.core.world.VoxelMaterial;
import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.radiation.OverpressureItems;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.MapColor;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Maps Minecraft 26.3 {@link BlockState} instances into pure-Java {@link VoxelMaterial} descriptors.
 * Results are cached per {@link BlockState} so off-thread snapshot building runs at array speed.
 */
public final class BlockMaterialMapper {

    private static final Map<BlockState, VoxelMaterial> CACHE = new ConcurrentHashMap<>(512);

    private static final VoxelMaterial CANDLE_TORCH = new VoxelMaterial(
            "candle_torch", 0.05f, 0.98f, 3.2f, false, 0.0f, false, false);
    private static final VoxelMaterial CRYSTAL = new VoxelMaterial(
            "crystal", 0.8f, 0.88f, 8.0f, false, 0.0f, false, true);
    private static final VoxelMaterial WOOL_HAY = new VoxelMaterial(
            "wool_hay", 0.8f, 0.45f, 22.0f, true, 12.0f, true, true);
    private static final VoxelMaterial WOOD_DOOR_CLOSED = new VoxelMaterial(
            "wood_door_closed", 2.0f, 0.05f, 24.0f, true, 20.0f, true, true);
    private static final VoxelMaterial SNOW = new VoxelMaterial(
            "snow", 0.25f, 0.40f, 12.0f, false, 0.0f, true, true);
    private static final VoxelMaterial METAL_FORTIFIED = new VoxelMaterial(
            "metal_fortified", 42.0f, 0.0f, 0.0f, false, 0.0f, true, true);

    /** Wire: a blast goes through it, and close by tears it up. */
    private static final VoxelMaterial THIN_METAL = new VoxelMaterial(
            "thin_metal", 0.3f, 0.98f, 45.0f, false, 0.0f, false, false);
    /** Bars and chains: a blast goes between them, but it bends them out of the wall. */
    private static final VoxelMaterial METAL_LATTICE = new VoxelMaterial(
            "metal_lattice", 2.5f, 0.92f, 0.0f, false, 0.0f, false, true).collapsingAt(50.0f, false);
    /** Strong, but only as strong as its hinges. */
    private static final VoxelMaterial METAL_DOOR = METAL_FORTIFIED.collapsingAt(110.0f, false);
    /** Doors that stand open let everything through and are torn off all the same. */
    private static final VoxelMaterial OPEN_DOOR = new VoxelMaterial(
            "open_door", 1.0f, 0.95f, 34.0f, true, 20.0f, false, false);
    private static final VoxelMaterial OPEN_METAL_DOOR = new VoxelMaterial(
            "open_metal_door", 4.0f, 0.95f, 110.0f, false, 0.0f, false, false);
    /** Small things fixed to a wall or a floor, such as ladders, rails, levers, heads and cameras. */
    private static final VoxelMaterial FIXTURE = new VoxelMaterial(
            "fixture", 0.1f, 0.97f, 30.0f, false, 0.0f, false, false);
    private static final VoxelMaterial COBWEB = new VoxelMaterial(
            "cobweb", 0.05f, 0.98f, 8.0f, true, 6.0f, false, false);
    private static final VoxelMaterial SOFT_PLANT = new VoxelMaterial(
            "soft_plant", 0.05f, 0.98f, 12.0f, false, 0.0f, false, false);
    /** Thick glass that nobody wants to lose to a hand grenade. */
    private static final VoxelMaterial CASED_GLASS = new VoxelMaterial(
            "cased_glass", 2.0f, 0.12f, 45.0f, false, 0.0f, false, true);
    /** Goes off instead of only breaking: see BlastTerrainMutator. */
    private static final VoxelMaterial TNT = new VoxelMaterial(
            "tnt", 0.4f, 0.12f, 60.0f, true, 20.0f, true, true);
    private static final TagKey<Block> METAL_LATTICES = TagKey.create(Registries.BLOCK, Overpressure.id("metal_lattice"));
    private static final Set<Block> SOFT_PLANTS = Set.of(Blocks.SUGAR_CANE, Blocks.BROWN_MUSHROOM, Blocks.RED_MUSHROOM,
            Blocks.CRIMSON_FUNGUS, Blocks.WARPED_FUNGUS, Blocks.NETHER_WART, Blocks.SWEET_BERRY_BUSH, Blocks.CAVE_VINES,
            Blocks.CAVE_VINES_PLANT, Blocks.WEEPING_VINES, Blocks.WEEPING_VINES_PLANT, Blocks.TWISTING_VINES,
            Blocks.TWISTING_VINES_PLANT, Blocks.PALE_HANGING_MOSS, Blocks.LILY_PAD, Blocks.COCOA, Blocks.CHORUS_PLANT);
    private static final Set<Block> WOODWORK = Set.of(Blocks.JUKEBOX, Blocks.NOTE_BLOCK, Blocks.SMITHING_TABLE,
            Blocks.CHISELED_BOOKSHELF, Blocks.DAYLIGHT_DETECTOR, Blocks.BEE_NEST, Blocks.BAMBOO_MOSAIC,
            Blocks.BAMBOO_MOSAIC_STAIRS, Blocks.BAMBOO_MOSAIC_SLAB);
    private static final TagKey<Block> THIN_METALS = TagKey.create(Registries.BLOCK, Overpressure.id("thin_metal"));

    private static final float CONCRETE_KPA = 95.0f;
    /** Terracotta, sandstone and other soft walls. */
    private static final float SOFT_WALL_KPA = 40.0f;

    private BlockMaterialMapper() {}

    public static VoxelMaterial classify(BlockState state) {
        return CACHE.computeIfAbsent(state, BlockMaterialMapper::computeMaterial);
    }

    /** Fast predicate suitable for {@code LevelChunkSection.maybeHas(...)}. */
    public static boolean isFragile(BlockState state) {
        return classify(state).isFragile();
    }

    /** Fast predicate suitable for {@code LevelChunkSection.maybeHas(...)}. */
    public static boolean isFlammable(BlockState state) {
        return classify(state).flammable();
    }

    /**
     * Samples the dominant ground map color around the detonation so client dust columns and
     * base surges automatically match local biome terrain (dirt, sand, snow, stone, terracotta).
     */
    public static int sampleDominantDustRgb(ServerLevel level, BlockPos center) {
        long rSum = 0, gSum = 0, bSum = 0;
        int samples = 0;
        for (int dx = -3; dx <= 3; dx += 2) {
            for (int dz = -3; dz <= 3; dz += 2) {
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos p = center.offset(dx, dy, dz);
                    if (!LoadedLand.has(level, p.getX() >> 4, p.getZ() >> 4)) {
                        continue;
                    }
                    BlockState state = level.getBlockState(p);
                    if (state.isAir() || !state.getFluidState().isEmpty()) {
                        continue;
                    }
                    // Blasts loft the soil, not the grass blades: skip vegetation, and treat grass/moss/
                    // mycelium/podzol-topped earth as the dirt it actually excavates (no green "poison" dust).
                    if (state.is(BlockTags.LEAVES) || state.canBeReplaced()) {
                        continue;
                    }
                    MapColor mapColor = isSoil(state) ? MapColor.DIRT : state.getMapColor(level, p);
                    if (mapColor == MapColor.PLANT || mapColor == MapColor.GRASS) {
                        continue;
                    }
                    if (mapColor != MapColor.NONE) {
                        int col = mapColor.col;
                        rSum += (col >> 16) & 0xFF;
                        gSum += (col >> 8) & 0xFF;
                        bSum += col & 0xFF;
                        samples++;
                        break;
                    }
                }
            }
        }
        if (samples == 0) {
            return 0x8A7D6B; // warm dusty earth fallback
        }
        int r = (int) (rSum / samples);
        int g = (int) (gSum / samples);
        int b = (int) (bSum / samples);
        // Desaturate toward dusty earth tones: airborne dust is always greyer than the ground it came from
        int luma = (r * 77 + g * 150 + b * 29) >> 8;
        r = (r * 50 + luma * 32 + 145 * 18) / 100;
        g = (g * 45 + luma * 37 + 132 * 18) / 100;
        b = (b * 40 + luma * 42 + 118 * 18) / 100;
        return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    private static VoxelMaterial computeMaterial(BlockState state) {
        if (state.isAir()) {
            return VoxelMaterial.AIR;
        }
        if (!state.getFluidState().isEmpty()) {
            return VoxelMaterial.WATER;
        }

        Block block = state.getBlock();
        float explosionRes = block.getExplosionResistance();

        // Indestructible blocks (bedrock, barriers, end portal frames, command blocks)
        if (explosionRes >= 1_000_000.0f) {
            return VoxelMaterial.BEDROCK;
        }

        if (state.is(THIN_METALS)) {
            return THIN_METAL;
        }
        if (state.is(METAL_LATTICES)) {
            return METAL_LATTICE;
        }
        if (block == Blocks.COBWEB) {
            return COBWEB;
        }
        if (block == Blocks.BEACON || block == Blocks.CONDUIT) {
            return CASED_GLASS;
        }
        if (block == Blocks.TNT) {
            return TNT;
        }

        // Glass & pottery (high priority fragile classes)
        if (state.is(ConventionalBlockTags.GLASS_PANES)) {
            return VoxelMaterial.GLASS_PANE;
        }
        if (state.is(ConventionalBlockTags.GLASS_BLOCKS)) {
            return VoxelMaterial.GLASS_BLOCK;
        }
        if (block == Blocks.DECORATED_POT || state.is(BlockTags.FLOWER_POTS)) {
            return VoxelMaterial.POTTERY;
        }
        if (state.is(BlockTags.LANTERNS) || block == Blocks.SEA_LANTERN
                || block == Blocks.GLOWSTONE || block == Blocks.REDSTONE_LAMP) {
            return VoxelMaterial.LANTERN;
        }
        if (state.is(BlockTags.CANDLES) || block == Blocks.TORCH || block == Blocks.WALL_TORCH
                || block == Blocks.SOUL_TORCH || block == Blocks.SOUL_WALL_TORCH
                || block == Blocks.COPPER_TORCH || block == Blocks.COPPER_WALL_TORCH || block == Blocks.REDSTONE_TORCH || block == Blocks.REDSTONE_WALL_TORCH) {
            return CANDLE_TORCH;
        }
        if (block == Blocks.ICE || block == Blocks.FROSTED_ICE) {
            return VoxelMaterial.ICE;
        }
        if (state.is(BlockTags.ICE)) {
            // Packed ice / blue ice (icebergs, ice spikes, glaciers): solid glacial rock, never melts into water
            return VoxelMaterial.PACKED_ICE;
        }
        if (block == Blocks.AMETHYST_CLUSTER || block == Blocks.LARGE_AMETHYST_BUD
                || block == Blocks.MEDIUM_AMETHYST_BUD || block == Blocks.SMALL_AMETHYST_BUD
                || block == Blocks.POINTED_DRIPSTONE) {
            return CRYSTAL;
        }

        // Vegetation & foliage
        if (state.is(BlockTags.LEAVES)) {
            return VoxelMaterial.LEAVES;
        }
        if (state.is(BlockTags.REPLACEABLE_BY_TREES) || state.is(BlockTags.FLOWERS)
                || state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)) {
            return VoxelMaterial.TALL_GRASS;
        }

        // Soft flammable textiles/hay
        if (state.is(BlockTags.WOOL) || state.is(BlockTags.WOOL_CARPETS)
                || state.is(BlockTags.WOOL_STAIRS) || state.is(BlockTags.WOOL_SLABS) || block == Blocks.HAY_BLOCK) {
            return WOOL_HAY;
        }

        // Open doors, trapdoors, and fence gates act as open air passages for gas, smoke, and shockwaves!
        // Bunker doors and hatches (explosion-proof ones) are out of its way for good.
        if (block != Blocks.BARREL && state.hasProperty(BlockStateProperties.OPEN) && state.getValue(BlockStateProperties.OPEN)) {
            boolean wooden = state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS) || state.is(BlockTags.FENCE_GATES);
            return wooden ? OPEN_DOOR : explosionRes >= 25.0f ? VoxelMaterial.AIR : OPEN_METAL_DOOR;
        }

        // Wood structures (closed doors/fences/planks/logs/village furniture)
        if (state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS)
                || state.is(BlockTags.FENCE_GATES)) {
            return WOOD_DOOR_CLOSED;
        }
        if (state.is(BlockTags.ALL_SIGNS)) {
            return FIXTURE;
        }
        if (state.is(BlockTags.WOODEN_FENCES)) {
            return VoxelMaterial.FENCE;
        }
        if (block == OverpressureItems.CHARRED_LOG) {
            return VoxelMaterial.CHARRED_LOG;
        }
        if (state.is(BlockTags.LOGS)) {
            return VoxelMaterial.WOOD_LOG;
        }
        if (WOODWORK.contains(block) || state.is(BlockTags.WOODEN_SHELVES) || state.is(BlockTags.BAMBOO_BLOCKS)
                || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_STAIRS)
                || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.BEDS)
                || block == Blocks.BOOKSHELF || block == Blocks.CRAFTING_TABLE
                || block == Blocks.CHEST || block == Blocks.TRAPPED_CHEST
                || block == Blocks.BARREL || block == Blocks.COMPOSTER
                || block == Blocks.BEEHIVE || block == Blocks.SCAFFOLDING
                || block == Blocks.CARTOGRAPHY_TABLE || block == Blocks.FLETCHING_TABLE
                || block == Blocks.LECTERN || block == Blocks.LOOM) {
            return VoxelMaterial.WOOD_PLANKS;
        }

        if (block == Blocks.ENCHANTING_TABLE) {
            return VoxelMaterial.MASONRY;
        }

        // Fortified bunker materials
        if (block == Blocks.OBSIDIAN || block == Blocks.CRYING_OBSIDIAN || block == Blocks.NETHERITE_BLOCK
                || block == Blocks.ANCIENT_DEBRIS || block == Blocks.REINFORCED_DEEPSLATE
                || explosionRes >= 100.0f) {
            return VoxelMaterial.OBSIDIAN;
        }
        if (explosionRes >= 25.0f) {
            return VoxelMaterial.REINFORCED_CONCRETE;
        }
        if (block == Blocks.IRON_DOOR || block == Blocks.IRON_TRAPDOOR) {
            return METAL_DOOR;
        }
        if (block == Blocks.IRON_BLOCK
                || block == Blocks.ANVIL || block == Blocks.CHIPPED_ANVIL || block == Blocks.DAMAGED_ANVIL) {
            return METAL_FORTIFIED;
        }

        // Loose soils / sands / snow / ash / fallout ash
        if (block == OverpressureItems.ASH) {
            return VoxelMaterial.ASH;
        }
        if (block == OverpressureItems.FALLOUT_ASH) {
            return VoxelMaterial.FALLOUT_ASH;
        }
        if (state.is(BlockTags.SNOW)) {
            return SNOW;
        }
        if (state.is(BlockTags.SAND) || state.is(BlockTags.CONCRETE_POWDERS) || block == Blocks.GRAVEL || block == Blocks.SUSPICIOUS_GRAVEL) {
            return VoxelMaterial.SAND;
        }
        if (isSoil(state)) {
            return VoxelMaterial.DIRT;
        }

        // Non-solid decorative blocks (rails, buttons, levers, vines, carpets)
        if (!state.isSolid()) {
            return isNothing(state) ? VoxelMaterial.AIR : SOFT_PLANTS.contains(block) ? SOFT_PLANT : FIXTURE;
        }

        // Concrete & masonry / stone
        if (block.getDescriptionId().contains("concrete")) {
            return new VoxelMaterial("concrete", Math.max(8.0f, explosionRes * 1.4f),
                    0.01f, 0.0f, false, 0.0f, true, true).collapsingAt(CONCRETE_KPA, false);
        }
        boolean natural = isNatural(state);
        if (explosionRes >= 5.0f) {
            return natural ? VoxelMaterial.STONE : VoxelMaterial.MASONRY;
        }
        if (explosionRes >= 2.5f && !natural) {
            return VoxelMaterial.BRICK;
        }

        // Generic solid fallback mapped cleanly from Minecraft's own explosion resistance
        float res = Math.max(0.4f, explosionRes);
        float porosity = res < 1.5f ? 0.12f : 0.03f;
        return new VoxelMaterial("generic_" + (int) (res * 10), res, porosity, 0.0f, false, 0.0f, true, true)
                .collapsingAt(res < 1.5f ? SOFT_WALL_KPA : VoxelMaterial.BRICK.collapseKPa(), natural);
    }

    /** Earth in any form, whatever grows on it. */
    private static boolean isSoil(BlockState state) {
        return state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(Blocks.CLAY) || state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH);
    }

    /** What is not there for a blast at all. */
    private static boolean isNothing(BlockState state) {
        return state.is(BlockTags.FIRE) || state.is(Blocks.STRUCTURE_VOID) || state.is(Blocks.NETHER_PORTAL);
    }

    /** Whether the ground is made of this too, and not only buildings. */
    private static boolean isNatural(BlockState state) {
        Block block = state.getBlock();
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER)
                || state.is(BlockTags.TERRACOTTA) || state.is(ConventionalBlockTags.ORES)
                || block == Blocks.SANDSTONE || block == Blocks.RED_SANDSTONE || block == Blocks.CALCITE
                || block == Blocks.DRIPSTONE_BLOCK || block == Blocks.AMETHYST_BLOCK
                || block == Blocks.BUDDING_AMETHYST || block == Blocks.END_STONE || block == Blocks.MAGMA_BLOCK
                || block == Blocks.INFESTED_STONE || block == Blocks.INFESTED_DEEPSLATE
                || block == Blocks.SCULK || block == Blocks.SOUL_SOIL || block == Blocks.SOUL_SAND
                || block == Blocks.RAW_IRON_BLOCK || block == Blocks.RAW_COPPER_BLOCK || block == Blocks.CINNABAR
                || block == Blocks.SULFUR || block == Blocks.MOSS_BLOCK || block == Blocks.SNOW_BLOCK
                || state.is(BlockTags.NYLIUM) || state.is(BlockTags.WART_BLOCKS);
    }
}
