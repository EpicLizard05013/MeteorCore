package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlaytimeManager {

    private final MeteorCore plugin;
    private final Map<UUID, Long> playtimeMinutes = new ConcurrentHashMap<>();

    public PlaytimeManager(MeteorCore plugin) {
        this.plugin = plugin;
        loadAll();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                playtimeMinutes.merge(player.getUniqueId(), 1L, Long::sum);
            }
        }, 1200L, 1200L); // Every 1 minute
    }

    private void loadAll() {
        ConfigurationSection sec = plugin.getDataConfig().getConfigurationSection("playtime");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                playtimeMinutes.put(UUID.fromString(key), sec.getLong(key));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    public void saveAll() {
        for (var entry : playtimeMinutes.entrySet()) {
            plugin.getDataConfig().set("playtime." + entry.getKey(), entry.getValue());
        }
    }

    public String getFormattedPlaytime(UUID uuid) {
        long totalMins = playtimeMinutes.getOrDefault(uuid, 0L);
        long days = totalMins / 1440;
        long remMins = totalMins % 1440;
        long hours = remMins / 60;
        long mins = remMins % 60;

        if (days > 0) return days + "d " + hours + "h";
        if (hours > 0) return hours + "h " + mins + "m";
        return mins + "m";
    }
}
