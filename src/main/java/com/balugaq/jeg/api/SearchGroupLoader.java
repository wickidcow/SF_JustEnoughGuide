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

package com.balugaq.jeg.api;

import com.balugaq.jeg.api.groups.SearchGroup;
import com.balugaq.jeg.api.interfaces.DontShowInSearch;
import com.balugaq.jeg.api.objects.Timer;
import com.balugaq.jeg.implementation.JustEnoughGuide;
import com.balugaq.jeg.utils.Debug;
import com.balugaq.jeg.utils.ItemStackUtil;
import com.balugaq.jeg.utils.ReflectionUtil;
import com.balugaq.jeg.utils.SpecialMenuProvider;
import com.github.houbb.pinyin.constant.enums.PinyinStyleEnum;
import com.github.houbb.pinyin.util.PinyinHelper;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.core.attributes.RecipeDisplayItem;
import io.github.thebusybiscuit.slimefun4.core.multiblocks.MultiBlockMachine;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.implementation.SlimefunItems;
import io.github.thebusybiscuit.slimefun4.libraries.dough.collections.RandomizedSet;
import it.unimi.dsi.fastutil.chars.Char2ObjectOpenHashMap;
import me.matl114.logitech.core.CustomSlimefunItem;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.AContainer;
import me.mrCookieSlime.Slimefun.Objects.SlimefunItem.abstractItems.MachineRecipe;
import com.balugaq.jeg.utils.ItemStackHelper;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.Consumer;

import static com.balugaq.jeg.api.groups.SearchGroup.DEFAULT_MAP_SIZE;
import static com.balugaq.jeg.api.groups.SearchGroup.inBanlist;
import static com.balugaq.jeg.api.groups.SearchGroup.inBlacklist;

@SuppressWarnings("deprecation")
public class SearchGroupLoader {
    private static final Char2ObjectOpenHashMap<Set<SlimefunItem>> KEYWORD_CACHE_MAP = new Char2ObjectOpenHashMap<>();
    private static final Char2ObjectOpenHashMap<Set<SlimefunItem>> DISPLAY_RECIPES_CACHE_MAP = new Char2ObjectOpenHashMap<>();
    private static final Map<String, Set<String>> SPECIAL_CACHE_MAP = new HashMap<>();
    private static final Map<String, List<String>> DISPLAY_ITEM_NAMES_CACHE_MAP = new ConcurrentHashMap<>(DEFAULT_MAP_SIZE);
    private static final Map<SlimefunItem, Integer> ENABLED_ITEMS_MAP = new HashMap<>(DEFAULT_MAP_SIZE);
    private static final Set<SlimefunItem> AVAILABLE_ITEMS_SET = new HashSet<>(DEFAULT_MAP_SIZE);

    public static Char2ObjectOpenHashMap<Set<SlimefunItem>> getKeywordCacheMap() {
        return KEYWORD_CACHE_MAP;
    }

    public static Char2ObjectOpenHashMap<Set<SlimefunItem>> getDisplayRecipesCacheMap() {
        return DISPLAY_RECIPES_CACHE_MAP;
    }

    public static Map<String, Set<String>> getSpecialCacheMap() {
        return SPECIAL_CACHE_MAP;
    }

    public static Map<String, List<String>> getDisplayItemNamesCacheMap() {
        return DISPLAY_ITEM_NAMES_CACHE_MAP;
    }

    public static Map<SlimefunItem, Integer> getEnabledItems() {
        return ENABLED_ITEMS_MAP;
    }

    public static Set<SlimefunItem> getAvailableItems() {
        return AVAILABLE_ITEMS_SET;
    }

    private static final SearchIndexLifecycle<IndexSnapshot> LIFECYCLE = new SearchIndexLifecycle<>(
        new IndexSnapshot(Set.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of()));
    private static Map<String, Set<String>> lastGeneratedSpecial = Map.of();

    /** Internally consumed immutable generation; public legacy cache descriptors are retained. */
    public record IndexSnapshot(
        Set<SlimefunItem> available,
        Map<Character, Set<SlimefunItem>> keywords,
        Map<Character, Set<SlimefunItem>> displayRecipes,
        Map<String, List<String>> displayNames,
        Map<String, Set<String>> specialNames,
        Map<SlimefunItem, String> itemNames
    ) {}

    /** The cache command, its completions and ordinary search must see the same generation. */
    public enum CacheSection {
        KEYWORD, DISPLAY_RECIPES;

