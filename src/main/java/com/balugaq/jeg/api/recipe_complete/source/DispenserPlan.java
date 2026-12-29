/*
 * Copyright (c) 2024-2026 balugaq
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, version 3.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 */

package com.balugaq.jeg.api.recipe_complete.source;

import org.bukkit.inventory.ItemStack;

import java.util.function.BiPredicate;

/** Work on detached stacks. Each grid position reserves from the remaining supply. */
record DispenserPlan(ItemStack[] supply, ItemStack[] grid, int moved) {
    static DispenserPlan maximum(ItemStack[] supply, ItemStack[] grid, ItemStack[] recipe, int requested,
                                 BiPredicate<ItemStack, ItemStack> alternative) {
        DispenserPlan best = null;
        int low = 1;
        int high = Math.min(requested, 64);
        while (low <= high) {
            int sets = (low + high) / 2;
            var attempt = plan(supply.clone(), grid.clone(), recipe, sets, alternative);
            if (attempt == null) {
                high = sets - 1;
            } else {
                best = attempt;
                low = sets + 1;
            }
        }
        return best;
    }

    private static DispenserPlan plan(ItemStack[] supply, ItemStack[] grid, ItemStack[] recipe, int sets,
                                      BiPredicate<ItemStack, ItemStack> alternative) {
        int moved = 0;
        for (int i = 0; i < recipe.length; i++) {
            ItemStack expected = recipe[i];
            ItemStack current = grid[i];
            if (expected == null) {
                if (current != null) return null;
                continue;
            }
            if (expected.getAmount() < 1 || expected.getAmount() > expected.getMaxStackSize() / sets) return null;
            int required = expected.getAmount() * sets;
            if (current != null) {
                if (current.getAmount() > current.getMaxStackSize()
                    || (!current.isSimilar(expected) && !alternative.test(current, expected))) return null;
                required -= current.getAmount();
            }
            // Prefer the exact ingredient. Only the recipe comparison can admit an alternative.
            for (int pass = 0; pass < 2 && required > 0; pass++) {
                for (int j = 0; j < supply.length && required > 0; j++) {
                    ItemStack source = supply[j];
                    if (source == null || source.getType() != expected.getType()) continue;
                    if (pass == 0 ? !source.isSimilar(expected) : !alternative.test(source, expected)) continue;
                    if (current != null && !source.isSimilar(current)) continue;
                    int take = Math.min(required, source.getAmount());
                    int total = take + (current == null ? 0 : current.getAmount());
                    if (total > source.getMaxStackSize()) return null;
                    current = source.asQuantity(total);
                    grid[i] = current;
                    supply[j] = take == source.getAmount() ? null : source.asQuantity(source.getAmount() - take);
                    required -= take;
                    moved += take;
                }
            }
            if (required > 0) return null;
        }
        return new DispenserPlan(supply, grid, moved);
    }
}
