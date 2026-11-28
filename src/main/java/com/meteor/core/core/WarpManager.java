package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.TreeMap;

public class WarpManager implements CommandExecutor {

    private static final String PREFIX = "&5[warps] &f";
    private final MeteorCore plugin;
    private final Map<String, Location> warps = new TreeMap<>();

    public WarpManager(MeteorCore plugin) {
        this.plugin = plugin;
        loadWarps();
    }

    private void loadWarps() {
        ConfigurationSection sec = plugin.getDataConfig().getConfigurationSection("warps");
        if (sec == null) return;
        for (String name : sec.getKeys(false)) {
            Location loc = sec.getLocation(name);
            if (loc != null) warps.put(name.toLowerCase(), loc);
        }
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        switch (command.getName().toLowerCase()) {
            case "setwarp" -> {
                if (!player.hasPermission("meteor.warps.admin")) {
                    player.sendMessage(MeteorCore.color("&cYou do not have permission to use this command."));
                    return true;
                }
                if (args.length < 1) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cUsage: /setwarp <name> (or /addwarp <name>)"));
                    return true;
                }
                String name = args[0].toLowerCase();
                warps.put(name, player.getLocation());
                plugin.getDataConfig().set("warps." + name, player.getLocation());
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&aWarp '&e" + name + "&a' has been successfully set at your location!"));
            }
            case "delwarp" -> {
                if (!player.hasPermission("meteor.warps.admin")) {
                    player.sendMessage(MeteorCore.color("&cYou do not have permission to use this command."));
                    return true;
                }
                if (args.length < 1) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cUsage: /delwarp <name>"));
                    return true;
                }
                String name = args[0].toLowerCase();
                if (!warps.containsKey(name)) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cWarp '&e" + name + "&c' does not exist!"));
                    return true;
                }
                warps.remove(name);
                plugin.getDataConfig().set("warps." + name, null);
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&aWarp '&e" + name + "&a' has been deleted!"));
            }
            case "warp" -> {
                if (args.length < 1) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cUsage: /warp <name>"));
                    sendWarpList(player);
                    return true;
                }
                String name = args[0].toLowerCase();
                Location loc = warps.get(name);
                if (loc == null) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cWarp '&e" + name + "&c' does not exist!"));
                    return true;
                }
                player.teleport(loc);
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1.0f, 1.0f);
                player.sendMessage(MeteorCore.color(PREFIX + "&aTeleported to warp '&e" + name + "&a'!"));
            }
            case "warps" -> sendWarpList(player);
        }
        return true;
    }

    private void sendWarpList(Player player) {
        player.sendMessage(MeteorCore.color(PREFIX + "&7Available Warps:"));
        if (warps.isEmpty()) {
            player.sendMessage(MeteorCore.color("&cNo warps have been set yet."));
            return;
        }
        String joined = "&e" + String.join("&7, &e", warps.keySet());
        player.sendMessage(MeteorCore.color(joined));
    }
}