        public static @Nullable CacheSection parse(String section) {
            return switch (section) {
                case "1", "kw", "keyword" -> KEYWORD;
                case "2", "dr", "display_recipes" -> DISPLAY_RECIPES;
                default -> null;
            };
        }

        public Map<Character, Set<SlimefunItem>> entries() {
            IndexSnapshot current = snapshot();
            return this == KEYWORD ? current.keywords() : current.displayRecipes();
        }

        public boolean clear() {
            synchronized (LIFECYCLE) {
                IndexSnapshot current = snapshot();
                IndexSnapshot cleared = new IndexSnapshot(current.available(),
                    this == KEYWORD ? Map.of() : current.keywords(),
                    this == DISPLAY_RECIPES ? Map.of() : current.displayRecipes(),
                    current.displayNames(), current.specialNames(), current.itemNames());
                if (!LIFECYCLE.replaceSnapshot(current, cleared)) return false;

                // Keep existing references held by integrations valid. Readers of the old
                // immutable snapshot can finish independently of this command.
                if (this == KEYWORD) {
                    KEYWORD_CACHE_MAP.clear();
                    SearchGroup.KEYWORD_CACHE.clear();
                } else {
                    DISPLAY_RECIPES_CACHE_MAP.clear();
                    SearchGroup.DISPLAY_RECIPES_CACHE.clear();
                }
                return true;
            }
        }
    }

    public static void open() {
        LIFECYCLE.open();
    }

    public static void retire() {
        synchronized (LIFECYCLE) {
            LIFECYCLE.retire();
            lastGeneratedSpecial = Map.of();
            ENABLED_ITEMS_MAP.clear();
            AVAILABLE_ITEMS_SET.clear();
            KEYWORD_CACHE_MAP.clear();
            DISPLAY_RECIPES_CACHE_MAP.clear();
            DISPLAY_ITEM_NAMES_CACHE_MAP.clear();
            SPECIAL_CACHE_MAP.clear();
            SearchGroup.ENABLED_ITEMS.clear();
            SearchGroup.AVAILABLE_ITEMS.clear();
            SearchGroup.KEYWORD_CACHE.clear();
            SearchGroup.DISPLAY_RECIPES_CACHE.clear();
            SearchGroup.DISPLAY_ITEM_NAMES_CACHE.clear();
            SearchGroup.SPECIAL_CACHE.clear();
        }
    }

    public static IndexSnapshot snapshot() {
        return LIFECYCLE.snapshot();
    }

    /** Capture runtime-contributed names with the same generation as the main index. */
    public static IndexSnapshot snapshotForDisplaySearch() {
        synchronized (LIFECYCLE) {
            IndexSnapshot current = LIFECYCLE.snapshot();
            return new IndexSnapshot(current.available(), current.keywords(), current.displayRecipes(),
                current.displayNames(), freezeSets(SearchGroup.SPECIAL_CACHE), current.itemNames());
        }
    }

    /** A direct public filter invocation needs only its own output names, not the entire index. */
    public static boolean matchesCurrentDisplayName(String id, String filterValue) {
        List<String> names;
        Set<String> special;
        synchronized (LIFECYCLE) {
            names = LIFECYCLE.snapshot().displayNames().getOrDefault(id, List.of());
            special = Set.copyOf(SearchGroup.SPECIAL_CACHE.getOrDefault(id, Set.of()));
        }
        return matchesNames(names, special, filterValue);
    }

    public static boolean matchesDisplayName(String id, String filterValue, IndexSnapshot current) {
        return matchesNames(current.displayNames().getOrDefault(id, List.of()),
            current.specialNames().getOrDefault(id, Set.of()), filterValue);
    }

    private static boolean matchesNames(List<String> names, Set<String> special, String filterValue) {
        for (String name : names) {
            if (SearchGroup.isSearchFilterApplicable(name, filterValue, false)) return true;
        }
        for (String name : special) {
            if (SearchGroup.isSearchFilterApplicable(name, filterValue, false)) return true;
        }
        return false;
    }

    private static <K, V> Map<K, Set<V>> freezeSets(Map<K, Set<V>> source) {
        Map<K, Set<V>> result = new HashMap<>();
        source.forEach((key, values) -> result.put(key, Set.copyOf(values)));
        return Map.copyOf(result);
    }

    private static boolean providerEnabled(SlimefunItem item) {
        var addon = item.getAddon();
        if (addon == null) return false;
        var plugin = addon.getJavaPlugin();
        return plugin != null && plugin.isEnabled();
    }

