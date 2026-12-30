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

package com.balugaq.jeg.core.listeners;

import com.balugaq.jeg.implementation.items.ReplacementCardAdapter;
import com.balugaq.jeg.utils.ClipboardUtil;
import io.github.thebusybiscuit.slimefun4.api.items.SlimefunItem;
import io.github.thebusybiscuit.slimefun4.implementation.Slimefun;
import io.github.thebusybiscuit.slimefun4.libraries.dough.common.ChatColors;
import io.github.thebusybiscuit.slimefun4.libraries.paperlib.PaperLib;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.jspecify.annotations.NullMarked;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * @author balugaq
 * @since 2.1
 */
@SuppressWarnings({"unused", "deprecation"})
@NullMarked
public class ReplacementCardAdaptItemListener implements Listener {
    private static final Set<UUID> noticedPlayers = new HashSet<>();
    private static boolean noticedConsole = false;

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent e) {
        preprocessEvent(e, e.getPlayer(), e.getMessage().substring(1));
    }

    @EventHandler
    public void onCommand(ServerCommandEvent e) {
        preprocessEvent(e, e.getSender(), e.getCommand());
    }

    @SuppressWarnings("unused")
    public void preprocessEvent(Cancellable event, CommandSender sender, String command) {
        if (event.isCancelled()) return;
        if (matches(command, "sf banitem") || matches(command, "slimefun banitem")) {
            banitem(sender, command);
        } else if (matches(command, "sf unbanitem") || matches(command, "slimefun unbanitem")) {
            unbanitem(sender, command);
        }
    }

    private static boolean matches(String command, String name) {
        return command.equals(name) || command.startsWith(name + " ");
    }

    private void sendNotice(CommandSender sender, String command) {
        sender.sendMessage(ChatColors.color("&e[JustEnoughGuide] " + command + " also updates replacement card recipes."));
    }

    public void unbanitem(CommandSender sender, String command) {
        if (sender instanceof Player player) {
            if (!noticedPlayers.contains(player.getUniqueId())) {
                sendNotice(sender, "/sf unbanitem");
                noticedPlayers.add(player.getUniqueId());
            }
        } else {
            if (!noticedConsole) {
                sendNotice(sender, "/sf unbanitem");
                noticedConsole = true;
            }
        }

        if (!sender.isOp() && !sender.hasPermission("slimefun.command.unbanitem") && !(sender instanceof ConsoleCommandSender)) {
            Slimefun.getLocalization().sendMessage(sender, "messages.no-permission", true);
            return;
        }

        String[] args = command.split(" ");

        if (args.length == 2) {
            // no id provided
            if (sender instanceof Player player) {
                SlimefunItem item = SlimefunItem.getByItem(player.getInventory().getItemInMainHand());
                if (item == null) {
                    Slimefun.getLocalization().sendMessage(sender, "invalid-item-in-hand", true);
                    return;
                }
                unbanitem(sender, item);
            } else {
                sendUsage(sender, "unbanitem");
            }
        } else if (args.length == 3) {
            // provided id
            SlimefunItem item = SlimefunItem.getById(args[2]);
            if (item == null) {
                Slimefun.getLocalization().sendMessage(
                    sender,
                    "messages.invalid-item",
                    true,
                    msg -> msg.replace("%item%", args[2]));
                return;
            }
            unbanitem(sender, item);
        } else {
            sendUsage(sender, "unbanitem");
        }
    }

    public void banitem(CommandSender sender, String command) {
        if (sender instanceof Player player) {
            if (!noticedPlayers.contains(player.getUniqueId())) {
                sendNotice(sender, "/sf banitem");
                noticedPlayers.add(player.getUniqueId());
            }
        } else {
            if (!noticedConsole) {
                sendNotice(sender, "/sf banitem");
                noticedConsole = true;
            }
        }

        if (!sender.isOp() && !sender.hasPermission("slimefun.command.banitem") && !(sender instanceof ConsoleCommandSender)) {
            Slimefun.getLocalization().sendMessage(sender, "messages.no-permission", true);
            return;
        }

        String[] args = command.split(" ");

        if (args.length == 2) {
            // no id provided
            if (sender instanceof Player player) {
                SlimefunItem item = SlimefunItem.getByItem(player.getInventory().getItemInMainHand());
                if (item == null) {
                    Slimefun.getLocalization().sendMessage(sender, "invalid-item-in-hand", true);
                    return;
                }
                banitem(sender, item);
            } else {
                sendUsage(sender, "banitem");
            }
        } else if (args.length == 3) {
            // provided id
            SlimefunItem item = SlimefunItem.getById(args[2]);
            if (item == null) {
                Slimefun.getLocalization().sendMessage(
                    sender,
                    "messages.invalid-item",
                    true,
                    msg -> msg.replace("%item%", args[2]));
                return;
            }
            banitem(sender, item);
        } else {
            sendUsage(sender, "banitem");
        }
    }

    public void unbanitem(SlimefunItem item) {
        changeItem(item, true);
        Slimefun.getItemCfg().save();
    }

    public void banitem(SlimefunItem item) {
        changeItem(item, false);
        Slimefun.getItemCfg().save();
    }

    private static void changeItem(SlimefunItem item, boolean enable) {
        if (enable) {
            item.enable();
        } else {
            item.disable();
        }
        Slimefun.getItemCfg().setValue(item.getId() + ".enabled", enable);
    }

    public void unbanitem(CommandSender sender, SlimefunItem item) {
        changeGroup(sender, item, true);
    }

    public void banitem(CommandSender sender, SlimefunItem item) {
        changeGroup(sender, item, false);
    }

    private static void changeGroup(CommandSender sender, SlimefunItem item, boolean enable) {
        Set<SlimefunItem> companions = ReplacementCardAdapter.getAdaptedItems(item);
        // A source can have 128 variants. Persist the command once, including
        // successful changes made before a provider fails.
        int changed = 0;
        boolean changeSource = item.isDisabled() == enable;
        boolean dirty = false;
        try {
            if (companions != null) {
                for (SlimefunItem companion : companions) {
                    if (companion.equals(item) || companion.isDisabled() != enable) continue;
                    changeItem(companion, enable);
                    dirty = true;
                    changed++;
                }
            }
            if (changeSource) {
                changeItem(item, enable);
                dirty = true;
            }
        } finally {
            if (dirty) Slimefun.getItemCfg().save();
        }

        String state = enable ? "enabled" : "disabled";
        String result = (changeSource ? " is now " : " is already ") + state + ".";
        if (PaperLib.isPaper()) {
            sender.sendMessage(Component.text("[JustEnoughGuide] ", NamedTextColor.GREEN)
                .append(ClipboardUtil.makeComponentPaper(
                    Component.text(item.getItemName()), ChatColor.stripColor(item.getItemName())))
                .append(ClipboardUtil.makeComponentPaper(Component.text(" (" + item.getId() + ")"), item.getId()))
                .append(Component.text(result)));
        } else {
            sender.sendMessage(ChatColors.color("&a[JustEnoughGuide] " + item.getItemName() + " &r&c(" + item.getId() + ")" + result));
        }
        if (changed > 0) {
            String noun = changed == 1 ? "recipe" : "recipes";
            sender.sendMessage(ChatColors.color("&a[JustEnoughGuide] " + changed + " replacement card " + noun + " " + state + "."));
        }
    }

    public void sendUsage(CommandSender sender, String command) {
        Slimefun.getLocalization().sendMessage(
            sender,
            "messages.usage",
            true,
            msg -> msg.replace("%usage%", "/sf " + command + " <Slimefun Item ID>")
        );
    }
}
