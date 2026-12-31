package dev.paperstream.murder.util;

import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Punkte in noch nicht geladenen Welten, sonst gehen sie beim nächsten Speichern verloren
public final class PendingLocations {

    private final Map<String, List<Object>> waiting = new HashMap<>();

    public void clear() {
        waiting.clear();
    }

    public Location read(ConfigurationSection section, String key) {
        Object raw = section.get(key);
        Location location = Locations.fromMap(raw);
        if (location == null) {
            remember(key, raw);
        }
        return location;
    }

    public void readAll(ConfigurationSection section, String key, Collection<Location> target) {
        target.clear();
        for (Object raw : section.getList(key, List.of())) {
            Location location = Locations.fromMap(raw);
            if (location != null) {
                target.add(location);
            } else {
                remember(key, raw);
            }
        }
    }

    private void remember(String key, Object raw) {
        if (Locations.worldName(raw) != null) {
            waiting.computeIfAbsent(key, ignored -> new ArrayList<>())
                    .add(raw instanceof ConfigurationSection section ? section.getValues(false) : raw);
        }
    }

    public Location resolve(String key, Location current) {
        if (current != null) {
            return current;
        }
        List<Location> found = new ArrayList<>();
        resolveAll(key, found);
        return found.isEmpty() ? null : found.get(0);
    }

    public void resolveAll(String key, Collection<Location> target) {
        List<Object> list = waiting.get(key);
        if (list == null) {
            return;
        }
        list.removeIf(raw -> {
            Location location = Locations.fromMap(raw);
            return location != null && target.add(location);
        });
        if (list.isEmpty()) {
            waiting.remove(key);
        }
    }

    public Object toSave(String key, Location location) {
        if (location != null) {
            return Locations.toMap(location);
        }
        List<Object> list = waiting.get(key);
        return list == null ? null : list.get(0);
    }

    public List<Object> toSave(String key, Collection<Location> locations) {
        List<Object> result = new ArrayList<>();
        locations.forEach(location -> result.add(Locations.toMap(location)));
        result.addAll(waiting.getOrDefault(key, List.of()));
        return result;
    }
}