    private static boolean live(JustEnoughGuide owner, SearchIndexLifecycle.Token token) {
        return LIFECYCLE.isCurrent(token) && JustEnoughGuide.getInstance() == owner
            && owner.isEnabled() && !owner.getServer().isStopping();
    }

    /** All entry points, including Ryken rebuilds, enqueue work on the platform owner scheduler. */
    public static void load() {
        JustEnoughGuide owner = JustEnoughGuide.getInstance();
        if (owner == null || !owner.isEnabled() || owner.getServer().isStopping()) return;
        SearchIndexLifecycle.Token token = LIFECYCLE.request();
        if (token == null) return;
        JustEnoughGuide.runLater(() -> {
            if (!live(owner, token)) return;
            try {
                new Build(owner, token).step();
            } catch (RuntimeException | LinkageError failure) {
                LIFECYCLE.abandon(token);
                owner.getLogger().log(java.util.logging.Level.SEVERE, "Search index initialization failed", failure);
            }
        }, 3L);
    }

    private static void publish(Build build) {
        // Recheck providers before publishing, outside the lifecycle monitor.
        if (build.getAvailableItems().stream().anyMatch(item -> !providerEnabled(item) || item.isDisabled())) {
            if (live(build.owner, build.token)) load();
            return;
        }

        IndexSnapshot candidate = new IndexSnapshot(Set.copyOf(build.getAvailableItems()),
            freezeSets(build.getKeywordCacheMap()), freezeSets(build.getDisplayRecipesCacheMap()),
            Map.copyOf(build.getDisplayItemNamesCacheMap()), freezeSets(build.getSpecialCacheMap()),
            Map.copyOf(build.itemNames));
        synchronized (LIFECYCLE) {
            if (!LIFECYCLE.isCurrent(build.token)) return;

            // Preserve explicit extra search names added to the legacy public map.
            // Generated names are refreshed, not mistaken for runtime additions.
            Map<String, Set<String>> combined = new HashMap<>();
            candidate.specialNames().forEach((id, names) -> {
                Set<String> values = ConcurrentHashMap.newKeySet();
                values.addAll(names);
                combined.put(id, values);
            });
            SearchGroup.SPECIAL_CACHE.forEach((id, names) -> {
                Set<String> extra = new HashSet<>(names);
                extra.removeAll(lastGeneratedSpecial.getOrDefault(id, Set.of()));
                if (!extra.isEmpty()) combined.computeIfAbsent(id, key -> ConcurrentHashMap.newKeySet()).addAll(extra);
            });

            ENABLED_ITEMS_MAP.clear();
            AVAILABLE_ITEMS_SET.clear();
            KEYWORD_CACHE_MAP.clear();
            DISPLAY_RECIPES_CACHE_MAP.clear();
            DISPLAY_ITEM_NAMES_CACHE_MAP.clear();
            SPECIAL_CACHE_MAP.clear();
            ENABLED_ITEMS_MAP.putAll(build.getEnabledItems());
            AVAILABLE_ITEMS_SET.addAll(build.getAvailableItems());
            KEYWORD_CACHE_MAP.putAll(build.getKeywordCacheMap());
            DISPLAY_RECIPES_CACHE_MAP.putAll(build.getDisplayRecipesCacheMap());
            DISPLAY_ITEM_NAMES_CACHE_MAP.putAll(build.getDisplayItemNamesCacheMap());
            SPECIAL_CACHE_MAP.putAll(combined);

            // Preserve legacy public field identities and mutable values. Maintained search
            // readers use the atomic generation instead of traversing these compatibility mirrors.
            SearchGroup.ENABLED_ITEMS.clear();
            SearchGroup.AVAILABLE_ITEMS.clear();
            SearchGroup.KEYWORD_CACHE.clear();
            SearchGroup.DISPLAY_RECIPES_CACHE.clear();
            SearchGroup.DISPLAY_ITEM_NAMES_CACHE.clear();
            SearchGroup.SPECIAL_CACHE.clear();
            SearchGroup.ENABLED_ITEMS.putAll(ENABLED_ITEMS_MAP);
            SearchGroup.AVAILABLE_ITEMS.addAll(AVAILABLE_ITEMS_SET);
            SearchGroup.KEYWORD_CACHE.putAll(KEYWORD_CACHE_MAP);
            SearchGroup.DISPLAY_RECIPES_CACHE.putAll(DISPLAY_RECIPES_CACHE_MAP);
            SearchGroup.DISPLAY_ITEM_NAMES_CACHE.putAll(DISPLAY_ITEM_NAMES_CACHE_MAP);
            SearchGroup.SPECIAL_CACHE.putAll(SPECIAL_CACHE_MAP);
            lastGeneratedSpecial = candidate.specialNames();
            LIFECYCLE.publish(build.token, candidate);
        }
        build.timer.logs();
        Debug.debug("Search Group initialized. Available items: " + candidate.available().size());
    }

