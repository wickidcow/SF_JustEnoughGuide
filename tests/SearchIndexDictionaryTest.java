package com.balugaq.jeg.api;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

public final class SearchIndexDictionaryTest {
    private static int checks;
    private static void check(boolean condition, String reason) {
        checks++;
        if (!condition) throw new AssertionError(reason);
    }

    private static Map<Character, Set<String>> seed() {
        Map<Character, Set<String>> map = new HashMap<>();
        map.put('a', new HashSet<>(Set.of("first")));
        map.put('b', new HashSet<>(Set.of("second")));
        map.put('c', new HashSet<>(Set.of("third")));
        map.put('d', new HashSet<>());
        return map;
    }

    private static void original(Map<Character, Set<String>> cache, String entry) {
        Set<String> all = new HashSet<>();
        List<Character> found = new ArrayList<>();
        for (char c : entry.toCharArray()) {
            Set<String> set = cache.get(c);
            if (set != null && !set.isEmpty()) {
                found.add(c);
                all.addAll(set);
            }
        }
        for (char c : found) cache.put(c, all);
    }

    private static void parity(Map<Character, Set<String>> expected, Map<Character, Set<String>> actual) {
        check(expected.equals(actual), "exact contents and keys");
        for (char a : expected.keySet()) for (char b : expected.keySet()) {
            check((expected.get(a) == expected.get(b)) == (actual.get(a) == actual.get(b)), "legacy shared-set alias relation");
        }
    }

    public static void main(String[] args) {
        List<String> entries = new ArrayList<>(List.of("ab", "bc", "a", "ad", "zz", "", "aa", "ca"));
        while (entries.size() < 6949) entries.add(entries.size() % 3 == 0 ? "abc" : "xy");
        Map<Character, Set<String>> expected = seed();
        for (String entry : entries) original(expected, entry);
        Map<Character, Set<String>> keyword = seed(), display = seed();
        int cursor = 0, slices = 0;
        while (cursor < entries.size()) {
            int next = SearchIndexDictionary.advance(keyword, display, entries, cursor, 0, () -> 0, () -> true);
            check(next > cursor && next - cursor <= SearchIndexDictionary.MAX_ENTRIES, "bounded forward progress");
            cursor = next;
            slices++;
        }
        check(slices == 14, "6949 entries require only 14 count-limited slices");
        parity(expected, keyword);
        parity(expected, display);
        check(!keyword.containsKey('z') && keyword.get('d').isEmpty(), "absent or empty keys never gain matches");

        AtomicLong clock = new AtomicLong();
        keyword = seed(); display = seed();
        int next = SearchIndexDictionary.advance(keyword, display, entries, 0, 0,
            () -> clock.addAndGet(1_000_000), () -> true);
        check(next == 3, "wall-time budget stops detached work after three operations");
        AtomicInteger permits = new AtomicInteger(2);
        int resumed = SearchIndexDictionary.advance(keyword, display, entries, next, 0, () -> 0,
            () -> permits.getAndDecrement() > 0);
        check(resumed == 5, "retirement stops before another entry");
        check(SearchIndexDictionary.advance(keyword, display, entries, resumed, 0, () -> 0, () -> false) == resumed,
            "retired generation does not advance");
        while (resumed < entries.size()) {
            resumed = SearchIndexDictionary.advance(keyword, display, entries, resumed, 0, () -> 0, () -> true);
        }
        parity(expected, keyword);
        parity(expected, display);
        check(SearchIndexDictionary.advance(keyword, display, entries, entries.size(), 0, () -> 0, () -> true) == entries.size(),
            "completed work is idempotent");
        System.out.println("SearchIndexDictionaryTest PASS " + checks + " assertions");
    }
}
