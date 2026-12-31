package dev.paperstream.murder.config;

import de.empireblocks.updaterapi.config.VersionedUpgrader;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

final class ConfigHistory {

    private static final Pattern MARKER = Pattern.compile("^version:", Pattern.MULTILINE);
    private static final Pattern OLD_MARKER = Pattern.compile("^config-version:", Pattern.MULTILINE);

    private ConfigHistory() {
    }

    // Alle Vorgaben, die bis zur aktuellen Version je ausgeliefert wurden
    static List<YamlConfiguration> shipped(Plugin plugin, String name) {
        List<YamlConfiguration> result = new ArrayList<>();
        String base = name.substring(0, name.length() - ".yml".length());
        try {
            result.add(YamlConfiguration.loadConfiguration(new StringReader(read(plugin, name))));
            for (int version = 1; plugin.getResource(old(base, version)) != null; version++) {
                result.add(YamlConfiguration.loadConfiguration(new StringReader(read(plugin, old(base, version)))));
            }
        } catch (IOException exception) {
            plugin.getLogger().warning("Old defaults of " + name + " are missing: " + exception.getMessage());
        }
        return result;
    }

    private static String old(String base, int version) {
        return "config-history/" + base + "-v" + version + ".yml";
    }

    static void upgrade(Plugin plugin, String name, int current) {
        Path file = plugin.getDataFolder().toPath().resolve(name);
        if (!Files.isRegularFile(file)) {
            return;
        }
        try {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            if (!MARKER.matcher(text).find() && OLD_MARKER.matcher(text).find()) {
                Files.writeString(file, OLD_MARKER.matcher(text).replaceFirst("version:"), StandardCharsets.UTF_8);
            }
            Map<Integer, String> shipped = new TreeMap<>();
            String base = name.substring(0, name.length() - ".yml".length());
            for (int version = 1; version < current; version++) {
                shipped.put(version, read(plugin, old(base, version)));
            }
            shipped.put(current, read(plugin, name));
            VersionedUpgrader.log(VersionedUpgrader.upgrade(file, shipped, true), plugin.getLogger(), name);
        } catch (IOException exception) {
            plugin.getLogger().warning(name + " could not be updated: " + exception.getMessage());
        }
    }

    private static String read(Plugin plugin, String resource) throws IOException {
        try (InputStream stream = plugin.getResource(resource)) {
            if (stream == null) {
                throw new IOException("missing resource " + resource);
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