    /** Private generation-local builder. No live addon provider runs on an async worker. */
    private static final class Build {
        private static final int MAX_OPERATIONS = 32;
        private static final long BUDGET_NANOS = SearchIndexDictionary.BUDGET_NANOS;
        private final JustEnoughGuide owner;
        private final SearchIndexLifecycle.Token token;
        private final Timer timer = Timer.start();
        private final List<SlimefunItem> source;
        private final Char2ObjectOpenHashMap<Set<SlimefunItem>> keyword = new Char2ObjectOpenHashMap<>();
        private final Char2ObjectOpenHashMap<Set<SlimefunItem>> display = new Char2ObjectOpenHashMap<>();
        private final Map<String, Set<String>> special = new HashMap<>();
        private final Map<String, List<String>> names = new HashMap<>();
        private final Map<SlimefunItem, String> itemNames = new HashMap<>();
        private final Map<SlimefunItem, Integer> enabled = new HashMap<>();
        private final Set<SlimefunItem> available = new HashSet<>();
        private int sourceIndex;
        private int specialStage;
        private List<SlimefunItem> commonItems;
        private int commonIndex;
        private List<String> sharedChars;
        private int shareIndex;

        private Build(JustEnoughGuide owner, SearchIndexLifecycle.Token token) {
            this.owner = owner;
            this.token = token;
            this.source = new ArrayList<>(Slimefun.getRegistry().getEnabledSlimefunItems());
        }

        private Char2ObjectOpenHashMap<Set<SlimefunItem>> getKeywordCacheMap() { return keyword; }
        private Char2ObjectOpenHashMap<Set<SlimefunItem>> getDisplayRecipesCacheMap() { return display; }
        private Map<String, Set<String>> getSpecialCacheMap() { return special; }
        private Map<String, List<String>> getDisplayItemNamesCacheMap() { return names; }
        private Map<SlimefunItem, Integer> getEnabledItems() { return enabled; }
        private Set<SlimefunItem> getAvailableItems() { return available; }

        private void step() {
            if (!live(owner, token)) return;
            try {
                long start = System.nanoTime();
                if (sharedChars != null) {
                    if (shareIndex == sharedChars.size()) {
                        if (live(owner, token)) publish(this);
                        return;
                    }
                    // No live recipe providers are called by this phase. Retain the
                    // elapsed-time guard without spending a provider-operation slot
                    // on each detached character dictionary entry.
                    shareIndex = SearchIndexDictionary.advance(keyword, display, sharedChars, shareIndex,
                        start, System::nanoTime, () -> live(owner, token));
                } else {
                    for (int count = 0; count < MAX_OPERATIONS && live(owner, token); count++) {
                        if (count != 0 && System.nanoTime() - start >= BUDGET_NANOS) break;
                        if (!advance()) {
                            if (live(owner, token)) {
                                sharedChars = new ArrayList<>(JustEnoughGuide.getConfigManager().getSharedChars());
                            }
                            break;
                        }
                    }
                }
                if (live(owner, token)) JustEnoughGuide.runLater(this::step, 1L);
            } catch (RuntimeException | LinkageError failure) {
                LIFECYCLE.abandon(token);
                owner.getLogger().log(java.util.logging.Level.SEVERE, "Search index rebuild failed", failure);
            }
        }

        // The budget is checked between provider calls. A single foreign callback
        // cannot be preempted, and must be profiled separately on a real server.
        private boolean advance() {
            if (sourceIndex < source.size()) {
                int index = sourceIndex++;
                collect(source.get(index), index);
                return true;
            }
            if (specialStage < 4) {
                switch (specialStage++) {
                    case 0 -> initInfinityExpansionStoneworksFactory();
                    case 1 -> initInfinityExpansionVoidHarvester();
                    case 2 -> initInfinityExpansionMobDataCard();
                    case 3 -> initFluffyMachinesSmartFactory();
                    default -> throw new IllegalStateException("Invalid special cache stage");
                }
                return true;
            }
            if (commonItems == null) commonItems = new ArrayList<>(available);
            if (commonIndex < commonItems.size()) {
                SlimefunItem item = commonItems.get(commonIndex++);
                if (providerEnabled(item) && !item.isDisabled()) initCommon(item);
                else {
                    available.remove(item);
                    enabled.remove(item);
                    special.remove(item.getId());
                }
                return true;
            }
            return false;
        }

