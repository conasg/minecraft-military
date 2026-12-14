package com.conasg.modernwarfare.mc.registry;

import com.conasg.modernwarfare.mc.ArrayRadarBlock;
import com.conasg.modernwarfare.mc.ModernWarfare;
import com.conasg.modernwarfare.mc.RadarBlock;
import com.conasg.modernwarfare.mc.RadarBlockEntity;
import com.conasg.modernwarfare.mc.radar.RadarSpec;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;

/** The radar block family, whose variants retain distinct block-entity types. */
public final class RadarRegistrations {

    public static final RadarBlock RADAR = registerBlock("radar",
            props -> new RadarBlock(props, RadarSpec.SHORT, () -> RadarRegistrations.RADAR_BE), 3.0f, 1.5f);
    public static final BlockEntityType<RadarBlockEntity> RADAR_BE = registerBe("radar", RADAR);
    public static final BlockItem RADAR_ITEM = registerBlockItem("radar", RADAR);

    public static final RadarBlock RADAR_MEDIUM = registerBlock("radar_medium",
            props -> new RadarBlock(props, RadarSpec.MEDIUM, () -> RadarRegistrations.RADAR_MEDIUM_BE), 3.0f, 1.5f);
    public static final BlockEntityType<RadarBlockEntity> RADAR_MEDIUM_BE = registerBe("radar_medium", RADAR_MEDIUM);
    public static final BlockItem RADAR_MEDIUM_ITEM = registerBlockItem("radar_medium", RADAR_MEDIUM);

    public static final ArrayRadarBlock RADAR_ARRAY = registerBlock("radar_array",
            props -> new ArrayRadarBlock(props, RadarSpec.ARRAY, () -> RadarRegistrations.RADAR_ARRAY_BE), 4.0f, 2.0f);
    public static final BlockEntityType<RadarBlockEntity> RADAR_ARRAY_BE = registerBe("radar_array", RADAR_ARRAY);
    public static final BlockItem RADAR_ARRAY_ITEM = registerBlockItem("radar_array", RADAR_ARRAY);

    private RadarRegistrations() {
    }

    public static void register() {
        // Static initializers perform registration.
    }

    private static <B extends Block> B registerBlock(
            String name, java.util.function.Function<BlockBehaviour.Properties, B> factory,
            float destroyTime, float explosionResistance) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, id);
        BlockBehaviour.Properties props = BlockBehaviour.Properties.of()
                .setId(key)
                .strength(destroyTime, explosionResistance)
                .requiresCorrectToolForDrops()
                .noOcclusion();
        return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props));
    }

    private static BlockEntityType<RadarBlockEntity> registerBe(String name, Block block) {
        Identifier id = ModernWarfare.id(name);
        @SuppressWarnings("unchecked")
        BlockEntityType<RadarBlockEntity>[] holder = new BlockEntityType[1];
        BlockEntityType<RadarBlockEntity> type = Registry.register(
                BuiltInRegistries.BLOCK_ENTITY_TYPE, id,
                FabricBlockEntityTypeBuilder.create(
                        (pos, state) -> new RadarBlockEntity(holder[0], pos, state), block).build());
        holder[0] = type;
        return type;
    }

    private static BlockItem registerBlockItem(String name, Block block) {
        Identifier id = ModernWarfare.id(name);
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
        return Registry.register(BuiltInRegistries.ITEM, key,
                new BlockItem(block, new Item.Properties().setId(key).useBlockDescriptionPrefix()));
    }
}
