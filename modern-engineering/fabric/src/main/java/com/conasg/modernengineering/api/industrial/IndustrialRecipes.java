package com.conasg.modernengineering.api.industrial;

import com.conasg.modernengineering.core.Diesel;
import com.conasg.modernengineering.mc.ModernEngineering;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipePropertySet;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.ColorCollection;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Extensible recipe registry for Modern Engineering's general-purpose industrial machines
 * (Ore Crusher, Chemical Mixer, Induction Smelter, Fuel Refinery).
 *
 * <p>Uses lazy {@link Supplier}&lt;{@link ItemStack}&gt; output factories so recipes can be safely
 * registered during {@code ModInitializer.onInitialize()} before MC 26.3 binds item components.
 */
public final class IndustrialRecipes {

    public record CrushRecipe(Predicate<ItemStack> matcher, Supplier<ItemStack> outputFactory, int ticks) {
        public ItemStack output() {
            return outputFactory.get();
        }

        public ItemStack copyOutput() {
            return outputFactory.get().copy();
        }
    }

    public record MixRecipe(Predicate<ItemStack> matcher, int inputCount, int waterCostMb,
                            Supplier<ItemStack> outputFactory, int ticks) {
        public ItemStack output() {
            return outputFactory.get();
        }

        public ItemStack copyOutput() {
            return outputFactory.get().copy();
        }
    }

    public record SmeltRecipe(Predicate<ItemStack> matcher, Supplier<ItemStack> outputFactory, int ticks) {
        public ItemStack output() {
            return outputFactory.get();
        }

        public ItemStack copyOutput() {
            return outputFactory.get().copy();
        }
    }

    public record CentrifugeRecipe(
            Predicate<ItemStack> matcher,
            int inputCount,
            Supplier<ItemStack> primaryFactory,
            Supplier<ItemStack> byproductFactory,
            IntSupplier durationTicksSupplier,
            float radiationUSvH,
            String passLabel
    ) {
        public ItemStack primary() {
            return primaryFactory.get();
        }

        public ItemStack byproduct() {
            return byproductFactory.get();
        }

        public int durationTicks() {
            return Math.max(10, durationTicksSupplier.getAsInt());
        }
    }

    public record RefineRecipe(Predicate<ItemStack> matcher, int inputCount, int litres, int ticks) {
    }

    private static final TagKey<Item> BIODIESEL_CROPS =
            TagKey.create(Registries.ITEM, ModernEngineering.id("biodiesel_crops"));

    private static final List<RefineRecipe> REFINERY = new CopyOnWriteArrayList<>();
    private static final List<CrushRecipe> CRUSHER = new CopyOnWriteArrayList<>();
    private static final List<MixRecipe> MIXER = new CopyOnWriteArrayList<>();
    private static final List<SmeltRecipe> SMELTER = new CopyOnWriteArrayList<>();
    private static final List<CentrifugeRecipe> CENTRIFUGE = new CopyOnWriteArrayList<>();
    private static volatile IntSupplier centrifugeBaseCycleTicks = () -> 36_000; // 30 min default weapons-grade cycle
    private static volatile BooleanSupplier centrifugePowerRequired = () -> true;
    private static volatile boolean defaultsRegistered = false;

    private IndustrialRecipes() {
    }

    // --- Public registration API for Modern Engineering & external mods ---

    public static void registerCrusher(Item input, Item output, int count, int ticks) {
        registerCrusher(stack -> stack.is(input), () -> new ItemStack(output, count), ticks);
    }

    public static void registerCrusher(Predicate<ItemStack> matcher, Supplier<ItemStack> outputFactory, int ticks) {
        CRUSHER.add(new CrushRecipe(matcher, outputFactory, Math.max(1, ticks)));
    }

    public static void registerMixer(Item input, int inputCount, int waterCostMb,
                                     Item output, int outCount, int ticks) {
        registerMixer(stack -> stack.is(input), inputCount, waterCostMb, () -> new ItemStack(output, outCount), ticks);
    }

    public static void registerMixer(Predicate<ItemStack> matcher, int inputCount, int waterCostMb,
                                     Supplier<ItemStack> outputFactory, int ticks) {
        MIXER.add(new MixRecipe(matcher, Math.max(1, inputCount), Math.max(0, waterCostMb),
                outputFactory, Math.max(1, ticks)));
    }

    public static void registerSmelter(Item input, Item output, int count, int ticks) {
        registerSmelter(stack -> stack.is(input), () -> new ItemStack(output, count), ticks);
    }

