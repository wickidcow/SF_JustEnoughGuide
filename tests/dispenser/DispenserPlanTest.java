package com.balugaq.jeg.api.recipe_complete.source;

import org.bukkit.inventory.ItemStack;
import java.util.Arrays;
import java.util.function.BiPredicate;

import static org.bukkit.inventory.ItemStack.Type.*;

public final class DispenserPlanTest {
    private static final ItemStack stone = new ItemStack(STONE, 1, "");
    private static final ItemStack pick = new ItemStack(PICKAXE, 1, "");
    private static final ItemStack tool = new ItemStack(PICKAXE, 1, "approved");
    private static final ItemStack lava = new ItemStack(LAVA, 1, "");
    private static final ItemStack water = new ItemStack(WATER, 1, "");
    private static final ItemStack[] recipe = {stone, stone, stone, lava, pick, water, stone, stone, stone};
    private static final BiPredicate<ItemStack, ItemStack> override =
        (actual, expected) -> tool.equals(actual) && pick.equals(expected);

    public static void main(String[] args) {
        ItemStack[] bag = {stone.asQuantity(4), tool, lava, stone.asQuantity(2), water, tool};
        ItemStack[] grid = new ItemStack[9];
        ItemStack[] before = bag.clone();
        var fill = DispenserPlan.maximum(bag, grid, recipe, 64, override);
        check(fill.moved() == 9 && fill.grid()[4].equals(tool), "preserve the actual tool");
        check(Arrays.equals(fill.supply(), new ItemStack[]{null, null, null, null, null, tool}), "charge once");
        check(Arrays.equals(before, bag) && Arrays.equals(grid, new ItemStack[9]), "detached plan");
        check(DispenserPlan.maximum(bag, grid, recipe, 1, (a, e) -> false) == null, "missing approval");

        bag[5] = pick;
        var exact = DispenserPlan.maximum(bag, grid, recipe, 1, override);
        check(exact.supply()[1].equals(tool) && exact.grid()[4].equals(pick), "prefer a plain pickaxe");
        bag[5] = null;
        bag[3] = stone;
        check(DispenserPlan.maximum(bag, grid, recipe, 1, override) == null, "five is not six");
        grid[0] = water;
        check(DispenserPlan.maximum(bag, grid, recipe, 1, override) == null, "blocked slot");
        grid[0] = stone;
        grid[4] = tool;
        var partial = DispenserPlan.maximum(bag, grid, recipe, 1, override);
        check(partial.moved() == 7 && partial.supply()[1].equals(tool), "fill only missing inputs");

        ItemStack[] sparse = {stone.asQuantity(2), null, stone};
        var bulk = DispenserPlan.maximum(new ItemStack[]{stone.asQuantity(20)}, new ItemStack[3], sparse, 64, override);
        check(bulk.moved() == 18 && bulk.supply()[0].getAmount() == 2, "whole sets and repeated costs");
        check(DispenserPlan.maximum(bag, new ItemStack[]{null, water, null}, sparse, 1, override) == null,
            "unused cell must remain empty");
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
