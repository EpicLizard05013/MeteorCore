package com.meteor.core.placeholders;

import com.meteor.core.MeteorCore;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

public class MeteorExpansion extends PlaceholderExpansion {

    private final MeteorCore plugin;

    public MeteorExpansion(MeteorCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "meteor";
    }

    @Override
    public @NotNull String getAuthor() {
        return "Meteor";
    }

    @Override
    public @NotNull String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer offlinePlayer, @NotNull String identifier) {
        UUID uuid = offlinePlayer != null ? offlinePlayer.getUniqueId() : null;

        return switch (identifier.toLowerCase()) {
            case "playtime" -> uuid != null ? plugin.getPlaytimeManager().getFormattedPlaytime(uuid) : "0m";
            case "wins_fortune" -> uuid != null ? String.valueOf(plugin.getTowerGame().getWins(uuid)) : "0";
            case "queue_fortune" -> String.valueOf(plugin.getTowerGame().getQueueSize());
            case "playing_fortune" -> String.valueOf(plugin.getTowerGame().getPlayingCount());
            case "status" -> {
                String towerWorld = plugin.getConfig().getString("tower.world", "tower_of_fortune");
                long count = Bukkit.getOnlinePlayers().stream()
                        .filter(p -> p.getWorld().getName().equalsIgnoreCase(towerWorld))
                        .count();
                yield String.valueOf(count);
            }
            case "wins_rlgl" -> uuid != null ? String.valueOf(plugin.getRlglGame().getWins(uuid)) : "0";
            case "queue_rlgl" -> String.valueOf(plugin.getRlglGame().getQueueSize());
            case "playing_rlgl" -> String.valueOf(plugin.getRlglGame().getPlayingCount());
            default -> null;
        };
    }

    @Override
    public @Nullable String onPlaceholderRequest(Player player, @NotNull String params) {
        return onRequest(player, params);
    }
}