        private void collect(SlimefunItem item, int index) {
            if (!providerEnabled(item)) return;
            getEnabledItems().put(item, index);
            if ((item.isHidden() && !Slimefun.getConfigManager().isShowHiddenItemGroupsInSearch())
                || item.getItemGroup().getClass().isAnnotationPresent(DontShowInSearch.class)
                || item.isDisabled()
                || item.getRecipe() == null) {
                return;
            }

            getAvailableItems().add(item);

            String id = item.getId();
            if (getSpecialCacheMap().containsKey(id)) return;

            Set<String> cache = new HashSet<>();

            findAny(item, cache,
                Build::loadInfinityLibMachineBlock,
                Build::loadDynatechAbstractElectricMachine,
                Build::loadInfinityExpansionGrowingMachine,
                Build::loadInfinityExpansionResourceSynthesizer,
                Build::loadInfinityExpansionMaterialGenerator,
                Build::loadInfinityExpansionSingularityConstructor,
                Build::loadRykenCustomTemplateMachine,
                Build::loadRykenCustomMaterialGenerator,
                Build::loadChineseLocalizedCustomMaterialGenerator,
                Build::loadInfinityExpansionStrainerBase,
                Build::loadInfinityExpansionQuarry
            );

            if (!cache.isEmpty()) getSpecialCacheMap().put(id, cache);

        }

        private void initInfinityExpansionStoneworksFactory() {
            // InfinityExpansion StoneworksFactory
            Set<Material> materials = new HashSet<>();
            materials.add(Material.COBBLESTONE);
            materials.add(Material.STONE);
            materials.add(Material.SAND);
            materials.add(Material.STONE_BRICKS);
            materials.add(Material.SMOOTH_STONE);
            materials.add(Material.GLASS);
            materials.add(Material.CRACKED_STONE_BRICKS);
            materials.add(Material.GRAVEL);
            materials.add(Material.GRANITE);
            materials.add(Material.DIORITE);
            materials.add(Material.ANDESITE);
            materials.add(Material.POLISHED_GRANITE);
            materials.add(Material.POLISHED_DIORITE);
            materials.add(Material.POLISHED_ANDESITE);
            materials.add(Material.SANDSTONE);
            Set<String> cache = new HashSet<>();
            for (Material material : materials) {
                String s = ItemStackHelper.getDisplayName(new ItemStack(material));
                checkBan(s, cache::add);
            }
            getSpecialCacheMap().put("STONEWORKS_FACTORY", cache);
        }

        private static void checkBan(String s, Consumer<String> consumer) {
            if (!inBanlist(s)) consumer.accept(s);
        }

        private void initFluffyMachinesSmartFactory() {
            // FluffyMachines SmartFactory
            Set<SlimefunItemStack> ACCEPTED_ITEMS = new HashSet<>(Arrays.asList(
                SlimefunItems.BILLON_INGOT,
                SlimefunItems.SOLDER_INGOT,
                SlimefunItems.NICKEL_INGOT,
                SlimefunItems.COBALT_INGOT,
                SlimefunItems.DURALUMIN_INGOT,
                SlimefunItems.BRONZE_INGOT,
                SlimefunItems.BRASS_INGOT,
                SlimefunItems.ALUMINUM_BRASS_INGOT,
                SlimefunItems.STEEL_INGOT,
                SlimefunItems.DAMASCUS_STEEL_INGOT,
                SlimefunItems.ALUMINUM_BRONZE_INGOT,
                SlimefunItems.CORINTHIAN_BRONZE_INGOT,
                SlimefunItems.GILDED_IRON,
                SlimefunItems.REDSTONE_ALLOY,
                SlimefunItems.HARDENED_METAL_INGOT,
                SlimefunItems.REINFORCED_ALLOY_INGOT,
                SlimefunItems.FERROSILICON,
                SlimefunItems.ELECTRO_MAGNET,
                SlimefunItems.ELECTRIC_MOTOR,
                SlimefunItems.HEATING_COIL,
                SlimefunItems.SYNTHETIC_EMERALD,
                SlimefunItems.GOLD_4K,
                SlimefunItems.GOLD_6K,
                SlimefunItems.GOLD_8K,
                SlimefunItems.GOLD_10K,
                SlimefunItems.GOLD_12K,
                SlimefunItems.GOLD_14K,
                SlimefunItems.GOLD_16K,
                SlimefunItems.GOLD_18K,
                SlimefunItems.GOLD_20K,
                SlimefunItems.GOLD_22K,
                SlimefunItems.GOLD_24K
            ));
            Set<String> items = new HashSet<>();
            for (SlimefunItemStack slimefunItemStack : ACCEPTED_ITEMS) {
                SlimefunItem slimefunItem = slimefunItemStack.getItem();
                if (slimefunItem != null) {
                    String s = slimefunItem.getItemName();
                    checkBan(s, items::add);
                }
            }
            getSpecialCacheMap().put("SMART_FACTORY", items);
        }

