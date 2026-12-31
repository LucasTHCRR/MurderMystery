package dev.paperstream.murder.stats.storage;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Map;
import java.util.UUID;

public interface StatsStorage {

    String name();

    boolean shared();

    Map<UUID, ConfigurationSection> loadAll() throws Exception;

    ConfigurationSection load(UUID uuid) throws Exception;

    void save(Map<UUID, ConfigurationSection> players) throws Exception;

    void close();
}
