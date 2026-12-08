package com.balugaq.jeg.api;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Bounded owner-thread work on detached, generation-local character indexes. */
final class SearchIndexDictionary {
    static final int MAX_ENTRIES = 512;
    static final long BUDGET_NANOS = 3_000_000L;

    private SearchIndexDictionary() {}

    static <T> int advance(Map<Character, Set<T>> keyword, Map<Character, Set<T>> display,
                           List<String> entries, int startIndex, long startNanos,
                           LongSupplier nanoTime, BooleanSupplier active) {
        int cursor = startIndex;
        while (cursor < entries.size() && cursor - startIndex < MAX_ENTRIES && active.getAsBoolean()) {
            if (cursor != startIndex && nanoTime.getAsLong() - startNanos >= BUDGET_NANOS) break;
            String entry = entries.get(cursor);
            share(keyword, entry);
            share(display, entry);
            cursor++;
        }
        return cursor;
    }

    // Retain order, found-key-only behavior and shared set references of the original algorithm.
    private static <T> void share(Map<Character, Set<T>> cache, String entry) {
        Set<T> allItems = new HashSet<>();
        List<Character> foundChars = new ArrayList<>();
        for (char c : entry.toCharArray()) {
            Set<T> set = cache.get(c);
            if (set != null && !set.isEmpty()) {
                foundChars.add(c);
                allItems.addAll(set);
            }
        }
        if (foundChars.isEmpty()) return;
        for (char c : foundChars) cache.put(c, allItems);
    }
}
