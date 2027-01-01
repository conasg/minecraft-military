package com.conasg.modernwarfare.mc.gametest;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import static com.conasg.modernwarfare.mc.gametest.GameTestFixtures.assertFail;

/** What can be crafted, in the game as it runs: with its own recipes, tags and those of all four mods. */
public final class RecipeGameTests {

    private static final Set<String> OURS = Set.of("acoustics", "overpressure", "modern_engineering", "modern_warfare");

    /** Lays out each of our recipes. Nothing else may come of it, or one of the two could not be made. */
    public void everyRecipeMakesOneThing(GameTestHelper helper) {
        List<RecipeHolder<?>> all = List.copyOf(helper.getLevel().getServer().getRecipeManager().getRecipes());
        Set<String> clashes = new TreeSet<>();
        int laid = 0;
        for (RecipeHolder<?> holder : all) {
            if (!(holder.value() instanceof CraftingRecipe recipe) || !OURS.contains(holder.id().identifier().getNamespace())) {
                continue;
            }
            CraftingInput input = layOut(recipe);
            if (!recipe.matches(input, helper.getLevel())) {
                throw assertFail(holder.id().identifier() + " does not match its own ingredients");
            }
            laid++;
            for (RecipeHolder<?> other : all) {
                if (other != holder && other.value() instanceof CraftingRecipe rival && rival.matches(input, helper.getLevel())) {
                    clashes.add(holder.id().identifier() + " = " + other.id().identifier());
                }
            }
        }
        if (laid < 200 || !clashes.isEmpty()) {
            throw assertFail("of " + laid + " recipes these are alike: " + clashes);
        }
        helper.succeed();
    }

    private static CraftingInput layOut(CraftingRecipe recipe) {
        if (recipe instanceof ShapedRecipe shaped) {
            return CraftingInput.of(shaped.getWidth(), shaped.getHeight(), shaped.getIngredients().stream().map(RecipeGameTests::first).toList());
        }
        List<ItemStack> items = recipe.placementInfo().ingredients().stream().map(i -> first(Optional.of(i))).toList();
        return CraftingInput.of(items.size(), 1, items);
    }

    private static ItemStack first(Optional<Ingredient> ingredient) {
        return ingredient.flatMap(i -> i.items().findFirst()).map(item -> new ItemStack(item.value())).orElse(ItemStack.EMPTY);
    }
}
