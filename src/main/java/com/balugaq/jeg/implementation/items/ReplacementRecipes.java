package com.balugaq.jeg.implementation.items;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Enumerate card recipes in companion-ID order without hashing item components. */
final class ReplacementRecipes {
    private ReplacementRecipes() {}

    static <T> List<T[]> variants(T[] original, Function<T, List<T>> alternatives) {
        List<T[]> recipes = new ArrayList<>();
        recipes.add(original);
        for (T target : original) {
            if (target == null) continue;
            List<T> cards = alternatives.apply(target);
            if (cards == null || cards.isEmpty()) continue;

            // A replacement applies to all equal original slots. Compare against the
            // original even if an earlier card happens to equal the next target.
            int[] slots = new int[original.length];
            int count = 0;
            for (int slot = 0; slot < original.length; slot++) {
                if (target.equals(original[slot])) slots[count++] = slot;
            }

            int previousSize = recipes.size();
            for (int i = 0; i < previousSize; i++) {
                for (T card : cards) {
                    T[] variant = recipes.get(i).clone();
                    for (int j = 0; j < count; j++) variant[slots[j]] = card;
                    recipes.add(variant);
                }
            }
            // Preserve the historical per-ingredient cutoff and duplicate variants.
            if (recipes.size() > 128) break;
        }
        recipes.removeFirst();
        return recipes;
    }
}
