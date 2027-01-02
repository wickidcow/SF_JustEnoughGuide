package com.balugaq.jeg.implementation.items;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ReplacementRecipesTest {
    private record Ingredient(int id, int amount, long stock) {
        @Override public int hashCode() { throw new AssertionError("Unexpected item hash"); }
    }

    private static void checkRegistration() {
        Map<String, String> registry = new HashMap<>();
        Map<String, Set<String>> index = new HashMap<>();
        registry.put("JEG_A_1", "unrelated");
        int[] lookups = {0};
        List<String> attempts = new ArrayList<>();
        var variants = java.util.stream.IntStream.range(0, 250).boxed().toList();
        int count = ReplacementRecipes.register("source", "A", variants, id -> {
            lookups[0]++;
            return registry.get(id);
        }, (id, variant) -> {
            attempts.add(id);
            if (variant == 0) return "rejected";
            if (variant == 1) registry.put("JEG_A_3", "other addon");
            String registered = "card" + variant;
            if (registry.putIfAbsent(id, registered) != null) throw new AssertionError("ID reused");
            return registered;
        }, index);
        if (count != 126 || attempts.size() != 127 || lookups[0] > 256) throw new AssertionError("Unbounded lookup");
        if (!attempts.subList(0, 4).equals(List.of("JEG_A_0", "JEG_A_0", "JEG_A_2", "JEG_A_4"))
            || !attempts.getLast().equals("JEG_A_127")) throw new AssertionError("Companion ID drift");
        if (index.size() != 127 || index.get("source").size() != 126 || index.containsKey("rejected")) {
            throw new AssertionError("Wrong companion group");
        }
        int variant = 1;
        for (String card : index.get("source")) {
            if (!card.equals("card" + variant++) || !index.get(card).equals(Set.of(card))) {
                throw new AssertionError("Missing or cross-linked companion");
            }
        }
        int extra = ReplacementRecipes.register("source", "A", variants, registry::get, (id, x) -> {
            throw new AssertionError("No free ID");
        }, index);
        if (extra != 0 || index.get("source").size() != count) throw new AssertionError("Changed occupied registry");
    }

    private static void checkRepeatedSlots() {
        Ingredient water = new Ingredient(1, 1, 0);
        Ingredient lava = new Ingredient(2, 1, 0);
        Ingredient waterCard = new Ingredient(3, 1, 0);
        Ingredient lavaCard = new Ingredient(4, 1, 0);
        Ingredient[] grid = {water, null, water, lava};
        var variants = ReplacementRecipes.variants(grid, item -> List.of(item == water ? waterCard : lavaCard));
        if (variants.size() != 7) throw new AssertionError("Repeated slots changed the companion IDs");
        for (int i = 0; i < variants.size(); i++) {
            var variant = variants.get(i);
            Ingredient first = i == 3 ? water : waterCard;
            if (variant[0] != first || variant[1] != null || variant[2] != first || variant[3] != (i < 3 ? lava : lavaCard)) {
                throw new AssertionError("Replacement slots leaked across ingredients at " + i);
            }
        }
        if (grid[0] != water || grid[2] != water || grid[3] != lava) throw new AssertionError("Modified original");
    }

    public static void main(String[] args) {
        checkRegistration();
        checkRepeatedSlots();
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