        private void initInfinityExpansionMobDataCard() {
            // InfinityExpansion MobDataCard
            try {
                Class<?> MobDataCardClass = Class.forName("io.github.mooy1.infinityexpansion.items.mobdata.MobDataCard");
                @SuppressWarnings("unchecked")
                Map<String, Object> cards = (Map<String, Object>) ReflectionUtil.getStaticValue(MobDataCardClass, "CARDS");
                if (cards == null) {
                    return;
                }
                cards.values().forEach(card -> {
                    if (!(card instanceof SlimefunItem item) || !providerEnabled(item)) return;
                    @SuppressWarnings("unchecked")
                    RandomizedSet<ItemStack> drops =
                        (RandomizedSet<ItemStack>) ReflectionUtil.getValue(card, "drops");
                    if (drops == null) {
                        return;
                    }
                    Set<String> cache2 = new HashSet<>();
                    for (ItemStack itemStack :
                        drops.toMap().keySet()) {
                        String s = ItemStackHelper.getDisplayName(itemStack);
                        if (!inBanlist(s)) {
                            cache2.add(s);
                        }
                    }
                    getSpecialCacheMap().put(((SlimefunItem) card).getId(), cache2);
                });
            } catch (Exception ignored) {
            }
        }

        private static void addToCache(Set<String> cache, String s) {
            if (!inBanlist(s)) cache.add(s);
        }

        private void addToCache(Map<Character, Set<SlimefunItem>> cache, String s, SlimefunItem slimefunItem) {
            for (char d : s.toCharArray()) {
                addToCache(cache, Character.toLowerCase(d), slimefunItem);
            }
        }

        private void addToCache(Map<Character, Set<SlimefunItem>> cache, char d, SlimefunItem slimefunItem) {
            cache.computeIfAbsent(d, k -> new HashSet<>());
            Set<SlimefunItem> set = cache.get(d);
            if (!inBanlist(slimefunItem)) {
                if (cache == getKeywordCacheMap() || cache == getDisplayRecipesCacheMap() && !inBlacklist(slimefunItem)) {
                    set.add(slimefunItem);
                }
            }
        }

        private void initInfinityExpansionVoidHarvester() {
            // InfinityExpansion VoidHarvester
            SlimefunItem item2 = SlimefunItem.getById("VOID_BIT");
            if (item2 == null) return;
            Set<String> cache2 = new HashSet<>();
            checkBan(item2.getItemName(), s -> {
                cache2.add(s);
                getSpecialCacheMap().put("VOID_HARVESTER", cache2);
                getSpecialCacheMap().put("INFINITY_VOID_HARVESTER", cache2);
            });
        }

        private static boolean loadDynatechAbstractElectricMachine(SlimefunItem item, Set<String> cache) {
            if (!ItemStackUtil.isInstanceSimple(item, "AbstractElectricMachine")) return false;
            if (!(ReflectionUtil.getValue(item, "recipes") instanceof List<?> recipes)) return false;
            // DynaTech - AbstractElectricMachine
            // recipes -> List<MachineRecipe>
            for (var recipe : recipes) {
                if (recipe instanceof MachineRecipe machineRecipe) {
                    for (ItemStack input : machineRecipe.getInput()) {
                        String s = ItemStackHelper.getDisplayName(input);
                        if (!inBanlist(s)) {
                            cache.add(s);
                        }
                    }
                    for (ItemStack output : machineRecipe.getOutput()) {
                        String s = ItemStackHelper.getDisplayName(output);
                        addToCache(cache, s);
                    }
                }
            }
            return true;
        }

