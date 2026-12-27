package com.balugaq.jeg.implementation.items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class ReplacementRecipesTest {
    private record Ingredient(int id, int amount, long stock) {
        @Override public int hashCode() { throw new AssertionError("Unexpected item hash"); }
    }

    public static void main(String[] args) {
        Ingredient bucket = new Ingredient(1, 1, 0);
        Ingredient card = new Ingredient(2, 1, 0);
        Ingredient[] slots = {bucket, new Ingredient(1, 1, 0), new Ingredient(1, 1, 91), new Ingredient(1, 2, 0), null};
        var variants = ReplacementRecipes.variants(slots, x -> x.equals(bucket) ? List.of(card) : null);
        if (variants.size() != 3 || slots[0] != bucket) throw new AssertionError();
        for (Ingredient[] v : variants) {
            if (v[0] != card || v[1] != card || v[2] != slots[2] || v[3] != slots[3] || v[4] != null) {
                throw new AssertionError("Distinct stock, amount or empty slot changed");
            }
        }
        variants.getFirst()[0] = null;
        if (variants.getLast()[0] != card) throw new AssertionError("Shared recipe array");

        // Compare the old map expansion including repeated targets, replacement collisions and the cap.
        for (int size = 0; size <= 10; size++) {
            String[] input = new String[size];
            for (int i = 0; i < size; i++) input[i] = i % 2 == 0 ? "A" : "B";
            List<Map<String, String>> maps = new ArrayList<>();
            maps.add(new HashMap<>());
            for (String target : input) {
                int count = maps.size();
                for (int i = 0; i < count; i++) {
                    for (String cardId : List.of("B", "C")) {
                        Map<String, String> copy = new HashMap<>(maps.get(i));
                        copy.put(target, cardId);
                        maps.add(copy);
                    }
                }
                if (maps.size() > 128) break;
            }
            var actual = ReplacementRecipes.variants(input, x -> List.of("B", "C"));
            if (actual.size() != maps.size() - 1) throw new AssertionError("Variant count");
            for (int i = 0; i < actual.size(); i++) {
                Map<String, String> map = maps.get(i + 1);
                if (!Arrays.equals(actual.get(i), Arrays.stream(input).map(x -> map.getOrDefault(x, x)).toArray())) {
                    throw new AssertionError("Variant order at " + i);
                }
            }
        }
    }
}
