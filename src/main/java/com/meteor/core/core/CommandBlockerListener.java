package com.meteor.core.core;

import com.meteor.core.MeteorCore;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerCommandSendEvent;

import java.util.HashSet;
import java.util.Set;

public class CommandBlockerListener implements Listener {

    private final MeteorCore plugin;
    private final Set<String> blocked = new HashSet<>();

    public CommandBlockerListener(MeteorCore plugin) {
        this.plugin = plugin;
        for (String cmd : plugin.getConfig().getStringList("command-blocker.blocked-commands")) {
            blocked.add(cmd.toLowerCase());
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (player.hasPermission("commandblocker.bypass")) return;

        String raw = event.getMessage().substring(1).trim();
        if (raw.isEmpty()) return;

        String cmd = raw.split("\\s+")[0].toLowerCase();

        if (blocked.contains(cmd) || Bukkit.getCommandMap().getCommand(cmd) == null) {
            event.setCancelled(true);
            String msg = plugin.getConfig().getString("command-blocker.not-exist-message", "&cᴛʜɪѕ ᴄᴏᴍᴍᴀɴᴅ ᴅᴏᴇѕ ɴᴏᴛ ᴇxɪѕᴛѕ");
            player.sendActionBar(MeteorCore.color(msg));
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 1.0f, 1.0f);
        }
    }

    @EventHandler
    public void onCommandSend(PlayerCommandSendEvent event) {
        if (!event.getPlayer().hasPermission("commandblocker.bypass")) {
            event.getCommands().removeIf(c -> blocked.contains(c.toLowerCase()));
        }
    }
}