        private static boolean loadInfinityLibMachineBlock(SlimefunItem item, Set<String> cache) {
            if (!ItemStackUtil.isInstanceSimple(item, "MachineBlock")) return false;
            if (!(ReflectionUtil.getValue(item, "recipes") instanceof List<?> recipes)) return false;
            // InfinityLib - MachineBlock
            for (var recipe : recipes) {
                String[] strings = (String[]) ReflectionUtil.getValue(recipe, "strings");
                if (strings == null) continue;

                for (String string : strings) {
                    SlimefunItem slimefunItem = SlimefunItem.getById(string);
                    if (slimefunItem != null) {
                        addToCache(cache, slimefunItem.getItemName());
                        continue;
                    }

                    Material material = Material.getMaterial(string);
                    if (material == null) continue;
                    addToCache(cache, ItemStackHelper.getDisplayName(new ItemStack(material)));
                }

                ItemStack output = (ItemStack) ReflectionUtil.getValue(recipe, "output");
                if (output == null) continue;
                addToCache(cache, ItemStackHelper.getDisplayName(output));
            }
            return true;
        }

        private static boolean loadInfinityExpansionGrowingMachine(SlimefunItem item, Set<String> cache) {
            if (!ItemStackUtil.isInstanceSimple(item, "GrowingMachine")) return false;
            if (!(ReflectionUtil.getValue(item, "recipes") instanceof EnumMap<?,?> map)) return false;
            for (var obj : map.values()) {
                if (!(obj instanceof ItemStack[] items)) return false;
                for (ItemStack itemStack : items) {
                    addToCache(cache, ItemStackHelper.getDisplayName(itemStack));
                }
            }
            return true;
        }

        private static boolean loadInfinityExpansionResourceSynthesizer(SlimefunItem item, Set<String> cache) {
            // InfinityExpansion ResourceSynthesizer
            if (!ItemStackUtil.isInstanceSimple(item, "ResourceSynthesizer")) return false;
            if (!(ReflectionUtil.getValue(item, "recipes") instanceof SlimefunItemStack[] recipes)) return false;
            for (SlimefunItemStack slimefunItemStack : recipes) {
                SlimefunItem slimefunItem = slimefunItemStack.getItem();
                if (slimefunItem == null) continue;
                addToCache(cache, slimefunItem.getItemName());
            }
            return true;
        }

        private static boolean loadInfinityExpansionMaterialGenerator(SlimefunItem item, Set<String> cache) {
            // InfinityExpansion MaterialGenerator
            if (!ItemStackUtil.isInstanceSimple(item, "MaterialGenerator")) return false;
            if (!(ReflectionUtil.getValue(item, "material") instanceof Material material)) return false;
            addToCache(cache, ItemStackHelper.getDisplayName(new ItemStack(material)));
            return true;
        }

        private static boolean loadInfinityExpansionSingularityConstructor(SlimefunItem item, Set<String> cache) {
            // InfinityExpansion SingularityConstructor
            if (!ItemStackUtil.isInstanceSimple(item, "SingularityConstructor")) return false;
            if (!(ReflectionUtil.getValue(item, "RECIPE_LIST") instanceof List<?> recipes)) return false;
            for (Object recipe : recipes) {
                if (!(ReflectionUtil.getValue(recipe, "input") instanceof ItemStack input)) return false;
                addToCache(cache, ItemStackHelper.getDisplayName(input));
                if (!(ReflectionUtil.getValue(recipe, "output") instanceof SlimefunItemStack output)) return false;
                SlimefunItem slimefunItem = output.getItem();
                if (slimefunItem != null) addToCache(cache, slimefunItem.getItemName());
            }
            return true;
        }

        private static boolean loadRykenCustomTemplateMachine(SlimefunItem item, Set<String> cache) {
            // RykenSlimefunCustomizer - CustomTemplateMachine
            if (!ItemStackUtil.isInstanceSimple(item, "CustomTemplateMachine")) return false;
            if (!(ReflectionUtil.getValue(item, "templates") instanceof List<?> templates)) return false;

            for (var template : templates) {
                Object o = ReflectionUtil.getValue(template, "recipes");
                if (o == null) o = ReflectionUtil.invokeMethod(template, "recipes");
                if (!(o instanceof List<?> recipes)) continue;

                for (Object recipe : recipes) {
                    if (!(recipe instanceof MachineRecipe machineRecipe)) continue;
                    for (ItemStack output : machineRecipe.getOutput()) {
                        addToCache(cache, ItemStackHelper.getDisplayName(output));
                    }
                }
            }
            return true;
        }

        private static boolean loadRykenCustomMaterialGenerator(SlimefunItem item, Set<String> cache) {
            // RykenSlimeCustomizer - CustomMaterialGenerator
            if (!ItemStackUtil.isInstanceSimple(item, "CustomMaterialGenerator")) return false;
            if (!(ReflectionUtil.getValue(item, "generation") instanceof List<?> generation)) return false;

            for (Object g : generation) {
                if (!(g instanceof ItemStack itemStack)) continue;
                addToCache(cache, ItemStackHelper.getDisplayName(itemStack));
            }
            return true;
        }

