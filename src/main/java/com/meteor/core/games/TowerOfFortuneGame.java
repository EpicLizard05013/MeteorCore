package com.meteor.core.games;

import com.meteor.core.MeteorCore;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TNTPrimed;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class TowerOfFortuneGame implements CommandExecutor, Listener {

    private static final String PREFIX = "&a&lTOWER &8» ";
    private static final Set<Material> PROTECTED_ARENA_BLOCKS = Set.of(
            Material.AIR, Material.CAVE_AIR, Material.VOID_AIR,
            Material.BEDROCK, Material.BARRIER, Material.BLACK_CONCRETE, Material.GOLD_BLOCK
    );
    private static final Set<Material> ITEM_BLACKLIST = Set.of(
            Material.AIR, Material.BARRIER, Material.COMMAND_BLOCK, Material.CHAIN_COMMAND_BLOCK,
            Material.REPEATING_COMMAND_BLOCK, Material.STRUCTURE_BLOCK, Material.STRUCTURE_VOID,
            Material.LIGHT, Material.DEBUG_STICK, Material.BEDROCK, Material.END_PORTAL,
            Material.NETHER_PORTAL, Material.COMMAND_BLOCK_MINECART, Material.KNOWLEDGE_BOOK,
            Material.JIGSAW, Material.BLACK_CONCRETE, Material.END_PORTAL_FRAME
    );
    private static final List<Material> LEGAL_ITEMS = Arrays.stream(Material.values())
            .filter(m -> m.isItem() && !m.isAir() && !ITEM_BLACKLIST.contains(m))
            .toList();

    private final MeteorCore plugin;
    private final int maxPillars;
    private final int requiredPlayers;
    private final String arenaWorldName;

    private final List<UUID> queue = new ArrayList<>();
    private final Set<UUID> activePlayers = new HashSet<>();
    private final Set<UUID> spectators = new HashSet<>();
    private final Set<UUID> frozenPlayers = new HashSet<>();
    private final Set<UUID> randomItemPlayers = new HashSet<>();
    private final Map<UUID, List<ItemStack>> tempItems = new HashMap<>();
    private final Map<UUID, Integer> wins = new ConcurrentHashMap<>();

    private final Map<Integer, Location> pillars = new HashMap<>();
    private final Map<Integer, Location> portals = new HashMap<>();
    private final Map<Location, Integer> portalBlocks = new HashMap<>();
    private Location lobbyLocation;

    private boolean gameActive = false;
    private boolean countdownActive = false;
    private int startingPlayers = 0;

    private BukkitTask countdownTask;
    private BukkitTask chaosTask;
    private BukkitTask randomItemsTask;

    public TowerOfFortuneGame(MeteorCore plugin) {
        this.plugin = plugin;
        this.maxPillars = plugin.getConfig().getInt("tower.max-pillars", 12);
        this.requiredPlayers = plugin.getConfig().getInt("tower.required-players", 2);
        this.arenaWorldName = plugin.getConfig().getString("tower.world", "tower_of_fortune");
        loadData();
        startGlobalLoops();
    }

    private void loadData() {
        var cfg = plugin.getDataConfig();
        lobbyLocation = cfg.getLocation("tower.lobby");

        ConfigurationSection pillarSec = cfg.getConfigurationSection("tower.pillars");
        if (pillarSec != null) {
            for (String k : pillarSec.getKeys(false)) {
                pillars.put(Integer.parseInt(k), pillarSec.getLocation(k));
            }
        }
        ConfigurationSection portalSec = cfg.getConfigurationSection("tower.portals");
        if (portalSec != null) {
            for (String k : portalSec.getKeys(false)) {
                int num = Integer.parseInt(k);
                Location center = portalSec.getLocation(k);
                if (center != null) {
                    portals.put(num, center);
                    registerPortalCircle(center, num, false);
                }
            }
        }
        ConfigurationSection winSec = cfg.getConfigurationSection("tower.wins");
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
            plugin.getDataConfig().set("tower.wins." + e.getKey(), e.getValue());
        }
        plugin.saveDataConfig();
    }

    public void shutdown() {
        if (countdownTask != null) countdownTask.cancel();
        if (chaosTask != null) chaosTask.cancel();
        if (randomItemsTask != null) randomItemsTask.cancel();
        saveWins();
    }

    private void startGlobalLoops() {
        // Periodic Chaos Events every 20 seconds (400 ticks)
        chaosTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!gameActive) return;
            int event = ThreadLocalRandom.current().nextInt(1, 6);

            switch (event) {
                case 1 -> {
                    broadcast("&e&lCHAOS EVENT: &c&lLIGHTNING STORM!");
                    for (UUID u : activePlayers) {
                        Player p = Bukkit.getPlayer(u);
                        if (p != null) {
                            p.getWorld().strikeLightningEffect(p.getLocation());
                            showTitle(p, "&c⚡ LIGHTNING! ⚡", "", 1500);
                        }
                    }
                }
                case 2 -> {
                    List<Player> list = onlineActivePlayers();
                    if (list.size() >= 2) {
                        broadcast("&e&lCHAOS EVENT: &5&lPLAYER SWAP!");
                        Collections.shuffle(list);
                        Player p1 = list.get(0);
                        Player p2 = list.get(1);
                        Location l1 = p1.getLocation().clone();
                        Location l2 = p2.getLocation().clone();
                        p1.teleport(l2);
                        p2.teleport(l1);
                        showTitle(p1, "&5&lSWAPPED!", "&7Swapped with " + p2.getName() + "!", 2000);
                        showTitle(p2, "&5&lSWAPPED!", "&7Swapped with " + p1.getName() + "!", 2000);
                        p1.playSound(p1.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
                        p2.playSound(p2.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
                    }
                }
                case 3 -> {
                    broadcast("&e&lCHAOS EVENT: &b&lSPEED SURGE!");
                    for (Player p : onlineActivePlayers()) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 160, 2));
                        showTitle(p, "&b⚡ SPEED SURGE ⚡", "", 1500);
                    }
                }
                case 4 -> {
                    broadcast("&e&lCHAOS EVENT: &d&lLOW GRAVITY!");
                    for (Player p : onlineActivePlayers()) {
                        p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, 200, 3));
                        p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 200, 0));
                        showTitle(p, "&d🪂 LOW GRAVITY 🪂", "", 1500);
                    }
                }
                case 5 -> {
                    broadcast("&e&lCHAOS EVENT: &8&lANVIL RAIN!");
                    for (Player p : onlineActivePlayers()) {
                        Location drop = p.getLocation().clone().add(0, 8, 0);
                        p.getWorld().spawnFallingBlock(drop, Material.ANVIL.createBlockData());
                        showTitle(p, "&8&lWATCH OUT ABOVE!", "&cAnvils!", 1500);
                    }
                }
            }
        }, 400L, 400L);

        // Random Items every 5 seconds (100 ticks)
        randomItemsTask = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (UUID u : new HashSet<>(randomItemPlayers)) {
                Player p = Bukkit.getPlayer(u);
                if (p == null || !p.isOnline()) continue;
                if (gameActive && !activePlayers.contains(u)) continue;

                // Remove previous system-given items
                List<ItemStack> prev = tempItems.remove(u);
                if (prev != null) {
                    for (ItemStack old : prev) {
                        p.getInventory().removeItem(old);
                    }
                }

                List<ItemStack> given = new ArrayList<>();
                if (ThreadLocalRandom.current().nextInt(100) < 20) {
                    int special = ThreadLocalRandom.current().nextInt(1, 4);
                    ItemStack item = switch (special) {
                        case 1 -> namedItem(Material.FEATHER, "&a&lLeap Feather", "&7Right-click to launch forward!");
                        case 2 -> namedItem(Material.TNT, "&c&lTNT Cannon", "&7Right-click to shoot TNT!");
                        default -> {
                            ItemStack stick = namedItem(Material.STICK, "&e&lYeet Stick", null);
                            stick.addUnsafeEnchantment(Enchantment.KNOCKBACK, 5);
                            yield stick;
                        }
                    };
                    p.getInventory().addItem(item.clone());
                    given.add(item);
                    p.sendActionBar(MeteorCore.color("&6&l★ SPECIAL CHAOS ITEM RECEIVED!"));
                } else {
                    for (int i = 0; i < 2; i++) {
                        Material mat = LEGAL_ITEMS.get(ThreadLocalRandom.current().nextInt(LEGAL_ITEMS.size()));
                        ItemStack item = new ItemStack(mat, 1);
                        p.getInventory().addItem(item.clone());
                        given.add(item);
                    }
                    p.sendActionBar(MeteorCore.color("&a&l+2 Random Items Received!"));
                }
                tempItems.put(u, given);
                p.playSound(p.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.5f, 1.2f);
            }
        }, 100L, 100L);
    }

    private ItemStack namedItem(Material mat, String name, String loreLine) {
        ItemStack item = new ItemStack(mat, 1);
        ItemMeta meta = item.getItemMeta();
        meta.displayName(MeteorCore.color(name));
        if (loreLine != null) meta.lore(List.of(MeteorCore.color(loreLine)));
        item.setItemMeta(meta);
        return item;
    }

    public void clearTowerArea() {
        World w = Bukkit.getWorld(arenaWorldName);
        if (w == null) return;
        int minX = plugin.getConfig().getInt("tower.clear-bounds.min-x", 150);
        int minY = plugin.getConfig().getInt("tower.clear-bounds.min-y", 127);
        int minZ = plugin.getConfig().getInt("tower.clear-bounds.min-z", -18);
        int maxX = plugin.getConfig().getInt("tower.clear-bounds.max-x", 200);
        int maxY = plugin.getConfig().getInt("tower.clear-bounds.max-y", 240);
        int maxZ = plugin.getConfig().getInt("tower.clear-bounds.max-z", 29);

        for (int x = minX; x <= maxX; x++) {
            for (int y = minY; y <= maxY; y++) {
                for (int z = minZ; z <= maxZ; z++) {
                    Block b = w.getBlockAt(x, y, z);
                    if (!PROTECTED_ARENA_BLOCKS.contains(b.getType())) {
                        b.setType(Material.AIR, false);
                    }
                }
            }
        }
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
                broadcast("&cCountdown cancelled! Not enough players in the queue.");
                countdownActive = false;
                countdownTask.cancel();
                return;
            }
            if (gameActive) {
                countdownActive = false;
                countdownTask.cancel();
                return;
            }

            if (sec[0] == 15 || sec[0] == 10 || (sec[0] <= 5 && sec[0] >= 1)) {
                broadcast("&eGame starting in &a" + sec[0] + " &eseconds! &8(&e" + queue.size() + " &7players in queue&8)");
            }

            if (sec[0] <= 0) {
                countdownActive = false;
                countdownTask.cancel();
                if (queue.size() >= requiredPlayers && !gameActive) {
                    startGame();
                } else {
                    broadcast("&cCountdown finished, but there are not enough players to start.");
                }
                return;
            }
            sec[0]--;
        }, 0L, 20L);
    }

    private void startGame() {
        List<Integer> available = new ArrayList<>(pillars.keySet());
        List<Player> onlineQueue = new ArrayList<>();
        for (UUID u : queue) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) onlineQueue.add(p);
        }

        if (available.size() < onlineQueue.size()) {
            broadcast("&cCannot start: Not enough bedrock pillars configured! (Need at least " + onlineQueue.size() + " pillars)");
            queue.clear();
            return;
        }

        gameActive = true;
        startingPlayers = onlineQueue.size();
        clearTowerArea();
        Collections.shuffle(available);

        for (int i = 0; i < onlineQueue.size(); i++) {
            Player p = onlineQueue.get(i);
            int pillarNum = available.get(i);
            UUID u = p.getUniqueId();

            activePlayers.add(u);
            frozenPlayers.add(u);
            randomItemPlayers.add(u);
            tempItems.remove(u);

            p.setGameMode(GameMode.SURVIVAL);
            p.teleport(pillars.get(pillarNum));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                p.getInventory().clear();
                p.getInventory().setArmorContents(null);
            }, 5L);

            p.sendMessage(MeteorCore.color(PREFIX + "&a&lTeleported to Pillar #" + pillarNum + "! &eGet ready..."));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
        }
        queue.clear();

        // Title countdown sequence (3, 2, 1, GO!)
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&c&l3", "&eGet ready to fight!", Sound.BLOCK_NOTE_BLOCK_PLING, 1.0f), 20L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&e&l2", "&ePrepare your items!", Sound.BLOCK_NOTE_BLOCK_PLING, 1.2f), 40L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> broadcastTitle("&a&l1", "&eCHAOS INCOMING!", Sound.BLOCK_NOTE_BLOCK_PLING, 1.5f), 60L);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            broadcastTitle("&6&lGO!", "&aSlow Falling & Random Chaos Active!", Sound.ENTITY_PLAYER_LEVELUP, 1.0f);
            frozenPlayers.clear();
            for (Player p : onlineActivePlayers()) {
                p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0));
            }
        }, 80L);
    }

    private void endGame() {
        gameActive = false;
        startingPlayers = 0;
        countdownActive = false;
        if (countdownTask != null) countdownTask.cancel();

        Set<UUID> toReset = new HashSet<>(activePlayers);
        toReset.addAll(spectators);

        for (UUID u : toReset) {
            cleanupPlayerFlags(u);
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) {
                p.setGameMode(GameMode.SURVIVAL);
                p.getInventory().clear();
                p.getInventory().setArmorContents(null);
                p.teleport(getLobby());
            }
        }
        activePlayers.clear();
        spectators.clear();
        clearTowerArea();

        World w = Bukkit.getWorld(arenaWorldName);
        if (w != null) {
            for (Entity e : w.getEntities()) {
                if (!(e instanceof Player)) e.remove();
            }
        }
    }

    private void checkGameEnd() {
        int activeCount = activePlayers.size();
        if (activeCount <= 0) {
            endGame();
        } else if (startingPlayers <= 2) {
            if (activeCount < 2) {
                broadcast("&cA player left/died in a 2-player game. Ending Tower of Fortune...");
                endGame();
            }
        } else if (activeCount == 1) {
            UUID winId = activePlayers.iterator().next();
            Player winner = Bukkit.getPlayer(winId);
            if (winner != null) {
                broadcast("&f" + winner.getName() + " &7is the last player standing and won the &a&lTower of Fortune&7!");
                showTitle(winner, "&a&lVICTORY!", "&7You survived the chaos!", 4000);
                winner.playSound(winner.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
                wins.merge(winId, 1, Integer::sum);
                saveWins();
            }
            endGame();
        }
    }

    private void cleanupPlayerFlags(UUID u) {
        activePlayers.remove(u);
        spectators.remove(u);
        frozenPlayers.remove(u);
        randomItemPlayers.remove(u);
        tempItems.remove(u);
    }

    private void registerPortalCircle(Location center, int num, boolean placeBlocks) {
        World w = center.getWorld();
        if (w == null) return;
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x * x + z * z <= 5) {
                    Location bLoc = new Location(w, cx + x, cy, cz + z);
                    if (placeBlocks) bLoc.getBlock().setType(Material.BLACK_CONCRETE);
                    portalBlocks.put(bLoc, num);
                }
            }
        }
    }

    private void unregisterPortalCircle(Location center) {
        World w = center.getWorld();
        if (w == null) return;
        int cx = center.getBlockX(), cy = center.getBlockY(), cz = center.getBlockZ();
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                if (x * x + z * z <= 5) {
                    portalBlocks.remove(new Location(w, cx + x, cy, cz + z));
                }
            }
        }
    }

    // --- Events ---

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        if (frozenPlayers.contains(p.getUniqueId())) {
            if (event.hasChangedPosition()) {
                event.setTo(event.getFrom());
            }
            return;
        }

        Block below = p.getLocation().subtract(0, 1, 0).getBlock();

        // Portal pad check
        if (below.getType() == Material.BLACK_CONCRETE) {
            Integer portalNum = portalBlocks.get(below.getLocation());
            if (portalNum != null) {
                Location target = pillars.get(portalNum);
                if (target != null) {
                    p.teleport(target.clone().add(0, 10, 0));
                    p.addPotionEffect(new PotionEffect(PotionEffectType.SLOW_FALLING, 100, 0));
                    p.sendMessage(MeteorCore.color(PREFIX + "&aTeleported through Portal #" + portalNum + "!"));
                    p.playSound(p.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
                } else {
                    p.sendMessage(MeteorCore.color(PREFIX + "&cPillar #" + portalNum + " destination is not set! Run /tower grid."));
                }
            }
        }

        // Win check (Gold block on top of pillar)
        if (below.getType() == Material.GOLD_BLOCK && activePlayers.contains(p.getUniqueId())) {
            UUID u = p.getUniqueId();
            cleanupPlayerFlags(u);
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            wins.merge(u, 1, Integer::sum);
            saveWins();
            p.teleport(getLobby());
            broadcast("&f" + p.getName() + " &7reached the top of their pillar and won the &a&lTower of Fortune&7!");
            p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
            endGame();
        }
    }

    @EventHandler
    public void onExplode(EntityExplodeEvent event) {
        event.blockList().removeIf(b -> portalBlocks.containsKey(b.getLocation()));
    }

    @EventHandler
    public void onPortalPlace(BlockPlaceEvent event) {
        if (event.getBlockPlaced().getType() != Material.BLACK_CONCRETE) return;
        ItemMeta meta = event.getItemInHand().getItemMeta();
        if (meta == null || meta.displayName() == null) return;
        String name = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
        if (!name.contains("Tower Teleporter #")) return;

        try {
            int num = Integer.parseInt(name.replace("Tower Teleporter #", "").trim());
            Location center = event.getBlockPlaced().getLocation();
            portals.put(num, center);
            plugin.getDataConfig().set("tower.portals." + num, center);
            plugin.saveDataConfig();
            registerPortalCircle(center, num, true);
            event.getPlayer().sendMessage(MeteorCore.color(PREFIX + "&aPortal #" + num + " placed! Generated 5x5 circular teleporter platform."));
            event.getPlayer().playSound(event.getPlayer().getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 1f, 1f);
        } catch (NumberFormatException ignored) {}
    }

    @EventHandler
    public void onPortalBreak(BlockBreakEvent event) {
        if (event.getBlock().getType() != Material.BLACK_CONCRETE) return;
        Location loc = event.getBlock().getLocation();
        Integer num = portalBlocks.get(loc);
        if (num == null) return;

        Player p = event.getPlayer();
        if (!p.hasPermission("tower.admin")) {
            event.setCancelled(true);
            p.sendMessage(MeteorCore.color("&cYou cannot break tower portal blocks!"));
            return;
        }
        p.sendMessage(MeteorCore.color(PREFIX + "&eAdmin override: Portal platform broken and unlinked from Pillar #" + num + "."));
        Location center = portals.remove(num);
        if (center != null) {
            unregisterPortalCircle(center);
            plugin.getDataConfig().set("tower.portals." + num, null);
            plugin.saveDataConfig();
        } else {
            portalBlocks.remove(loc);
        }
    }

    @EventHandler
    public void onChaosItemUse(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_AIR && event.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        ItemStack tool = event.getItem();
        if (tool == null || !tool.hasItemMeta() || tool.getItemMeta().displayName() == null) return;
        String plain = PlainTextComponentSerializer.plainText().serialize(tool.getItemMeta().displayName());
        Player p = event.getPlayer();

        if (tool.getType() == Material.FEATHER && plain.equals("Leap Feather")) {
            event.setCancelled(true);
            tool.setAmount(tool.getAmount() - 1);
            Vector v = p.getLocation().getDirection().normalize().multiply(1.6).add(new Vector(0, 0.8, 0));
            p.setVelocity(v);
            p.playSound(p.getLocation(), Sound.ENTITY_WIND_CHARGE_WIND_BURST, 1f, 1f);
        } else if (tool.getType() == Material.TNT && plain.equals("TNT Cannon")) {
            event.setCancelled(true);
            tool.setAmount(tool.getAmount() - 1);
            TNTPrimed tnt = p.getWorld().spawn(p.getLocation().add(0, 1, 0), TNTPrimed.class);
            tnt.setVelocity(p.getLocation().getDirection().normalize().multiply(1.6).add(new Vector(0, 0.4, 0)));
            p.playSound(p.getLocation(), Sound.ENTITY_TNT_PRIMED, 1f, 1f);
            p.playSound(p.getLocation(), Sound.ENTITY_ARROW_SHOOT, 1f, 0.6f);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID u = p.getUniqueId();
        queue.remove(u);
        if (activePlayers.contains(u) || spectators.contains(u)) {
            cleanupPlayerFlags(u);
            p.setGameMode(GameMode.SURVIVAL);
            p.getInventory().clear();
            p.getInventory().setArmorContents(null);
            Bukkit.broadcast(MeteorCore.color("&c" + p.getName() + " left the game."));
            checkGameEnd();
        }
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        Player victim = event.getEntity();
        UUID u = victim.getUniqueId();
        if (!activePlayers.contains(u)) return;

        event.deathMessage(null);
        event.getDrops().clear();
        activePlayers.remove(u);
        frozenPlayers.remove(u);
        randomItemPlayers.remove(u);
        tempItems.remove(u);
        spectators.add(u);

        Bukkit.broadcast(MeteorCore.color(PREFIX + "&c" + victim.getName() + " died and is now spectating!"));
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            victim.spigot().respawn();
            victim.setGameMode(GameMode.SPECTATOR);
            List<Player> targets = onlineActivePlayers();
            if (!targets.isEmpty()) {
                Player t = targets.get(ThreadLocalRandom.current().nextInt(targets.size()));
                victim.teleport(t);
                victim.sendMessage(MeteorCore.color(PREFIX + "&7You are now spectating &e" + t.getName() + "&7!"));
            } else {
                victim.teleport(getLobby());
            }
            checkGameEnd();
        }, 1L);
    }

    // --- Commands (/tower & /randomitems) ---

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command,
                             @NotNull String label, @NotNull String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Players only.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("randomitems")) {
            UUID u = player.getUniqueId();
            boolean enable = args.length > 0
                    ? (args[0].equalsIgnoreCase("on") || args[0].equalsIgnoreCase("start"))
                    : !randomItemPlayers.contains(u);
            if (args.length > 0 && (args[0].equalsIgnoreCase("off") || args[0].equalsIgnoreCase("stop"))) enable = false;

            if (enable) {
                randomItemPlayers.add(u);
                player.sendMessage(MeteorCore.color("&a&l[!] &7Random item generator toggled &aON&7!"));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
            } else {
                randomItemPlayers.remove(u);
                player.sendMessage(MeteorCore.color("&c&l[!] &7Random item generator toggled &cOFF&7."));
                player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, 1f);
            }
            return true;
        }

        String sub = args.length > 0 ? args[0].toLowerCase() : "";
        switch (sub) {
            case "setlobby" -> {
                if (!checkAdmin(player)) return true;
                lobbyLocation = player.getLocation();
                plugin.getDataConfig().set("tower.lobby", lobbyLocation);
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&7Main lobby/reset location saved!"));
            }
            case "grid", "circle", "buildgrid" -> {
                if (!checkAdmin(player)) return true;
                int amount = args.length > 1 ? Math.min(parseInt(args[1], maxPillars), maxPillars) : maxPillars;
                double radius = args.length > 2 ? parseDouble(args[2], 25.0) : 25.0;
                int height = 10;

                Location start = player.getLocation();
                World w = start.getWorld();
                int sx = start.getBlockX(), sy = start.getBlockY(), sz = start.getBlockZ();

                for (int i = 1; i <= maxPillars; i++) {
                    pillars.remove(i);
                    Location oldP = portals.remove(i);
                    if (oldP != null) unregisterPortalCircle(oldP);
                    plugin.getDataConfig().set("tower.pillars." + i, null);
                    plugin.getDataConfig().set("tower.portals." + i, null);
                }

                for (int i = 1; i <= amount; i++) {
                    double angle = Math.toRadians((360.0 / amount) * (i - 1));
                    int px = (int) Math.round(sx + radius * Math.cos(angle));
                    int pz = (int) Math.round(sz + radius * Math.sin(angle));

                    Location portalCenter = new Location(w, px, sy, pz);
                    portals.put(i, portalCenter);
                    plugin.getDataConfig().set("tower.portals." + i, portalCenter);
                    registerPortalCircle(portalCenter, i, true);

                    for (int yOff = 1; yOff < height; yOff++) {
                        w.getBlockAt(px, sy + yOff, pz).setType(Material.BEDROCK);
                    }
                    w.getBlockAt(px, sy + height, pz).setType(Material.GOLD_BLOCK);

                    Location pillarLoc = new Location(w, px + 0.5, sy + height + 1, pz + 0.5);
                    pillars.put(i, pillarLoc);
                    plugin.getDataConfig().set("tower.pillars." + i, pillarLoc);
                }
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&aGenerated a circle of " + amount + " Bedrock Pillars with 5x5 Portal Pads!"));
                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1f, 1f);
            }
            case "tp", "teleport" -> {
                if (!checkAdmin(player)) return true;
                int num = args.length > 1 ? parseInt(args[1], -1) : -1;
                if (num < 1 || num > maxPillars || !pillars.containsKey(num)) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cInvalid or unset pillar # (1-" + maxPillars + ")."));
                    return true;
                }
                player.teleport(pillars.get(num));
                player.sendMessage(MeteorCore.color(PREFIX + "&aTeleported to Pillar #" + num + "!"));
                player.playSound(player.getLocation(), Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 1f);
            }
            case "set", "setpillar" -> {
                if (!checkAdmin(player)) return true;
                int num = args.length > 1 ? parseInt(args[1], -1) : -1;
                if (num < 1 || num > maxPillars) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cUsage: /tower set <1-" + maxPillars + ">"));
                    return true;
                }
                pillars.put(num, player.getLocation());
                plugin.getDataConfig().set("tower.pillars." + num, player.getLocation());
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&7Bedrock Pillar spawn &e#" + num + " &7saved!"));
            }
            case "remove", "delpillar" -> {
                if (!checkAdmin(player)) return true;
                int num = args.length > 1 ? parseInt(args[1], -1) : -1;
                if (num < 1 || num > maxPillars) return true;
                pillars.remove(num);
                plugin.getDataConfig().set("tower.pillars." + num, null);
                plugin.saveDataConfig();
                player.sendMessage(MeteorCore.color(PREFIX + "&7Bedrock Pillar spawn &e#" + num + " &7removed!"));
            }
            case "end_portal", "portal" -> {
                if (!checkAdmin(player)) return true;
                if (args.length > 2 && args[1].equalsIgnoreCase("remove")) {
                    int num = parseInt(args[2], -1);
                    Location old = portals.remove(num);
                    if (old != null) {
                        unregisterPortalCircle(old);
                        plugin.getDataConfig().set("tower.portals." + num, null);
                        plugin.saveDataConfig();
                        player.sendMessage(MeteorCore.color(PREFIX + "&7Portal #" + num + " unlinked!"));
                    }
                    return true;
                }
                int num = args.length > 1 ? parseInt(args[1], -1) : -1;
                if (num < 1 || num > maxPillars) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cUsage: /tower end_portal <1-" + maxPillars + ">"));
                    return true;
                }
                player.getInventory().addItem(namedItem(Material.BLACK_CONCRETE,
                        "&8&lTower Teleporter #" + num,
                        "&7Place this block down to generate 5x5 circular portal #" + num + "!"));
                player.sendMessage(MeteorCore.color(PREFIX + "&7Given 1 &8&lTower Teleporter #" + num + "&7!"));
            }
            case "start", "join" -> {
                if (gameActive) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cA game is already in progress!"));
                    return true;
                }
                if (queue.contains(player.getUniqueId())) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cAlready in queue! (" + queue.size() + "/" + requiredPlayers + ")"));
                    return true;
                }
                queue.add(player.getUniqueId());
                broadcast("&e" + player.getName() + " &7joined the queue! &8(&a" + queue.size() + "&8/&a" + requiredPlayers + "&8)");
                checkQueue();
            }
            case "leave", "quit" -> {
                UUID u = player.getUniqueId();
                if (queue.remove(u)) {
                    player.sendMessage(MeteorCore.color(PREFIX + "&7You left the queue."));
                    return true;
                }
                if (activePlayers.contains(u) || spectators.contains(u)) {
                    cleanupPlayerFlags(u);
                    player.setGameMode(GameMode.SURVIVAL);
                    player.getInventory().clear();
                    player.getInventory().setArmorContents(null);
                    player.teleport(getLobby());
                    player.sendMessage(MeteorCore.color(PREFIX + "&7You left the Tower of Fortune."));
                    checkGameEnd();
                } else {
                    player.sendMessage(MeteorCore.color(PREFIX + "&cYou are not currently queued or playing!"));
                }
            }
            case "stats", "wins" ->
                    player.sendMessage(MeteorCore.color(PREFIX + "&7You have &a" + getWins(player.getUniqueId()) + " &7Tower of Fortune wins!"));
            default -> {
                player.sendMessage(MeteorCore.color("&8&m---------------------------------------"));
                player.sendMessage(MeteorCore.color("&a&lTOWER OF FORTUNE COMMANDS"));
                player.sendMessage(MeteorCore.color("&e/tower join &7- Join the queue"));
                player.sendMessage(MeteorCore.color("&e/tower leave &7- Quit queue or current run"));
                player.sendMessage(MeteorCore.color("&e/tower stats &7- Check your total wins"));
                if (player.hasPermission("tower.admin")) {
                    player.sendMessage(MeteorCore.color("&c/tower grid [amount] [radius] &7- Build circular pillars & portals"));
                    player.sendMessage(MeteorCore.color("&c/tower setlobby | set <1-12> | tp <1-12> | end_portal <1-12>"));
                }
                player.sendMessage(MeteorCore.color("&8&m---------------------------------------"));
            }
        }
        return true;
    }

    // --- Helpers ---

    private boolean checkAdmin(Player p) {
        if (!p.hasPermission("tower.admin")) {
            p.sendMessage(MeteorCore.color("&cNo permission."));
            return false;
        }
        return true;
    }

    private Location getLobby() {
        return lobbyLocation != null ? lobbyLocation : MeteorCore.defaultFallbackWorldSpawn();
    }

    private List<Player> onlineActivePlayers() {
        List<Player> list = new ArrayList<>();
        for (UUID u : activePlayers) {
            Player p = Bukkit.getPlayer(u);
            if (p != null && p.isOnline()) list.add(p);
        }
        return list;
    }

    private void broadcast(String msg) {
        Bukkit.broadcast(MeteorCore.color(PREFIX + msg));
    }

    private void showTitle(Player p, String title, String sub, long stayMs) {
        p.showTitle(Title.title(MeteorCore.color(title), MeteorCore.color(sub),
                Title.Times.times(Duration.ZERO, Duration.ofMillis(stayMs), Duration.ofMillis(250))));
    }

    private void broadcastTitle(String title, String sub, Sound sound, float pitch) {
        for (Player p : Bukkit.getOnlinePlayers()) {
            showTitle(p, title, sub, 1000);
            p.playSound(p.getLocation(), sound, 1f, pitch);
        }
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return def; }
    }

    private double parseDouble(String s, double def) {
        try { return Double.parseDouble(s); } catch (NumberFormatException e) { return def; }
    }

    public int getWins(UUID u) { return wins.getOrDefault(u, 0); }
    public int getQueueSize() { return queue.size(); }
    public int getPlayingCount() { return activePlayers.size(); }
}
