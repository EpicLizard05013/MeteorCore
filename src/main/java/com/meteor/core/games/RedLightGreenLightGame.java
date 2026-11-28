package com.meteor.core.games;

import com.meteor.core.MeteorCore;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class RedLightGreenLightGame implements CommandExecutor, Listener {

    private enum Phase { IDLE, GREEN, YELLOW, RED }

    private static final String PREFIX = "&c&lRLGL &8» ";

    private final MeteorCore plugin;
    private final int requiredPlayers;
    private final double moveTolerance;

    private final List<UUID> queue = new ArrayList<>();
    private final Set<UUID> activePlayers = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Set<UUID> frozenPlayers = new HashSet<>();
    private final Map<UUID, Integer> wins = new ConcurrentHashMap<>();

    private Location lobbyLocation;
    private Location startLocation;
    private Location finishPos1;
    private Location finishPos2;

    private boolean gameActive = false;
    private boolean countdownActive = false;
    private Phase phase = Phase.IDLE;
    private long redStartedAtMs = 0L;

    private BossBar bossBar;
    private BukkitTask countdownTask;
    private BukkitTask phaseTask;

    public RedLightGreenLightGame(MeteorCore plugin) {
        this.plugin = plugin;
        this.requiredPlayers = plugin.getConfig().getInt("rlgl.required-players", 2);
        this.moveTolerance = plugin.getConfig().getDouble("rlgl.move-tolerance", 0.14);
        loadData();
    }

    private void loadData() {
        var cfg = plugin.getDataConfig();
        lobbyLocation = cfg.getLocation("rlgl.lobby");
        startLocation = cfg.getLocation("rlgl.start");
        finishPos1 = cfg.getLocation("rlgl.finish1");
        finishPos2 = cfg.getLocation("rlgl.finish2");

        ConfigurationSection winSec = cfg.getConfigurationSection("rlgl.wins");
        if (winSec != null) {
            for (String k : winSec.getKeys(false)) {
                try {
                    wins.put(UUID.fromString(k), winSec.getInt(k));
                } catch (IllegalArgumentException ignored) {}
            }
        }
    }

    private void saveWins() {
        for (var e : wins.entrySet()) {
            plugin.getDataConfig().set("rlgl.wins." + e.getKey(), e.getValue());
        }
        plugin.saveDataConfig();
    }

    public void shutdown() {
        if (countdownTask != null) countdownTask.cancel();
        if (phaseTask != null) phaseTask.cancel();
        hideBossBarAll();
        saveWins();
    }

    private void checkQueue() {
        if (queue.size() >= requiredPlayers && !gameActive && !countdownActive) {
            startCountdown();
        }
    }

    private void startCountdown() {
        countdownActive = true;
        final int[] sec = {15};
        countdownTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (queue.size() < requiredPlayers) {
                broadcast("&cCountdown cancelled! Not enough players.");
                countdownActive = false;
                countdownTask.cancel();
                return;
            }
            if (sec[0] == 15 || sec[0] == 10 || (sec[0] <= 5 && sec[0] >= 1)) {
                broadcast("&eStarting in &a" + sec[0] + "s &8(&e" + queue.size() + " &7players&8)");
            }
            if (sec[0] <= 0) {
                countdownActive = false;
                countdownTask.cancel();
                startGame();
                return;
            }
            sec[0]--;
        }, 0L, 20L);
    }

    private void startGame() {
        if (startLocation == null) {
            broadcast("&cCannot start: Start location not set! Admin must run /rlgl setstart");
            queue.clear();
            return;
        }

        gameActive = true;
        phase = Phase.IDLE;
        bossBar = BossBar.bossBar(MeteorCore.color("&e&lGET READY..."), 1.0f, BossBar.Color.YELLOW, BossBar.Overlay.PROGRESS);

        for (UUID u : new ArrayList<>(queue)) {
            Player p = Bukkit.getPlayer(u);
            if (p == null || !p.isOnline()) continue;
            activePlayers.add(u);
            frozenPlayers.add(u);
            p.setGameMode(GameMode.SURVIVAL);
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            p.teleport(startLocation);
            p.showBossBar(bossBar);
        }
        queue.clear();

        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&c&l3", "&7Wait for Green Light...", Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f), 20L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&e&l2", "&7Hold your position...", Sound.BLOCK_NOTE_BLOCK_PLING, 1.2f), 40L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&a&l1", "&7Ready to sprint!", Sound.BLOCK_NOTE_BLOCK_PLING, 1.5f), 60L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!gameActive) return;
            frozenPlayers.clear();
            scheduleGreenPhase();
        }, 80L);
    }

    private void scheduleGreenPhase() {
        if (!gameActive) return;
        phase = Phase.GREEN;
        updateBossBar("&a&lGREEN LIGHT - RUN!", BossBar.Color.GREEN);
        broadcastTitle("&a&lGREEN LIGHT!", "&7Sprint toward the finish!", Sound.ENTITY_PLAYER_LEVELUP, 1.2f);

        long greenTicks = ThreadLocalRandom.current().nextLong(60L, 130L); // 3s - 6.5s
        phaseTask = Bukkit.getScheduler().runTaskLater(plugin, this::scheduleYellowPhase, greenTicks);
    }

    private void scheduleYellowPhase() {
        if (!gameActive) return;
        phase = Phase.YELLOW;
        updateBossBar("&e&lSLOW DOWN... RED SOON!", BossBar.Color.YELLOW);
        broadcastTitle("&e&lFREEZE SOON!", "&7Prepare to stop!", Sound.BLOCK_NOTE_BLOCK_PLING, 0.8f);

        phaseTask = Bukkit.getScheduler().runTaskLater(plugin, this::scheduleRedPhase, 24L); // 1.2s warning
    }

    private void scheduleRedPhase() {
        if (!gameActive) return;
        phase = Phase.RED;
        redStartedAtMs = System.currentTimeMillis();
        updateBossBar("&c&lRED LIGHT - DON'T MOVE!", BossBar.Color.RED);
        broadcastTitle("&c&lRED LIGHT!", "&7DO NOT MOVE!", Sound.ENTITY_VILLAGER_NO, 0.7f);

        long redTicks = ThreadLocalRandom.current().nextLong(50L, 90L); // 2.5s - 4.5s
        phaseTask = Bukkit.getScheduler().runTaskLater(plugin, this::scheduleGreenPhase, redTicks);
    }

    private void eliminate(Player p, String reason) {
        UUID u = p.getUniqueId();
        if (!activePlayers.remove(u)) return;
        spectators.add(u);
        p.getWorld().strikeLightningEffect(p.getLocation());
        p.playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.0f);
        p.setGameMode(GameMode.SPECTATOR);
        broadcast("&c" + p.getName() + " &7was eliminated (" + reason + ")!");
        checkEnd();
    }

    private void checkEnd() {
        if (!gameActive) return;
        if (activePlayers.isEmpty()) {
            broadcast("&cNobody survived Red Light, Green Light!");
            endGame();
        } else if (activePlayers.size() == 1) {
            UUID winId = activePlayers.iterator().next();
            Player winner = Bukkit.getPlayer(winId);
            if (winner != null) {
                awardWin(winner, "is the last survivor!");
            }
            endGame();
        }
    }

    private void awardWin(Player winner, String reason) {
        wins.merge(winner.getUniqueId(), 1, Integer::sum);
        saveWins();
        broadcast("&f" + winner.getName() + " &a" + reason + " &7Won &c&lRed Light, Green Light&7!");
        winner.showTitle(Title.title(MeteorCore.color("&a&lVICTORY!"), MeteorCore.color("&7You beat Red Light, Green Light!"),
                Title.Times.times(Duration.ZERO, Duration.ofSeconds(3), Duration.ofMillis(500))));
        winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
    }

    private void endGame() {
        gameActive = false;
        phase = Phase.IDLE;
        if (phaseTask != null) phaseTask.cancel();
        if (countdownTask != null) countdownTask.cancel();
        hideBossBarAll();

        Set<UUID> all = new HashSet<>(activePlayers);
        all.addAll(spectators);
        for (UUID u : all) {
            frozenPlayers.remove(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) {
                p.setGameMode(GameMode.SURVIVAL);
                p.getInventory().clear();
                p.teleport(getLobby());
            }
        }
        activePlayers.clear();
        spectators.clear();
    }

    private boolean isInsideFinish(Location loc) {
        if (loc.clone().subtract(0, 1, 0).getBlock().getType() == Material.EMERALD_BLOCK) return true;
        if (finishPos1 == null || finishPos2 == null || loc.getWorld() == null) return false;
        if (!loc.getWorld().equals(finishPos1.getWorld())) return false;

        double minX = Math.min(finishPos1.getX(), finishPos2.getX());
        double maxX = Math.max(finishPos1.getX(), finishPos2.getX());
        double minY = Math.min(finishPos1.getY(), finishPos2.getY());
        double maxY = Math.max(finishPos1.getY(), finishPos2.getY());
        double minZ = Math.min(finishPos1.getZ(), finishPos2.getZ());
        double maxZ = Math.max(finishPos1.getZ(), finishPos2.getZ());

        return loc.getX() >= minX && loc.getX() <= maxX
                && loc.getY() >= minY && loc.getY() <= maxY
                && loc.getZ() >= minZ && loc.getZ() <= maxZ;
    }

    // --- Events ---

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();

        if (frozenPlayers.contains(u)) {
            if (event.hasChangedPosition()) event.setTo(event.getFrom());
            return;
        }
        if (!gameActive || !activePlayers.contains(u)) return;

        if (isInsideFinish(p.getLocation())) {
            awardWin(p, "crossed the finish line!");
            endGame();
            return;
        }

        if (phase == Phase.RED && System.currentTimeMillis() - redStartedAtMs > 250L) {
            double distSq = event.getFrom().toVector().distanceSquared(event.getTo().toVector());
            if (distSq > (moveTolerance * moveTolerance)) {
                eliminate(p, "moved on Red Light");
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();
        queue.remove(u);
        if (bossBar != null) p.hideBossBar(bossBar);
        if (activePlayers.remove(u) || spectators.remove(u)) {
            frozenPlayers.remove(u);
            p.setGameMode(GameMode.SURVIVAL);
            checkEnd();
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        if (activePlayers.contains(event.getEntity().getUniqueId())) {
            event.deathMessage(null);
            eliminate(event.getEntity(), "died");
        }
    }

    // --- Commands ---

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player p)) {
            sender.sendMessage("Players only.");
            return true;
        }
        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "setlobby" -> {
                if (!checkAdmin(p)) return true;
                lobbyLocation = p.getLocation();
                plugin.getDataConfig().set("rlgl.lobby", lobbyLocation);
                plugin.saveDataConfig();
                p.sendMessage(MeteorCore.color(PREFIX + "&aLobby location saved!"));
            }
            case "setstart" -> {
                if (!checkAdmin(p)) return true;
                startLocation = p.getLocation();
                plugin.getDataConfig().set("rlgl.start", startLocation);
                plugin.saveDataConfig();
                p.sendMessage(MeteorCore.color(PREFIX + "&aStart line location saved!"));
            }
            case "setfinish1" -> {
                if (!checkAdmin(p)) return true;
                finishPos1 = p.getLocation();
                plugin.getDataConfig().set("rlgl.finish1", finishPos1);
                plugin.saveDataConfig();
                p.sendMessage(MeteorCore.color(PREFIX + "&aFinish corner 1 saved!"));
            }
            case "setfinish2" -> {
                if (!checkAdmin(p)) return true;
                finishPos2 = p.getLocation();
                plugin.getDataConfig().set("rlgl.finish2", finishPos2);
                plugin.saveDataConfig();
                p.sendMessage(MeteorCore.color(PREFIX + "&aFinish corner 2 saved!"));
            }
            case "join", "start" -> {
                if (gameActive) {
                    p.sendMessage(MeteorCore.color(PREFIX + "&cA game is already running!"));
                    return true;
                }
                if (queue.contains(p.getUniqueId())) {
                    p.sendMessage(MeteorCore.color(PREFIX + "&cAlready in queue! (" + queue.size() + "/" + requiredPlayers + ")"));
                    return true;
                }
                queue.add(p.getUniqueId());
                broadcast("&e" + p.getName() + " &7joined the queue! &8(&a" + queue.size() + "&8/&a" + requiredPlayers + "&8)");
                checkQueue();
            }
            case "leave", "quit" -> {
                UUID u = p.getUniqueId();
                if (queue.remove(u)) {
                    p.sendMessage(MeteorCore.color(PREFIX + "&7Left the RLGL queue."));
                    return true;
                }
                if (activePlayers.remove(u) || spectators.remove(u)) {
                    frozenPlayers.remove(u);
                    if (bossBar != null) p.hideBossBar(bossBar);
                    p.setGameMode(GameMode.SURVIVAL);
                    p.teleport(getLobby());
                    checkEnd();
                }
            }
            case "stats", "wins" ->
                    p.sendMessage(MeteorCore.color(PREFIX + "&7You have &a" + getWins(p.getUniqueId()) + " &7RLGL wins!"));
            default -> {
                p.sendMessage(MeteorCore.color("&c&lRED LIGHT, GREEN LIGHT"));
                p.sendMessage(MeteorCore.color("&e/rlgl join | leave | stats"));
                if (p.hasPermission("rlgl.admin")) {
                    p.sendMessage(MeteorCore.color("&c/rlgl setlobby | setstart | setfinish1 | setfinish2"));
                }
            }
        }
        return true;
    }

    private boolean checkAdmin(Player p) {
        if (!p.hasPermission("rlgl.admin")) {
            p.sendMessage(MeteorCore.color("&cNo permission."));
            return false;
        }
        return true;
    }

    private Location getLobby() {
        return lobbyLocation != null ? lobbyLocation : MeteorCore.defaultFallbackWorldSpawn();
    }

    private void updateBossBar(String text, BossBar.Color color) {
        if (bossBar == null) return;
        bossBar.name(MeteorCore.color(text));
        bossBar.color(color);
    }

    private void hideBossBarAll() {
        if (bossBar == null) return;
        for (Player p : Bukkit.getOnlinePlayers()) p.hideBossBar(bossBar);
    }

    private void broadcast(String msg) {
        Bukkit.broadcast(MeteorCore.color(PREFIX + msg));
    }

    private void broadcastTitle(String title, String sub, Sound sound, float pitch) {
        for (UUID u : activePlayers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null) {
                p.showTitle(Title.title(MeteorCore.color(title), MeteorCore.color(sub),
                        Title.Times.times(Duration.ZERO, Duration.ofSeconds(1), Duration.ofMillis(200))));
                p.playSound(p.getLocation(), sound, 1f, pitch);
            }
        }
    }

    public int getWins(UUID u) { return wins.getOrDefault(u, 0); }
    public int getQueueSize() { return queue.size(); }
    public int getPlayingCount() { return activePlayers.size(); }
}