    public static void registerSmelter(Predicate<ItemStack> matcher, Supplier<ItemStack> outputFactory, int ticks) {
        SMELTER.add(new SmeltRecipe(matcher, outputFactory, Math.max(1, ticks)));
    }

    public static void registerRefinery(Predicate<ItemStack> matcher, int inputCount, int litres, int ticks) {
        REFINERY.add(new RefineRecipe(matcher, Math.max(1, inputCount), Math.max(1, litres), Math.max(1, ticks)));
    }

    public static void registerCentrifuge(Item input, int inputCount,
                                          Item primaryOut, int primaryCount,
                                          Item byproductOut, int byproductCount,
                                          IntSupplier durationTicksSupplier,
                                          float radiationUSvH, String passLabel) {
        CENTRIFUGE.add(new CentrifugeRecipe(
                stack -> stack.is(input),
                Math.max(1, inputCount),
                () -> new ItemStack(primaryOut, primaryCount),
                () -> new ItemStack(byproductOut, byproductCount),
                durationTicksSupplier,
                radiationUSvH,
                passLabel
        ));
    }

    public static void setCentrifugeBaseCycleTicksSupplier(IntSupplier supplier) {
        if (supplier != null) {
            centrifugeBaseCycleTicks = supplier;
        }
    }

    public static int centrifugeBaseCycleTicks() {
        return Math.max(10, centrifugeBaseCycleTicks.getAsInt());
    }

    public static void setCentrifugePowerRequiredSupplier(BooleanSupplier supplier) {
        if (supplier != null) {
            centrifugePowerRequired = supplier;
        }
    }

    public static boolean isCentrifugePowerRequired() {
        return centrifugePowerRequired.getAsBoolean();
    }

    @Nullable
    public static CentrifugeRecipe matchCentrifuge(ItemStack input) {
        if (input.isEmpty()) {
            return null;
        }
        ensureDefaults();
        for (CentrifugeRecipe r : CENTRIFUGE) {
            if (r.matcher().test(input)) {
                return r;
            }
        }
        return null;
    }

    // --- Lookup ---

    @Nullable
    public static RefineRecipe matchRefinery(ItemStack input) {
        if (input.isEmpty()) {
            return null;
        }
        ensureDefaults();
        for (RefineRecipe r : REFINERY) {
            if (r.matcher().test(input)) {
                return r;
            }
        }
        return null;
    }

    @Nullable
    public static CrushRecipe matchCrusher(ItemStack input) {
        if (input.isEmpty()) {
            return null;
        }
        ensureDefaults();
        for (CrushRecipe r : CRUSHER) {
            if (r.matcher().test(input)) {
                return r;
            }
        }
        return null;
    }

    @Nullable
    public static MixRecipe matchMixer(ItemStack input) {
        if (input.isEmpty()) {
            return null;
        }
        ensureDefaults();
        for (MixRecipe r : MIXER) {
            if (r.matcher().test(input)) {
                return r;
            }
        }
        return null;
    }

    /**
     * Checks whether {@code input} is accepted by the Induction Smelter (either a registered custom
     * industrial recipe or any vanilla/modded {@link RecipeType#SMELTING} recipe).
     */
    public static boolean canSmelt(ItemStack input, @Nullable Level level) {
        if (input.isEmpty()) {
            return false;
        }
        ensureDefaults();
        for (SmeltRecipe r : SMELTER) {
            if (r.matcher().test(input)) {
                return true;
            }
        }
        if (level == null) {
            return false;
        }
        if (level instanceof ServerLevel server) {
            return server.recipeAccess()
                    .getRecipeFor(RecipeType.SMELTING, new SingleRecipeInput(input), server)
                    .isPresent();
        }
        return level.recipeAccess().propertySet(RecipePropertySet.FURNACE_INPUT).test(input);
    }

    /**
     * Resolves an Induction Smelter recipe on the server: custom industrial recipes take priority,
     * falling back automatically to any Minecraft {@link RecipeType#SMELTING} recipe at 3× electric
     * speed (60 ticks for standard 200-tick furnace recipes).
     */
    @Nullable
    public static SmeltRecipe matchSmelter(ItemStack input, ServerLevel level) {
        if (input.isEmpty()) {
            return null;
        }
        ensureDefaults();
        for (SmeltRecipe r : SMELTER) {
            if (r.matcher().test(input)) {
                return r;
            }
        }
        SingleRecipeInput recipeInput = new SingleRecipeInput(input);
        Optional<RecipeHolder<SmeltingRecipe>> vanilla =
                level.recipeAccess().getRecipeFor(RecipeType.SMELTING, recipeInput, level);
        if (vanilla.isPresent()) {
            SmeltingRecipe recipe = vanilla.get().value();
            ItemStack result = recipe.assemble(recipeInput);
            if (!result.isEmpty()) {
                int electricTicks = Math.max(40, Math.round(recipe.cookingTime() * 0.30f));
                return new SmeltRecipe(s -> true, () -> result, electricTicks);
            }
        }
        return null;
    }

