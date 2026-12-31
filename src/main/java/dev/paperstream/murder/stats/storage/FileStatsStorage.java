package dev.paperstream.murder.stats.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public final class FileStatsStorage implements StatsStorage {

    private final File file;
    private final YamlConfiguration config = new YamlConfiguration();

    public FileStatsStorage(File file) {
        this.file = file;
    }

    @Override
    public String name() {
        return "FILE";
    }

    @Override
    public boolean shared() {
        return false;
    }

    @Override
    public synchronized Map<UUID, ConfigurationSection> loadAll() throws Exception {
        Map<UUID, ConfigurationSection> out = new HashMap<>();
        if (!file.isFile()) {
            return out;
        }
        config.load(file);
        ConfigurationSection root = config.getConfigurationSection("players");
        if (root == null) {
            return out;
        }
        for (String key : root.getKeys(false)) {
            ConfigurationSection section = root.getConfigurationSection(key);
            try {
                if (section != null) {
                    out.put(UUID.fromString(key), section);
                }
            } catch (IllegalArgumentException ignored) {
                // Kaputter Eintrag, der Rest soll trotzdem laden
            }
        }
        return out;
    }

    @Override
    public synchronized ConfigurationSection load(UUID uuid) {
        return config.getConfigurationSection("players." + uuid);
    }

    @Override
    public synchronized void save(Map<UUID, ConfigurationSection> players) throws Exception {
        for (Map.Entry<UUID, ConfigurationSection> entry : players.entrySet()) {
            ConfigurationSection target = config.createSection("players." + entry.getKey());
            ConfigurationSection source = entry.getValue();
            for (String key : source.getKeys(true)) {
                if (!source.isConfigurationSection(key)) {
                    target.set(key, source.get(key));
                }
            }
        }
        Path path = file.toPath();
        Files.createDirectories(path.getParent());
        Path temporary = path.resolveSibling(file.getName() + ".tmp");
        Files.writeString(temporary, config.saveToString(), StandardCharsets.UTF_8);
        Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
    }

    @Override
    public void close() {
    }
}
