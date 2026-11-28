package com.meteor.core;

import com.meteor.core.core.*;
import com.meteor.core.games.RedLightGreenLightGame;
import com.meteor.core.games.TowerOfFortuneGame;
import com.meteor.core.placeholders.MeteorExpansion;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.Objects;

public final class MeteorCore extends JavaPlugin {

    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.legacyAmpersand();

    private File dataFile;
    private YamlConfiguration dataConfig;

    private VisibilityManager visibilityManager;
    private PlaytimeManager playtimeManager;
    private WarpManager warpManager;
    private SpawnManager spawnManager;
    private TowerOfFortuneGame towerGame;
    private RedLightGreenLightGame rlglGame;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        loadDataConfig();

        this.visibilityManager = new VisibilityManager(this);
        this.playtimeManager = new PlaytimeManager(this);
        this.warpManager = new WarpManager(this);
        this.spawnManager = new SpawnManager(this);
        this.towerGame = new TowerOfFortuneGame(this);
        this.rlglGame = new RedLightGreenLightGame(this);
        GamesGuiManager gamesGui = new GamesGuiManager(this);

        // Listeners
        var pm = getServer().getPluginManager();
        pm.registerEvents(visibilityManager, this);
        pm.registerEvents(new CommandBlockerListener(this), this);
        pm.registerEvents(new AdvancementBlockerListener(), this);
        pm.registerEvents(spawnManager, this);
        pm.registerEvents(towerGame, this);
        pm.registerEvents(rlglGame, this);
        pm.registerEvents(gamesGui, this);

        // Commands
        registerCmd("v", visibilityManager);
        registerCmd("setwarp", warpManager);
        registerCmd("delwarp", warpManager);
        registerCmd("warp", warpManager);
        registerCmd("warps", warpManager);
        registerCmd("setspawn", spawnManager);
        registerCmd("spawnmaintenance", spawnManager);
        registerCmd("spawn", spawnManager);
        registerCmd("games", gamesGui);
        registerCmd("tower", towerGame);
        registerCmd("randomitems", towerGame);
        registerCmd("rlgl", rlglGame);

        // PlaceholderAPI hook
        if (Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            new MeteorExpansion(this).register();
            getLogger().info("Hooked into PlaceholderAPI (%meteor_*%).");
        }

        getLogger().info("MeteorCore enabled!");
    }

    @Override
    public void onDisable() {
        if (towerGame != null) towerGame.shutdown();
        if (rlglGame != null) rlglGame.shutdown();
        if (playtimeManager != null) playtimeManager.saveAll();
        saveDataConfig();
    }

    private void registerCmd(String name, CommandExecutor executor) {
        PluginCommand cmd = Objects.requireNonNull(getCommand(name), "Missing command in plugin.yml: " + name);
        cmd.setExecutor(executor);
    }

    public void loadDataConfig() {
        dataFile = new File(getDataFolder(), "data.yml");
        if (!dataFile.exists()) {
            dataFile.getParentFile().mkdirs();
            try {
                dataFile.createNewFile();
            } catch (IOException e) {
                getLogger().severe("Could not create data.yml: " + e.getMessage());
            }
        }
        dataConfig = YamlConfiguration.loadConfiguration(dataFile);
    }

    public YamlConfiguration getDataConfig() {
        return dataConfig;
    }

    public void saveDataConfig() {
        if (dataConfig == null || dataFile == null) return;
        try {
            dataConfig.save(dataFile);
        } catch (IOException e) {
            getLogger().severe("Could not save data.yml: " + e.getMessage());
        }
    }

    public static Component color(String msg) {
        return LEGACY.deserialize(msg);
    }

    public static Location defaultFallbackWorldSpawn() {
        var world = Bukkit.getWorld("world");
        if (world == null && !Bukkit.getWorlds().isEmpty()) {
            world = Bukkit.getWorlds().get(0);
        }
        return new Location(world, 0, 100, 0);
    }

    public PlaytimeManager getPlaytimeManager() { return playtimeManager; }
    public TowerOfFortuneGame getTowerGame() { return towerGame; }
    public RedLightGreenLightGame getRlglGame() { return rlglGame; }
}
