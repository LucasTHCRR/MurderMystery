package dev.paperstream.murder.stats;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import dev.paperstream.murder.game.GamePlayer;
import dev.paperstream.murder.game.WinChecker;
import dev.paperstream.murder.stats.storage.FileStatsStorage;
import dev.paperstream.murder.stats.storage.MySqlStatsStorage;
import dev.paperstream.murder.stats.storage.StatsStorage;
import dev.paperstream.murder.util.Registries;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public final class StatsManager {

    private final MurderPlugin plugin;
    private final Map<UUID, PlayerStats> cache = new HashMap<>();
    private final Leaderboard leaderboard;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "MurderMystery-Stats");
        thread.setDaemon(true);
        return thread;
    });
    private StatsStorage storage;

    public StatsManager(MurderPlugin plugin) {
        this.plugin = plugin;
        this.leaderboard = new Leaderboard(this);
    }

    public Leaderboard leaderboard() {
        return leaderboard;
    }

    public void load() {
        cache.clear();
        File file = new File(plugin.getDataFolder(), "stats.yml");
        if ("MYSQL".equalsIgnoreCase(plugin.settings().getString(null, "stats.storage", "FILE"))) {
            try {
                storage = new MySqlStatsStorage(plugin.settings().section("stats.mysql"));
                fill(storage.loadAll());
                if (cache.isEmpty() && file.isFile()) {
                    fill(new FileStatsStorage(file).loadAll());
                    cache.values().forEach(PlayerStats::markDirty);
                    plugin.getLogger().info("Copied " + cache.size() + " players from stats.yml into MySQL.");
                    saveAsync();
                }
                plugin.getLogger().info("Stats are stored in MySQL.");
                return;
            } catch (Exception exception) {
                plugin.getLogger().severe("MySQL is not reachable, using stats.yml until the next restart: "
                        + exception.getMessage());
                if (storage != null) {
                    storage.close();
                }
                cache.clear();
            }
        }
        storage = new FileStatsStorage(file);
        try {
            fill(storage.loadAll());
        } catch (Exception exception) {
            File copy = new File(plugin.getDataFolder(), "stats.yml.broken-" + System.currentTimeMillis());
            plugin.getLogger().severe("stats.yml could not be read, it is kept as " + copy.getName() + ": "
                    + exception.getMessage());
            if (!file.renameTo(copy)) {
                plugin.getLogger().severe("stats.yml could not be renamed.");
            }
        }
    }

    private void fill(Map<UUID, ConfigurationSection> players) {
        players.forEach((uuid, section) -> cache.put(uuid, PlayerStats.load(uuid, section)));
    }

    // Der Schnappschuss entsteht im Hauptthread, geschrieben wird im eigenen Thread
    public void saveAsync() {
        Map<UUID, ConfigurationSection> changed = new HashMap<>();
        for (PlayerStats stats : cache.values()) {
            if (stats.dirty()) {
                ConfigurationSection section = new MemoryConfiguration();
                stats.save(section);
                changed.put(stats.uuid(), section);
            }
        }
        if (changed.isEmpty() || writer.isShutdown()) {
            return;
        }
        writer.execute(() -> {
            try {
                storage.save(changed);
            } catch (Exception exception) {
                plugin.getLogger().warning("Stats could not be saved, trying again later: " + exception.getMessage());
                if (plugin.isEnabled()) {
                    plugin.getServer().getScheduler().runTask(plugin, () -> changed.keySet().forEach(uuid -> {
                        PlayerStats stats = cache.get(uuid);
                        if (stats != null) {
                            stats.markDirty();
                        }
                    }));
                }
            }
        });
    }

    public void autosave() {
        saveAsync();
        if (storage.shared()) {
            writer.execute(() -> {
                try {
                    Map<UUID, ConfigurationSection> players = storage.loadAll();
                    plugin.getServer().getScheduler().runTask(plugin, () -> players.forEach((uuid, section) -> {
                        if (plugin.getServer().getPlayer(uuid) == null) {
                            replace(uuid, section);
                        }
                    }));
                } catch (Exception exception) {
                    plugin.getLogger().warning("Stats could not be refreshed: " + exception.getMessage());
                }
            });
        }
    }

    private void replace(UUID uuid, ConfigurationSection section) {
        PlayerStats current = cache.get(uuid);
        if (current == null || !current.dirty()) {
            cache.put(uuid, PlayerStats.load(uuid, section));
        }
    }

    public void onJoin(Player player) {
        if (!storage.shared()) {
            touchName(player);
            return;
        }
        UUID uuid = player.getUniqueId();
        // Der vorherige Server speichert erst beim Verlassen, darum kurz warten
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> writer.execute(() -> {
            try {
                ConfigurationSection section = storage.load(uuid);
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (section != null) {
                        replace(uuid, section);
                    }
                    if (player.isOnline()) {
                        touchName(player);
                    }
                });
            } catch (Exception exception) {
                plugin.getLogger().warning("Stats of " + player.getName() + " could not be loaded: "
                        + exception.getMessage());
            }
        }), 20L);
    }

    public void onQuit() {
        if (storage.shared()) {
            saveAsync();
        }
    }

    public void close() {
        saveAsync();
        writer.shutdown();
        try {
            if (!writer.awaitTermination(15, TimeUnit.SECONDS)) {
                plugin.getLogger().severe("Stats were still being saved at shutdown.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        storage.close();
    }

    public PlayerStats get(UUID uuid) {
        return cache.computeIfAbsent(uuid, key -> {
            var offline = plugin.getServer().getOfflinePlayer(key);
            return new PlayerStats(key, offline.getName() == null ? "?" : offline.getName());
        });
    }

    public Collection<PlayerStats> all() {
        return cache.values();
    }

    public void touchName(Player player) {
        get(player.getUniqueId()).name(player.getName());
    }

    public void addKill(UUID uuid) {
        get(uuid).addKill();
    }

    public void addGold(UUID uuid, int amount) {
        get(uuid).addGold(amount);
    }

    public void addBow(UUID uuid) {
        get(uuid).addBow();
    }

    public void onRoundEnd(Arena arena, WinChecker.Result result) {
        if (!plugin.settings().feature("stats")) {
            return;
        }
        long seconds = (System.currentTimeMillis() - arena.roundStart()) / 1000L;
        for (GamePlayer participant : arena.participants()) {
            if (participant.spectator() || participant.role() == null) {
                continue;
            }
            PlayerStats stats = get(participant.uuid());
            stats.addGame();
            stats.addPlaytime(seconds);
            boolean won = WinChecker.won(arena, participant, result);
            if (won) {
                stats.addWin();
                stats.addRoleWin(participant.role().name());
                if (participant.hero()) {
                    stats.addHero();
                }
            } else {
                stats.addLoss();
            }
        }
        saveAsync();
    }

    public Material equippedMaterial(UUID uuid, String category) {
        if (!plugin.settings().feature("cosmetics")) {
            return null;
        }
        String id = get(uuid).equipped(category);
        if (id == null) {
            return null;
        }
        ConfigurationSection item = plugin.configs().cosmetics()
                .getConfigurationSection("categories." + category + ".items." + id);
        if (item == null) {
            return null;
        }
        return Registries.material(item.getString("material"));
    }

    public void playDeathEffect(UUID uuid, Location location) {
        if (!plugin.settings().feature("cosmetics") || location.getWorld() == null) {
            return;
        }
        String id = get(uuid).equipped("death");
        if (id == null) {
            return;
        }
        ConfigurationSection item = plugin.configs().cosmetics()
                .getConfigurationSection("categories.death.items." + id);
        if (item == null) {
            return;
        }
        String effect = item.getString("effect", "NONE");
        switch (effect.toUpperCase(java.util.Locale.ROOT)) {
            case "LIGHTNING" -> location.getWorld().strikeLightningEffect(location);
            case "EXPLOSION" -> location.getWorld().spawnParticle(Particle.EXPLOSION, location, 3);
            case "SOUL" -> location.getWorld().spawnParticle(Particle.SOUL, location.clone().add(0, 1, 0),
                    30, 0.3, 0.6, 0.3, 0.02);
            default -> {
            }
        }
    }
}
