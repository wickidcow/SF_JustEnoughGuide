package com.balugaq.jeg.implementation.items;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;
import java.util.function.Function;

/** Enumerate card recipes in companion-ID order without hashing item components. */
final class ReplacementRecipes {
    private static final int MAX_COMPANIONS = 128;

    private ReplacementRecipes() {}

    // Search monotonically within this source recipe. Registration can fill another
    // ID or reject an item, so consult the live registry before and after each attempt.
    static <I, R> int register(I source, String sourceId, List<R> recipes, Function<String, I> lookup,
                              BiFunction<String, R, I> create, Map<I, Set<I>> index) {
        String prefix = "JEG_" + sourceId + "_";
        int next = 0;
        int added = 0;
        for (R recipe : recipes) {
            if (next == MAX_COMPANIONS) break;
            String id = prefix + next;
            while (lookup.apply(id) != null) {
                if (++next == MAX_COMPANIONS) return added;
                id = prefix + next;
            }

            I companion = create.apply(id, recipe);
            if (companion == null || lookup.apply(id) != companion) continue;
            next++;
            added++;
            // Source commands cover all its companions. Selecting one companion
            // directly must not enable or disable its siblings.
            index.computeIfAbsent(source, key -> new LinkedHashSet<>()).add(companion);
            index.computeIfAbsent(companion, key -> new LinkedHashSet<>()).add(companion);
        }
        return added;
    }

    static <T> List<T[]> variants(T[] original, Function<T, List<T>> alternatives) {
        List<T[]> recipes = new ArrayList<>();
        recipes.add(original);
        int[] slots = new int[original.length];
        for (T target : original) {
            if (target == null) continue;
            List<T> cards = alternatives.apply(target);
            if (cards == null || cards.isEmpty()) continue;

            // A replacement applies to all equal original slots. Compare against the
            // original even if an earlier card happens to equal the next target.
            int count = 0;
            for (int slot = 0; slot < original.length; slot++) {
                T ingredient = original[slot];
                if (target == ingredient || (ingredient != null && target.equals(ingredient))) slots[count++] = slot;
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
            if (recipes.size() > MAX_COMPANIONS) break;
        }
        recipes.removeFirst();
        return recipes;
    }
}
