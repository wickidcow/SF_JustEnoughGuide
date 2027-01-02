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

package com.balugaq.jeg.implementation.items;

import com.balugaq.jeg.api.objects.annotations.CallTimeSensitive;
import com.balugaq.jeg.core.managers.IntegrationManager;
import com.balugaq.jeg.implementation.JustEnoughGuide;
import com.balugaq.jeg.implementation.groups.GroupSetup;
import com.balugaq.jeg.utils.Debug;
import com.balugaq.jeg.utils.ReflectionUtil;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItemStack;
import io.github.thebusybiscuit.slimefun4.api.items.groups.FlexItemGroup;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import lombok.experimental.UtilityClass;
import com.balugaq.jeg.utils.ItemStackHelper;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.jspecify.annotations.NullMarked;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author balugaq
 * @since 2.1
 */
@SuppressWarnings({"unused", "removal"})
@UtilityClass
@NullMarked
public class ReplacementCardAdapter {
    private static final Map<String, List<ItemStack>> REPLACEMENT_CARDS = new HashMap<>();
    private static final Map<SlimefunItem, Set<SlimefunItem>> ADAPTED_ITEMS = new HashMap<>();
    private static @Nullable Object replaceCard;
    private static @Nullable Method methodLogiTech_getReplaceCard_va;
    private static @Nullable Method methodLogiTech_getReplaceCard_sf;

    public static void load() {
        IntegrationManager.scheduleRunPostRegistryFinalized(ReplacementCardAdapter::loadInternal);
    }

    @CallTimeSensitive(CallTimeSensitive.AfterSlimefunLoaded)
    private static void loadInternal() {
        addCard("WATER_BUCKET", "FINALTECH_WATER_CARD");
        addCard("LAVA_BUCKET", "FINALTECH_LAVA_CARD");
        addCard("MILK_BUCKET", "FINALTECH_MILK_CARD");
        addCard("WATER_BUCKET", "_FINALTECH_WATER_CARD");
        addCard("LAVA_BUCKET", "_FINALTECH_LAVA_CARD");
        addCard("MILK_BUCKET", "_FINALTECH_MILK_CARD");
        addCard("FLINT_AND_STEEL", "_FINALTECH_FLINT_AND_STEEL_CARD");

        try {
            replaceCard = ReflectionUtil.getStaticValue(Class.forName("me.matl114.logitech.SlimefunItem.AddSlimefunItems"), "REPLACE_CARD");
        } catch (ClassNotFoundException ignored) {
            try {
                replaceCard = ReflectionUtil.getStaticValue(Class.forName("me.matl114.logitech.core.AddSlimefunItems"), "REPLACE_CARD");
            } catch (ClassNotFoundException ignored2) {
            }
        }

        if (replaceCard != null) {
            methodLogiTech_getReplaceCard_va = ReflectionUtil.getMethod(replaceCard.getClass(), "getReplaceCard", Material.class);
            if (methodLogiTech_getReplaceCard_va != null) {
                for (Material material : Material.values()) {
                    if (!material.isItem() || material.getMaxStackSize() != 1) {
                        continue;
                    }

                    addLogiTechCard(material);
                }
            }

            methodLogiTech_getReplaceCard_sf = ReflectionUtil.getMethod(replaceCard.getClass(), "getReplaceCard", SlimefunItem.class);
            if (methodLogiTech_getReplaceCard_sf != null) {
                for (SlimefunItem sf : new ArrayList<>(Slimefun.getRegistry().getEnabledSlimefunItems())) {
                    ItemStack item = sf.getItem();
                    if (!item.getType().isItem() || item.getType().getMaxStackSize() != 1) {
                        continue;
                    }

                    addLogiTechCard(sf);
                }
            }
        }

        if (REPLACEMENT_CARDS.isEmpty() || !JustEnoughGuide.getConfigManager().isAdaptReplacementCards()) {
            return;
        }

        var config = JustEnoughGuide.getConfigManager();
        var excludedItems = config.getNoReplacementCardCompanionItemIds();
        var excludedAddons = config.getNoAutoAddRecipeCompleteAddons();
        // Registering a companion extends the live registry. Only visit the original sources.
        for (SlimefunItem sf : new ArrayList<>(Slimefun.getRegistry().getEnabledSlimefunItems())) {
            if ((!excludedItems.isEmpty() && excludedItems.contains(sf.getId()))
                || (!excludedAddons.isEmpty() && excludedAddons.contains(sf.getAddon().getName()))) {
                continue;
            }

            ItemStack[] recipe = sf.getRecipe();
            for (ItemStack item : recipe) {
                if (item == null || item.getType() == Material.AIR || item.getMaxStackSize() != 1) {
                    continue;
                }
                if (sf.getRecipeType().getKey().getNamespace().equals("logitech")) {
                    break;
                }
                List<ItemStack> cards = getReplacementCards(item);
                if (cards != null) {
                    adaptItem(sf, recipe, item, cards);
                    break;
                }
            }
        }
    }

