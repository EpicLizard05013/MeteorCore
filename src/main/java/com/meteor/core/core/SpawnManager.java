package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.jetbrains.annotations.NotNull;

public class SpawnManager implements CommandExecutor, Listener {

    private final MeteorCore plugin;
    private Location spawnLocation;
    private boolean maintenance;

    public SpawnManager(MeteorCore plugin) {
        this.plugin = plugin;
        this.spawnLocation = plugin.getDataConfig().getLocation("spawn.location");
        this.maintenance = plugin.getDataConfig().getBoolean("spawn.maintenance", false);
    }

    @EventHandler
    public void onFirstJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.hasPlayedBefore()) {
            if (spawnLocation != null) {
                player.teleport(spawnLocation);
            } else {
                player.sendMessage(MeteorCore.color("&c[Spawn] &7Spawn location has not been set yet! Use /setspawn."));
            }
        }
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (maintenance) {
            player.sendMessage(MeteorCore.color("&c[Spawn] &7Spawn is currently under maintenance!"));
            Bukkit.getScheduler().runTask(plugin, () ->
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "games " + player.getName()));
        } else if (spawnLocation != null) {
            event.setRespawnLocation(spawnLocation);
        }
    }

    @EventHandler
    public void onVoidDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.VOID) return;
        if (spawnLocation == null || spawnLocation.getWorld() == null) return;

        if (player.getWorld().equals(spawnLocation.getWorld())) {
            event.setCancelled(true);
            player.teleport(spawnLocation);
            player.sendMessage(MeteorCore.color("&c[Spawn] &7You fell into the void and were brought back to safety!"));
            player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.0f);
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
            case "setspawn" -> {
                if (!player.hasPermission("meteor.spawn.admin")) {
                    player.sendMessage(MeteorCore.color("&cNo permission."));
                    return true;
                }
                spawnLocation = player.getLocation();
                plugin.getDataConfig().set("spawn.location", spawnLocation);
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color("&a[Spawn] &fSuccessfully set the world spawn location!"));
            }
            case "spawnmaintenance" -> {
                if (!player.hasPermission("meteor.spawn.admin")) {
                    player.sendMessage(MeteorCore.color("&cNo permission."));
                    return true;
                }
                if (args.length > 0 && (args[0].equalsIgnoreCase("enable") || args[0].equalsIgnoreCase("on"))) {
                    maintenance = true;
                    plugin.getDataConfig().set("spawn.maintenance", true);
                    plugin.saveDataConfig();
                    player.sendMessage(MeteorCore.color("&c[Spawn] &fSpawn maintenance mode has been &cENABLED&f!"));
                } else if (args.length > 0 && (args[0].equalsIgnoreCase("disable") || args[0].equalsIgnoreCase("off"))) {
                    maintenance = false;
                    plugin.getDataConfig().set("spawn.maintenance", false);
                    plugin.saveDataConfig();
                    player.sendMessage(MeteorCore.color("&c[Spawn] &fSpawn maintenance mode has been &aDISABLED&f!"));
                } else {
                    player.sendMessage(MeteorCore.color("&c[Spawn] &7Usage: /spawnmaintenance <enable|disable>"));
                }
            }
            case "spawn" -> {
                if (maintenance) {
                    player.sendMessage(MeteorCore.color("&c[Spawn] &7Spawn is currently under maintenance! Opening games instead..."));
                    player.performCommand("games");
                    return true;
                }
                if (spawnLocation == null) {
                    player.sendMessage(MeteorCore.color("&c[Spawn] &7The spawn location has not been set yet! Use /setspawn."));
                    return true;
                }
                player.teleport(spawnLocation);
                player.sendMessage(MeteorCore.color("&a[Spawn] &fTeleporting to spawn!"));
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 0.5f, 1.0f);
            }
        }
        return true;
    }
}
