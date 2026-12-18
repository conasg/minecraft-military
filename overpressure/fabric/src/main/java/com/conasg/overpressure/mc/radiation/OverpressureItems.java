package com.conasg.overpressure.mc.radiation;

import com.conasg.overpressure.mc.Overpressure;
import com.conasg.overpressure.mc.api.OverpressureRadiation;
import com.conasg.overpressure.mc.burn.AshLayerBlock;
import com.conasg.overpressure.mc.burn.CharredLogBlock;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAsset;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Registers Overpressure's radiological countermeasures, prospecting/cleanup tool, and basic CBRN suit:
 * <ul>
 *   <li>{@code overpressure:iodine_tablets} — cures lethal {@code Irradiated} and grants 3 min {@code Radiation Resistance}.</li>
 *   <li>{@code overpressure:geiger_counter} — live SI dose-rate readout + directional hotspot finder for cleanup &amp; Uranium prospecting.</li>
 *   <li>{@code overpressure:cbrn_helmet / chestplate / leggings / boots} — basic yellow/charcoal hazmat suit tagged {@code #overpressure:radiation_protective}.</li>
 * </ul>
 */
public final class OverpressureItems {

    /** Armor items in this tag reduce incoming radiation tick damage (21% per piece, up to 84% full suit). */
    public static final TagKey<Item> RADIATION_PROTECTIVE =
            TagKey.create(Registries.ITEM, Overpressure.id("radiation_protective"));

    public static final ResourceKey<EquipmentAsset> CBRN_ASSET =
            ResourceKey.create(EquipmentAssets.ROOT_ID, Overpressure.id("cbrn"));

    public static final ArmorMaterial CBRN_MATERIAL = new ArmorMaterial(
            22,
            createCbrnDefense(),
            10,
            SoundEvents.ARMOR_EQUIP_LEATHER,
            0.5f,
            0.0f,
            ItemTags.REPAIRS_IRON_ARMOR,
            CBRN_ASSET
    );

    /** Fixed radiation rate (µSv/h) for uniform stackable Contaminated Rubble (both in-world and carried/stored). */
    public static final float CONTAMINATED_RUBBLE_USV_H = 1_800.0f;
    /** Base inherent radiation rate (µSv/h) for collected/placed Fallout Ash layers. */
    public static final float FALLOUT_ASH_USV_H = 180.0f;

    private static final ResourceKey<Block> CONTAMINATED_RUBBLE_BLOCK_KEY =
            ResourceKey.create(Registries.BLOCK, Overpressure.id("contaminated_rubble"));
    private static final ResourceKey<Item> CONTAMINATED_RUBBLE_ITEM_KEY = key("contaminated_rubble");
    private static final ResourceKey<Block> FALLOUT_ASH_BLOCK_KEY =
            ResourceKey.create(Registries.BLOCK, Overpressure.id("fallout_ash"));
    private static final ResourceKey<Item> FALLOUT_ASH_ITEM_KEY = key("fallout_ash");
    private static final ResourceKey<Block> ASH_BLOCK_KEY =
            ResourceKey.create(Registries.BLOCK, Overpressure.id("ash"));
    private static final ResourceKey<Item> ASH_ITEM_KEY = key("ash");
    private static final ResourceKey<Block> CHARRED_LOG_BLOCK_KEY =
            ResourceKey.create(Registries.BLOCK, Overpressure.id("charred_log"));
    private static final ResourceKey<Item> CHARRED_LOG_ITEM_KEY = key("charred_log");
    private static final ResourceKey<Item> IODINE_KEY = key("iodine_tablets");
    private static final ResourceKey<Item> GEIGER_KEY = key("geiger_counter");
    private static final ResourceKey<Item> CBRN_HELMET_KEY = key("cbrn_helmet");
    private static final ResourceKey<Item> CBRN_CHEST_KEY = key("cbrn_chestplate");
    private static final ResourceKey<Item> CBRN_LEGS_KEY = key("cbrn_leggings");
    private static final ResourceKey<Item> CBRN_BOOTS_KEY = key("cbrn_boots");

    public static final Block CONTAMINATED_RUBBLE = Registry.register(
            BuiltInRegistries.BLOCK, CONTAMINATED_RUBBLE_BLOCK_KEY,
            new Block(BlockBehaviour.Properties.of()
                    .setId(CONTAMINATED_RUBBLE_BLOCK_KEY)
                    .mapColor(MapColor.COLOR_GRAY)
                    .strength(1.5f, 4.0f)
                    .sound(SoundType.GRAVEL)));

    public static final Item CONTAMINATED_RUBBLE_ITEM = Registry.register(
            BuiltInRegistries.ITEM, CONTAMINATED_RUBBLE_ITEM_KEY,
            new TooltipBlockItem(CONTAMINATED_RUBBLE,
                    new Item.Properties().setId(CONTAMINATED_RUBBLE_ITEM_KEY).useBlockDescriptionPrefix(),
                    "tooltip.overpressure.contaminated_rubble", ChatFormatting.YELLOW));

    public static final Block FALLOUT_ASH = Registry.register(
            BuiltInRegistries.BLOCK, FALLOUT_ASH_BLOCK_KEY,
            new FalloutAshLayerBlock(BlockBehaviour.Properties.of()
                    .setId(FALLOUT_ASH_BLOCK_KEY)
                    .mapColor(MapColor.COLOR_LIGHT_GRAY)
                    .replaceable()
                    .forceSolidOff()
                    .randomTicks()
                    .strength(0.15f)
                    .sound(SoundType.SAND)));

    public static final Item FALLOUT_ASH_ITEM = Registry.register(
            BuiltInRegistries.ITEM, FALLOUT_ASH_ITEM_KEY,
            new TooltipBlockItem(FALLOUT_ASH,
                    new Item.Properties().setId(FALLOUT_ASH_ITEM_KEY).useBlockDescriptionPrefix(),
                    "tooltip.overpressure.fallout_ash", ChatFormatting.YELLOW));

    public static final Block ASH = Registry.register(
            BuiltInRegistries.BLOCK, ASH_BLOCK_KEY,
            new AshLayerBlock(BlockBehaviour.Properties.of()
                    .setId(ASH_BLOCK_KEY)
                    .mapColor(MapColor.COLOR_GRAY)
                    .replaceable()
                    .forceSolidOff()
                    .randomTicks()
                    .strength(0.15f)
                    .sound(SoundType.SAND)));

    public static final Item ASH_ITEM = Registry.register(
            BuiltInRegistries.ITEM, ASH_ITEM_KEY,
            new TooltipBlockItem(ASH,
                    new Item.Properties().setId(ASH_ITEM_KEY).useBlockDescriptionPrefix(),
                    "tooltip.overpressure.ash", ChatFormatting.GRAY));

    public static final Block CHARRED_LOG = Registry.register(
            BuiltInRegistries.BLOCK, CHARRED_LOG_BLOCK_KEY,
            new CharredLogBlock(BlockBehaviour.Properties.of()
                    .setId(CHARRED_LOG_BLOCK_KEY)
                    .mapColor(MapColor.COLOR_BLACK)
                    .strength(0.8f, 0.8f)
                    .sound(SoundType.WOOD)
                    .lightLevel(state -> state.getValue(CharredLogBlock.SMOLDERING) ? 4 : 0)
                    .randomTicks()));

    public static final Item CHARRED_LOG_ITEM = Registry.register(
            BuiltInRegistries.ITEM, CHARRED_LOG_ITEM_KEY,
            new TooltipBlockItem(CHARRED_LOG,
                    new Item.Properties().setId(CHARRED_LOG_ITEM_KEY).useBlockDescriptionPrefix(),
                    "tooltip.overpressure.charred_log", ChatFormatting.GRAY));

    public static final Item IODINE_TABLETS = Registry.register(
            BuiltInRegistries.ITEM, IODINE_KEY,
            new IodineTabletsItem(new Item.Properties().setId(IODINE_KEY).stacksTo(16)));

    public static final Item GEIGER_COUNTER = Registry.register(
            BuiltInRegistries.ITEM, GEIGER_KEY,
            new GeigerCounterItem(new Item.Properties().setId(GEIGER_KEY).stacksTo(1)));

    public static final Item CBRN_HELMET = Registry.register(
            BuiltInRegistries.ITEM, CBRN_HELMET_KEY,
            new CbrnArmorItem(new Item.Properties().setId(CBRN_HELMET_KEY).humanoidArmor(CBRN_MATERIAL, ArmorType.HELMET)));

    public static final Item CBRN_CHESTPLATE = Registry.register(
            BuiltInRegistries.ITEM, CBRN_CHEST_KEY,
            new CbrnArmorItem(new Item.Properties().setId(CBRN_CHEST_KEY).humanoidArmor(CBRN_MATERIAL, ArmorType.CHESTPLATE)));

    public static final Item CBRN_LEGGINGS = Registry.register(
            BuiltInRegistries.ITEM, CBRN_LEGS_KEY,
            new CbrnArmorItem(new Item.Properties().setId(CBRN_LEGS_KEY).humanoidArmor(CBRN_MATERIAL, ArmorType.LEGGINGS)));

    public static final Item CBRN_BOOTS = Registry.register(
            BuiltInRegistries.ITEM, CBRN_BOOTS_KEY,
            new CbrnArmorItem(new Item.Properties().setId(CBRN_BOOTS_KEY).humanoidArmor(CBRN_MATERIAL, ArmorType.BOOTS)));

    public static final CreativeModeTab CREATIVE_TAB = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            Overpressure.id("overpressure"),
            FabricCreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.overpressure"))
                    .icon(() -> new ItemStack(GEIGER_COUNTER))
                    .displayItems((parameters, output) -> {
                        output.accept(GEIGER_COUNTER);
                        output.accept(IODINE_TABLETS);
                        output.accept(CBRN_HELMET);
                        output.accept(CBRN_CHESTPLATE);
                        output.accept(CBRN_LEGGINGS);
                        output.accept(CBRN_BOOTS);
                        output.accept(CHARRED_LOG_ITEM);
                        output.accept(ASH_ITEM);
                        output.accept(FALLOUT_ASH_ITEM);
                        output.accept(CONTAMINATED_RUBBLE_ITEM);
                    })
                    .build());

    private OverpressureItems() {}

    public static void register() {
        // Register Contaminated Rubble & Fallout Ash as inherently radioactive both in-world and carried/stored.
        OverpressureRadiation.registerInherentBlock(CONTAMINATED_RUBBLE, CONTAMINATED_RUBBLE_USV_H);
        OverpressureRadiation.registerRadioactiveItem(CONTAMINATED_RUBBLE_ITEM, CONTAMINATED_RUBBLE_USV_H);
        OverpressureRadiation.registerInherentBlock(FALLOUT_ASH, FALLOUT_ASH_USV_H);
        OverpressureRadiation.registerRadioactiveItem(FALLOUT_ASH_ITEM, FALLOUT_ASH_USV_H);
    }

    private static ResourceKey<Item> key(String name) {
        return ResourceKey.create(Registries.ITEM, Overpressure.id(name));
    }

    private static Map<ArmorType, Integer> createCbrnDefense() {
        Map<ArmorType, Integer> m = new EnumMap<>(ArmorType.class);
        m.put(ArmorType.BOOTS, 2);
        m.put(ArmorType.LEGGINGS, 4);
        m.put(ArmorType.CHESTPLATE, 5);
        m.put(ArmorType.HELMET, 2);
        m.put(ArmorType.BODY, 4);
        return m;
    }

    private static final class IodineTabletsItem extends Item {

        private static final int RESISTANCE_DURATION_TICKS = 3 * 60 * 20; // 3 minutes

        IodineTabletsItem(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            ItemStack stack = player.getItemInHand(hand);
            if (!level.isClientSide()) {
                boolean curedIrradiated = player.removeEffect(OverpressureEffects.IRRADIATED);
                player.addEffect(new MobEffectInstance(
                        OverpressureEffects.RADIATION_RESISTANCE,
                        RESISTANCE_DURATION_TICKS, 0, false, true, true));
                level.playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.GENERIC_EAT.value(), SoundSource.PLAYERS, 0.7f, 1.25f);
                String msg = curedIrradiated
                        ? "[Overpressure] Irradiation neutralized! Radiation Resistance active (3:00)."
                        : "[Overpressure] Potassium Iodide taken — Radiation Resistance active (3:00).";
                player.sendOverlayMessage(Component.literal(msg));
                if (!player.getAbilities().instabuild) {
                    stack.shrink(1);
                }
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> tooltip, TooltipFlag flag) {
            tooltip.accept(Component.translatable("tooltip.overpressure.iodine_tablets.1")
                    .withStyle(ChatFormatting.GREEN));
            tooltip.accept(Component.translatable("tooltip.overpressure.iodine_tablets.2")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static final class GeigerCounterItem extends Item {

        GeigerCounterItem(Properties properties) {
            super(properties);
        }

        @Override
        public InteractionResult use(Level level, Player player, InteractionHand hand) {
            if (!level.isClientSide() && level instanceof ServerLevel serverLevel && player instanceof ServerPlayer sp) {
                RadiationManager.ExposureSample sample = RadiationManager.samplePlayerExposure(serverLevel, sp, true);
                String rateStr = OverpressureRadiation.formatDoseRate(sample.geigerUSvH());
                if (sample.hotspot() != null && sample.geigerUSvH() >= 2.0f) {
                    BlockPos h = sample.hotspot();
                    double dist = Math.sqrt(h.distToCenterSqr(player.getX(), player.getEyeY(), player.getZ()));
                    float pitch = (float) Math.min(1.18, 0.92 + Math.log10(Math.max(1.0, sample.geigerUSvH())) * 0.05);
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            sample.geigerUSvH() >= 2_500.0f ? OverpressureSounds.GEIGER_CRACKLE : OverpressureSounds.GEIGER_CLICK,
                            SoundSource.PLAYERS, 0.72f, pitch);
                    sp.sendOverlayMessage(Component.literal(String.format(Locale.ROOT,
                            "[GEIGER] %s | Hottest source: (%d, %d, %d) — %.1fm away (%d visible)",
                            rateStr, h.getX(), h.getY(), h.getZ(), dist, sample.exposedBlockCount())));
                } else {
                    level.playSound(null, player.getX(), player.getY(), player.getZ(),
                            OverpressureSounds.GEIGER_CLICK, SoundSource.PLAYERS, 0.45f, 0.96f);
                    sp.sendOverlayMessage(Component.literal("[GEIGER] " + rateStr + " — Background clean."));
                }
            }
            return InteractionResult.SUCCESS;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> tooltip, TooltipFlag flag) {
            tooltip.accept(Component.translatable("tooltip.overpressure.geiger_counter.1")
                    .withStyle(ChatFormatting.YELLOW));
            tooltip.accept(Component.translatable("tooltip.overpressure.geiger_counter.2")
                    .withStyle(ChatFormatting.GRAY));
        }
    }

    private static final class CbrnArmorItem extends Item {

        CbrnArmorItem(Properties properties) {
            super(properties);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> tooltip, TooltipFlag flag) {
            tooltip.accept(Component.translatable("tooltip.overpressure.cbrn_armor")
                    .withStyle(ChatFormatting.GREEN));
        }
    }

    private static final class TooltipBlockItem extends BlockItem {

        private final String tooltipKey;
        private final ChatFormatting colour;

        TooltipBlockItem(Block block, Properties properties, String tooltipKey, ChatFormatting colour) {
            super(block, properties);
            this.tooltipKey = tooltipKey;
            this.colour = colour;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                    Consumer<Component> tooltip, TooltipFlag flag) {
            tooltip.accept(Component.translatable(tooltipKey).withStyle(colour));
        }
    }
}
