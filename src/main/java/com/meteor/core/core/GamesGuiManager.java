package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.jetbrains.annotations.NotNull;

import java.util.List;

public class GamesGuiManager implements CommandExecutor, Listener {

    private static final Component TITLE = MeteorCore.color("&8&lSelect a Minigame");
    private final MeteorCore plugin;

    public GamesGuiManager(MeteorCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        Player target = null;
        if (args.length > 0 && sender.hasPermission("meteor.spawn.admin")) {
            target = Bukkit.getPlayerExact(args[0]);
        } else if (sender instanceof Player p) {
            target = p;
        }
        if (target != null) {
            openGui(target);
        }
        return true;
    }

    public void openGui(Player player) {
        Inventory inv = Bukkit.createInventory(null, 27, TITLE);

        inv.setItem(11, makeItem(Material.GOLD_BLOCK, "&a&lTower of Fortune", List.of(
                "&7Climb to the top amid random items",
                "&7and periodic chaos events!",
                "",
                "&eQueue: &a" + plugin.getTowerGame().getQueueSize(),
                "&ePlaying: &a" + plugin.getTowerGame().getPlayingCount(),
                "&6Click to join!"
        )));

        inv.setItem(15, makeItem(Material.RED_CONCRETE, "&c&lRed Light, &a&lGreen Light", List.of(
                "&7Sprint on Green, freeze on Red!",
                "&7Move on Red and you're eliminated.",
                "",
                "&eQueue: &a" + plugin.getRlglGame().getQueueSize(),
                "&ePlaying: &a" + plugin.getRlglGame().getPlayingCount(),
                "&6Click to join!"
        )));

        inv.setItem(22, makeItem(Material.ENDER_PEARL, "&b&lBack to Spawn", List.of(
                "&7Click to teleport to Hub Spawn"
        )));

        player.openInventory(inv);
    }

    private ItemStack makeItem(Material mat, String name, List<String> lore) {
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MeteorCore.color(name));
        meta.lore(lore.stream().map(MeteorCore::color).toList());
        item.setItemMeta(meta);
        return item;
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!event.getView().title().equals(TITLE)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int slot = event.getRawSlot();
        if (slot == 11) {
            player.closeInventory();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
            player.performCommand("tower join");
        } else if (slot == 15) {
            player.closeInventory();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 1f, 1f);
            player.performCommand("rlgl join");
        } else if (slot == 22) {
            player.closeInventory();
            player.performCommand("spawn");
        }
    }
}