    // --- Built-in Modern Engineering vanilla-role recipes ---

    public static void registerDefaults() {
        ensureDefaults();
    }

    private static void ensureDefaults() {
        if (defaultsRegistered) {
            return;
        }
        synchronized (IndustrialRecipes.class) {
            if (defaultsRegistered) {
                return;
            }
            defaultsRegistered = true;

            // === ORE CRUSHER: vanilla ore doubling & bulk material milling ===
            registerCrusher(Items.IRON_ORE, Items.RAW_IRON, 2, 80);
            registerCrusher(Items.DEEPSLATE_IRON_ORE, Items.RAW_IRON, 2, 80);
            registerCrusher(Items.GOLD_ORE, Items.RAW_GOLD, 2, 80);
            registerCrusher(Items.DEEPSLATE_GOLD_ORE, Items.RAW_GOLD, 2, 80);
            registerCrusher(Items.COPPER_ORE, Items.RAW_COPPER, 6, 80);
            registerCrusher(Items.DEEPSLATE_COPPER_ORE, Items.RAW_COPPER, 6, 80);

            registerCrusher(Items.STONE, Items.COBBLESTONE, 1, 40);
            registerCrusher(Items.COBBLESTONE, Items.GRAVEL, 1, 50);
            registerCrusher(Items.GRAVEL, Items.SAND, 1, 50);
            registerCrusher(Items.SANDSTONE, Items.SAND, 4, 50);
            registerCrusher(Items.RED_SANDSTONE, Items.RED_SAND, 4, 50);
            registerCrusher(Items.QUARTZ_BLOCK, Items.QUARTZ, 4, 50);
            registerCrusher(Items.GLOWSTONE, Items.GLOWSTONE_DUST, 4, 40);
            registerCrusher(Items.CLAY, Items.CLAY_BALL, 4, 40);
            registerCrusher(Items.BONE, Items.BONE_MEAL, 5, 40);
            registerCrusher(Items.BLAZE_ROD, Items.BLAZE_POWDER, 4, 50);
            registerCrusher(Items.SUGAR_CANE, Items.SUGAR, 2, 40);

            // === CHEMICAL MIXER / WASHER: concrete hardening, mud/clay/flint washing & hydration ===
            ColorCollection.zipApply(Items.CONCRETE_POWDER, Items.CONCRETE, IndustrialRecipes::registerConcrete);

            registerMixer(Items.DIRT, 1, 100, Items.MUD, 1, 30);
            registerMixer(Items.GRAVEL, 1, 100, Items.FLINT, 1, 50);
            registerMixer(Items.SAND, 1, 100, Items.CLAY_BALL, 1, 50);
            registerMixer(Items.SPONGE, 1, 250, Items.WET_SPONGE, 1, 30);

            // === FUEL REFINERY: diesel from coal, or biodiesel from crops ===
            registerRefinery(stack -> stack.is(ItemTags.COALS), 1, Diesel.LITRES_PER_COAL, Diesel.BATCH_TICKS);
            registerRefinery(stack -> stack.is(Items.COAL_BLOCK), 1, 9 * Diesel.LITRES_PER_COAL, 9 * Diesel.BATCH_TICKS);
            registerRefinery(stack -> stack.is(BIODIESEL_CROPS), Diesel.CROPS_PER_LITRE, 1, Diesel.BATCH_TICKS);

            // === INDUCTION SMELTER: fast explicit metallic ore recipes + automatic vanilla RecipeType.SMELTING fallback ===
            registerSmelter(Items.RAW_IRON, Items.IRON_INGOT, 1, 60);
            registerSmelter(Items.RAW_COPPER, Items.COPPER_INGOT, 1, 60);
            registerSmelter(Items.RAW_GOLD, Items.GOLD_INGOT, 1, 60);
        }
    }

    private static void registerConcrete(Item powder, Item concrete) {
        registerMixer(powder, 1, 100, concrete, 1, 30);
    }
}
