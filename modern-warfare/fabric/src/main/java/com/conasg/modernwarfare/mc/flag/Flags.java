package com.conasg.modernwarfare.mc.flag;

import com.conasg.modernwarfare.mc.ModernWarfare;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.StandingAndWallBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.function.Function;

/** The flags and the banner that show what a team has chosen. */
public final class Flags {
    public static final FlagPoleBlock.Small SMALL = block("small_flag", FlagPoleBlock.Small::new, pole(1.2f));
    public static final FlagPoleBlock.Large LARGE = block("large_flag", FlagPoleBlock.Large::new, pole(2.5f));
    public static final TeamBannerBlock.Standing BANNER = block("team_banner", TeamBannerBlock.Standing::new, cloth());
    public static final TeamBannerBlock.Wall WALL_BANNER = block("team_wall_banner", TeamBannerBlock.Wall::new, cloth());

    public static final BlockEntityType<FlagBlockEntity> BLOCK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            ModernWarfare.id("flag"), FabricBlockEntityTypeBuilder.create(FlagBlockEntity::new, SMALL, LARGE, BANNER, WALL_BANNER).build());

    public static final Item SMALL_ITEM = item("small_flag", props -> new BlockItem(SMALL, props));
    public static final Item LARGE_ITEM = item("large_flag", props -> new BlockItem(LARGE, props));
    public static final Item BANNER_ITEM = item("team_banner",
            props -> new StandingAndWallBlockItem(BANNER, WALL_BANNER, Direction.DOWN, props.stacksTo(16)));

    private Flags() {
    }

    /** Makes sure that all of the above is there. */
    public static void register() {
    }

    private static BlockBehaviour.Properties pole(float strength) {
        return BlockBehaviour.Properties.of().strength(strength, 2).noOcclusion().sound(SoundType.METAL).mapColor(MapColor.METAL);
    }

    private static BlockBehaviour.Properties cloth() {
        return BlockBehaviour.Properties.of().strength(1).noOcclusion().noCollision().sound(SoundType.WOOD).ignitedByLava();
    }

    private static <B extends Block> B block(String name, Function<BlockBehaviour.Properties, B> make, BlockBehaviour.Properties properties) {
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, ModernWarfare.id(name));
        return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(properties.setId(key)));
    }

    private static Item item(String name, Function<Item.Properties, BlockItem> make) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, ModernWarfare.id(name));
        BlockItem item = Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key).useBlockDescriptionPrefix()));
        item.registerBlocks(Item.BY_BLOCK, item);
        return item;
    }
}