    private static void adaptItem(SlimefunItem sf, ItemStack[] original, ItemStack first, List<ItemStack> cards) {
        List<ItemStack[]> recipes = ReplacementRecipes.variants(original,
            item -> item == first ? cards : getReplacementCards(item));
        int added = ReplacementRecipes.register(sf, sf.getId(), recipes, SlimefunItem::getById,
            (id, recipe) -> registerCompanion(sf, id, recipe), ADAPTED_ITEMS);
        if (JustEnoughGuide.getConfigManager().isDebug()) {
            Debug.debug("Added " + added + " additional recipes for " + ItemStackHelper.getDisplayName(sf.getItem()));
        }
    }

    private static SlimefunItem registerCompanion(SlimefunItem sf, String id, ItemStack[] recipe) {
        var companion = new CompanionItem(GroupSetup.replacementCardsGroup, new SlimefunItemStack(id, sf.getItem()),
            sf.getRecipeType(), recipe, sf.getRecipeOutput());
        boolean before = JustEnoughGuide.disableAutomaticallyLoadItems();
        try {
            companion.register(JustEnoughGuide.getInstance());
            try {
                companion.load();
            } catch (IllegalStateException ex) {
                if ("Asynchronous Recipe Add!".equals(ex.getMessage())) {
                    JustEnoughGuide.runLater(companion::load, 1L);
                } else {
                    Debug.debug("Could not load replacement recipe " + id + " (" + ex + ")");
                }
            } catch (Exception ex) {
                Debug.debug("Could not load replacement recipe " + id + " (" + ex + ")");
            }
            if (companion.getItemGroup() instanceof FlexItemGroup) {
                companion.setHidden(true);
            }
            return companion;
        } finally {
            JustEnoughGuide.setAutomaticallyLoadItems(before);
        }
    }

    @Nullable
    public static ItemStack getLogiTechReplacementCard(Material material) {
        if (methodLogiTech_getReplaceCard_va == null) return null;
        return (ItemStack) ReflectionUtil.invokeMethod(methodLogiTech_getReplaceCard_va, replaceCard, material);
    }

    @Nullable
    public static ItemStack getLogiTechReplacementCard(SlimefunItem sf) {
        if (methodLogiTech_getReplaceCard_sf == null) return null;
        return (ItemStack) ReflectionUtil.invokeMethod(methodLogiTech_getReplaceCard_sf, replaceCard, sf);
    }

    private static void addLogiTechCard(Material material) {
        ItemStack item = getLogiTechReplacementCard(material);
        if (item != null) {
            addCard(material.name(), item);
        }
    }

    private static void addLogiTechCard(SlimefunItem sf) {
        ItemStack item = ReplacementCardAdapter.getLogiTechReplacementCard(sf);
        if (item != null) {
            addCard(sf.getId(), item);
        }
    }

    public static void addCard(String itemId, String cardId) {
        SlimefunItem sf = SlimefunItem.getById(cardId);
        if (sf != null && !sf.isDisabled()) {
            addCard(itemId, sf.getItem());
        }
    }

    public static void addCard(String itemId, ItemStack item) {
        REPLACEMENT_CARDS.computeIfAbsent(itemId, k -> new ArrayList<>()).add(item);
    }

    @Nullable
    public static List<ItemStack> getReplacementCards(Material material) {
        return getReplacementCards(material.name());
    }

    @Nullable
    public static List<ItemStack> getReplacementCards(@Nullable ItemStack itemStack) {
        if (itemStack == null) {
            return null;
        }

        SlimefunItem sf = SlimefunItem.getByItem(itemStack);
        if (sf != null) {
            return getReplacementCards(sf.getId());
        }

        return getReplacementCards(itemStack.getType().name());
    }

    @Nullable
    public static List<ItemStack> getReplacementCards(SlimefunItem sf) {
        return getReplacementCards(sf.getId());
    }

    @Nullable
    public static List<ItemStack> getReplacementCards(String itemId) {
        return REPLACEMENT_CARDS.get(itemId);
    }

    public static Map<String, List<ItemStack>> getReplacementCards() {
        return REPLACEMENT_CARDS;
    }

    @Nullable
    public static Set<SlimefunItem> getAdaptedItems(SlimefunItem sf) {
        return ADAPTED_ITEMS.get(sf);
    }
}
