package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jetbrains.annotations.NotNull;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public class VisibilityManager implements CommandExecutor, Listener {

    private final MeteorCore plugin;
    private final Set<UUID> hiddenMode = new HashSet<>();

    public VisibilityManager(MeteorCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        UUID uuid = player.getUniqueId();
        if (!hiddenMode.contains(uuid)) {
            hiddenMode.add(uuid);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(player)) {
                    player.hidePlayer(plugin, other);
                }
            }
            player.sendMessage(MeteorCore.color("&c&l[!] &7Other players are now &c&lHIDDEN&7."));
        } else {
            hiddenMode.remove(uuid);
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(player)) {
                    player.showPlayer(plugin, other);
                }
            }
            player.sendMessage(MeteorCore.color("&a&l[!] &7Other players are now &a&lVISIBLE&7."));
        }
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f, 1.0f);
        return true;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joined = event.getPlayer();
        for (Player other : Bukkit.getOnlinePlayers()) {
            if (!other.equals(joined) && hiddenMode.contains(other.getUniqueId())) {
                other.hidePlayer(plugin, joined);
            }
        }
        if (hiddenMode.contains(joined.getUniqueId())) {
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.equals(joined)) {
                    joined.hidePlayer(plugin, other);
                }
            }
        }
    }
}
