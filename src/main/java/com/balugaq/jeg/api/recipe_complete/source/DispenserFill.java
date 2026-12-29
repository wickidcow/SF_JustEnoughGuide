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

import com.balugaq.jeg.api.recipe_complete.RecipeCompleteSession;
import com.balugaq.jeg.utils.RecipeCompletionUtils;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.recipes.RecipeType;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.protection.Interaction;
import io.github.thebusybiscuit.slimefun4.utils.SlimefunUtils;
import org.bukkit.Bukkit;
import org.bukkit.block.Dispenser;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.Arrays;
import java.util.Objects;

/** A physical dispenser has no BlockMenu. Move real stacks from the player, never provider counts. */
public final class DispenserFill {
    private static final MethodHandle CRAFTING_OVERRIDE = findOverride();
    private static final int[] GRID = {0, 1, 2, 3, 4, 5, 6, 7, 8};

    private DispenserFill() {}

    static boolean accessible(RecipeCompleteSession session) {
        var player = session.getPlayer();
        var block = session.getBlock();
        if (block == null || !player.isOnline() || !Bukkit.isOwnedByCurrentRegion(player)
            || !Bukkit.isOwnedByCurrentRegion(block.getLocation()) || player.getWorld() != block.getWorld()
            || player.getLocation().distanceSquared(block.getLocation().add(0.5, 0.5, 0.5)) > 64
            || !block.getWorld().isChunkLoaded(block.getX() >> 4, block.getZ() >> 4)) return false;
        return Slimefun.getProtectionManager().hasPermission(player, block.getLocation(), Interaction.INTERACT_BLOCK)
            && block.getState(false) instanceof Dispenser dispenser
            && dispenser.getInventory().equals(session.getInventory());
    }

    public static boolean complete(RecipeCompleteSession session) {
        var event = session.getEvent();
        var player = session.getPlayer();
        if (event == null || event.getPlayer() != player || event.getClickedItem() == null
            || session.isExpired() || !accessible(session)) return false;
        event.setCancelled(true);
        var item = SlimefunItem.getByItem(event.getClickedItem());
        var choices = RecipeCompletionUtils.getRecipe(player, item, event.getClickedItem());
        if (session.isUnordered() || !Arrays.equals(session.getIngredientSlots(), GRID)
            || choices == null || choices.size() != GRID.length) return false;

        ItemStack[] recipe = new ItemStack[GRID.length];
        for (int i = 0; i < GRID.length; i++) {
            if (choices.get(i) == null) continue;
            var stacks = RecipeCompletionUtils.toItemStacks(choices.get(i));
            if (stacks.isEmpty()) return false;
            recipe[i] = stacks.getFirst();
        }

        int[] slots = RecipeCompletionUtils.PLAYER_INVENTORY_AVAILABLE_SLOTS;
        var bag = player.getInventory();
        var dispenser = session.getInventory();
        ItemStack[] supply = snapshot(bag, slots);
        ItemStack[] grid = snapshot(dispenser, GRID);
        boolean enhanced = item != null && RecipeType.ENHANCED_CRAFTING_TABLE.equals(item.getRecipeType());
        var plan = DispenserPlan.maximum(supply, grid, recipe, session.getTimes(),
            (actual, expected) -> enhanced && acceptsAlternative(actual, expected));
        if (plan == null) {
            player.sendMessage("[Recipe Completion] Check your inventory and the dispenser layout.");
            return false;
        }

        // Protection and recipe hooks can run plugin code. Recheck both live inventories after them.
        if (!accessible(session) || session.isExpired() || RecipeCompleteSession.getSession(player) != session
            || !Arrays.equals(supply, snapshot(bag, slots)) || !Arrays.equals(grid, snapshot(dispenser, GRID))) {
            return false;
        }
        try {
            apply(bag, slots, supply, plan.supply());
            apply(dispenser, GRID, grid, plan.grid());
        } catch (RuntimeException failure) {
            apply(dispenser, GRID, plan.grid(), grid);
            apply(bag, slots, plan.supply(), supply);
            throw failure;
        }
        session.setPushed(session.getPushed() + plan.moved());
        return true;
    }

    private static ItemStack[] snapshot(Inventory source, int[] slots) {
        ItemStack[] copy = new ItemStack[slots.length];
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = source.getItem(slots[i]);
            if (stack != null && !stack.getType().isAir()) copy[i] = stack.clone();
        }
        return copy;
    }

    private static void apply(Inventory inventory, int[] slots, ItemStack[] before, ItemStack[] after) {
        for (int i = 0; i < slots.length; i++) {
            if (!Objects.equals(before[i], after[i])) inventory.setItem(slots[i], after[i]);
        }
    }

    private static MethodHandle findOverride() {
        try {
            return MethodHandles.publicLookup().findStatic(SlimefunUtils.class, "getCraftingIngredientOverride",
                MethodType.methodType(Boolean.class, ItemStack.class, ItemStack.class, boolean.class));
        } catch (NoSuchMethodException | IllegalAccessException unavailable) {
            return null;
        }
    }

    private static boolean acceptsAlternative(ItemStack actual, ItemStack expected) {
        if (CRAFTING_OVERRIDE == null || actual.getType() != expected.getType()
            || actual.getAmount() != 1 || expected.getMaxStackSize() != 1) return false;
        try {
            return Boolean.TRUE.equals((Boolean) CRAFTING_OVERRIDE.invokeExact(actual, expected, false));
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new IllegalStateException("Cannot check crafting ingredient", failure);
        }
    }
}