        private static boolean loadChineseLocalizedCustomMaterialGenerator(SlimefunItem item, Set<String> cache) {
            // Chinese Localized SlimeCustomizer - CustomMaterialGenerator
            if (!ItemStackUtil.isInstanceSimple(item, "CustomMaterialGenerator")) return false;
            if (!(ReflectionUtil.getValue(item, "output") instanceof ItemStack output)) return false;

            addToCache(cache, ItemStackHelper.getDisplayName(output));
            return true;
        }

        private static boolean loadInfinityExpansionStrainerBase(SlimefunItem item, Set<String> cache) {
            // InfinityExpansion - StrainerBase
            if (!ItemStackUtil.isInstanceSimple(item, "StrainerBase")) return false;
            if (!(ReflectionUtil.getValue(item, "OUTPUTS") instanceof ItemStack[] outputs)) return false;

            for (ItemStack output : outputs) {
                addToCache(cache, ItemStackHelper.getDisplayName(output));
            }
            return true;
        }

        private static boolean loadInfinityExpansionQuarry(SlimefunItem item, Set<String> cache) {
            // InfinityExpansion - Quarry
            if (!ItemStackUtil.isInstanceSimple(item, "Quarry")) return false;
            if (!(ReflectionUtil.getValue(item, "outputs") instanceof Material[] outputs)) return false;

            for (Material material : outputs) {
                addToCache(cache, ItemStackHelper.getDisplayName(new ItemStack(material)));
            }
            return true;
        }

        @SafeVarargs
        private static void findAny(SlimefunItem item, Set<String> cache, BiPredicate<SlimefunItem, Set<String>>... functions) {
            for (var function : functions) {
                if (function.test(item, cache)) return;
            }
        }

        private void initCommon(SlimefunItem slimefunItem) {
            String name = ChatColor.stripColor(slimefunItem.getItemName());
            itemNames.put(slimefunItem, name);
            addToCache(getKeywordCacheMap(), name, slimefunItem);

            if (JustEnoughGuide.getConfigManager().isPinyinSearch()) {
                addToCache(getKeywordCacheMap(), PinyinHelper.toPinyin(name, PinyinStyleEnum.FIRST_LETTER, ""), slimefunItem);
            }

            List<ItemStack> displayRecipes = getDisplayRecipes(slimefunItem);
            if (displayRecipes != null) {
                List<String> displayNames = new ArrayList<>();
                for (ItemStack itemStack : displayRecipes) {
                    if (itemStack == null) continue;

                    String name2 = ChatColor.stripColor(ItemStackHelper.getDisplayName(itemStack));
                    if (name2.isEmpty()) continue;

                    // Populate DISPLAY_ITEM_NAMES_CACHE for fast string-only lookup.
                    displayNames.add(name2.toLowerCase(Locale.ROOT));
                    // Also populate the character-index CACHE2 as before.
                    for (char c : name2.toCharArray()) {
                        char d = Character.toLowerCase(c);
                        addToCache(getDisplayRecipesCacheMap(), d, slimefunItem);
                    }
                }
                if (!displayNames.isEmpty()) {
                    getDisplayItemNamesCacheMap().put(slimefunItem.getId(), List.copyOf(displayNames));
                }
            }

            String id = slimefunItem.getId();
            Set<String> cache = getSpecialCacheMap().get(id);
            if (cache != null) {
                for (String s : cache) {
                    addToCache(getDisplayRecipesCacheMap(), s, slimefunItem);
                }
            }
        }

        private static @Nullable List<ItemStack> getDisplayRecipes(SlimefunItem slimefunItem) {
            List<ItemStack> displayRecipes = null;
            switch (slimefunItem) {
                case AContainer ac -> {
                    displayRecipes = ac.getDisplayRecipes();
                }
                case MultiBlockMachine mbm -> {
                    try {
                        displayRecipes = mbm.getDisplayRecipes();
                    } catch (Exception ignored) {
                    }
                }
                case RecipeDisplayItem rdi -> {
                    if (SpecialMenuProvider.ENABLED_LogiTech && slimefunItem instanceof CustomSlimefunItem) {
                        try {
                            displayRecipes = rdi.getDisplayRecipes();
                        } catch (Exception ignored) {
                        }
                    }
                }
                default -> {
                }
            }
            return displayRecipes;
        }

    }
}
