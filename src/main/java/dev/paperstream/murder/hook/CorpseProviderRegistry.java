package dev.paperstream.murder.hook;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import dev.paperstream.murder.game.GamePlayer;
import dev.paperstream.murder.hook.corpse.CorpseRebornProvider;
import dev.paperstream.murder.hook.corpse.InternalCorpseProvider;
import dev.paperstream.murder.util.Registries;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class CorpseProviderRegistry {

    private final MurderPlugin plugin;
    private final Map<String, CorpseProvider> providers = new LinkedHashMap<>();
    private final Map<String, List<Object>> roundCorpses = new java.util.HashMap<>();
    private final Map<java.util.UUID, Loot> loot = new java.util.HashMap<>();
    private CorpseProvider active;

    private record Loot(String arena, int gold) {
    }

    public CorpseProviderRegistry(MurderPlugin plugin) {
        this.plugin = plugin;
        providers.put("CORPSEREBORN", new CorpseRebornProvider(plugin));
        providers.put("INTERNAL", new InternalCorpseProvider(plugin));
    }

    public void detect() {
        String configured = plugin.settings().getString(null, "corpses.provider", "AUTO");
        if (!"AUTO".equalsIgnoreCase(configured)) {
            CorpseProvider provider = providers.get(configured.toUpperCase(Locale.ROOT));
            if (provider != null && provider.isAvailable()) {
                active = provider;
                plugin.getLogger().info("Corpse provider: " + provider.name());
                return;
            }
            plugin.getLogger().warning("Corpse provider " + configured
                    + " is not available - falling back to the internal one.");
        } else {
            for (String name : plugin.settings().getStringList(null, "corpses.provider-priority")) {
                CorpseProvider provider = providers.get(name.toUpperCase(Locale.ROOT));
                if (provider != null && provider.isAvailable()) {
                    active = provider;
                    plugin.getLogger().info("Corpse provider: " + provider.name());
                    return;
                }
            }
        }
        active = providers.get("INTERNAL");
    }

    public CorpseProvider active() {
        if (active == null) {
            detect();
        }
        return active;
    }

    public CorpseProvider provider(String name) {
        return name == null ? null : providers.get(name.toUpperCase(Locale.ROOT));
    }

    public boolean switchTo(String name) {
        CorpseProvider provider = provider(name);
        if (provider == null || !provider.isAvailable()) {
            return false;
        }
        active = provider;
        return true;
    }

    public Map<String, CorpseProvider> providers() {
        return providers;
    }

    public String names() {
        return String.join(", ", providers.keySet());
    }

    public void spawn(Arena arena, GamePlayer victim, Location location) {
        if (!plugin.settings().getBoolean(arena, "corpses.enabled", true)) {
            return;
        }
        Player player = victim.player();
        bloodAndSound(arena, location);
        if (player == null) {
            return;
        }
        int seconds = plugin.settings().getInt(arena, "corpses.seconds", 30);
        try {
            Object handle = active().spawn(player, location, seconds);
            if (handle != null) {
                roundCorpses.computeIfAbsent(arena.name(), key -> new ArrayList<>()).add(handle);
            }
            if (handle instanceof org.bukkit.entity.Entity body && victim.gold() > 0
                    && plugin.settings().getBoolean(arena, "corpses.lootable", false)) {
                loot.put(body.getUniqueId(), new Loot(arena.name(), victim.gold()));
            }
            text(arena, victim, location, seconds);
        } catch (Throwable throwable) {
            plugin.getLogger().warning("Corpse could not be spawned: " + throwable.getMessage());
        }
    }

    private void bloodAndSound(Arena arena, Location location) {
        if (location.getWorld() == null) {
            return;
        }
        if (plugin.settings().getBoolean(arena, "corpses.blood.enabled", true)) {
            Particle particle = Registries.particle(
                    plugin.settings().getString(arena, "corpses.blood.particle", "DUST"));
            int amount = plugin.settings().getInt(arena, "corpses.blood.amount", 30);
            if (particle == Particle.DUST) {
                Color color = Registries.color(
                        plugin.settings().getString(arena, "corpses.blood.color", "#8B0000"));
                location.getWorld().spawnParticle(Particle.DUST, location.clone().add(0, 1, 0),
                        amount, 0.3, 0.5, 0.3,
                        new Particle.DustOptions(color == null ? Color.RED : color, 1.2F));
            } else if (particle != null) {
                location.getWorld().spawnParticle(particle, location.clone().add(0, 1, 0),
                        amount, 0.3, 0.5, 0.3, 0);
            }
        }
        if (plugin.settings().getBoolean(arena, "corpses.sound.enabled", true)) {
            var sound = Registries.sound(
                    plugin.settings().getString(arena, "corpses.sound.name", "ENTITY_PLAYER_BIG_FALL"));
            if (sound != null) {
                location.getWorld().playSound(location, sound,
                        (float) plugin.settings().getDouble(arena, "corpses.sound.volume", 1.0),
                        (float) plugin.settings().getDouble(arena, "corpses.sound.pitch", 0.8));
            }
        }
    }

    private final Map<String, List<org.bukkit.entity.TextDisplay>> words = new java.util.HashMap<>();

    public boolean loot(Arena arena, GamePlayer participant, Player player, java.util.UUID corpse) {
        Loot found = loot.get(corpse);
        if (found == null || !found.arena().equals(arena.name()) || !participant.alive() || participant.spectator()) {
            return false;
        }
        loot.remove(corpse);
        plugin.msg().send(player, "corpse-looted", dev.paperstream.murder.util.Ph.of("amount", found.gold()));
        arena.gold().give(participant, player, found.gold());
        return true;
    }

    private List<String> label(Arena arena, GamePlayer victim) {
        List<String> lines = new ArrayList<>();
        if (plugin.settings().getBoolean(arena, "corpses.show-name", false)) {
            lines.add(plugin.settings().getBoolean(arena, "nametags.hide-on-corpse", true)
                    ? plugin.settings().getString(arena, "corpses.name", "&8x")
                    : plugin.msg().rawString("npc-corpse-name").replace("%player%", victim.name()));
        }
        if (victim.role() != null && plugin.settings().getBoolean(arena, "corpses.show-role", false)) {
            lines.add(plugin.msg().rawString(victim.role().messageKey()));
        }
        return lines;
    }

    private void text(Arena arena, GamePlayer victim, Location location, int seconds) {
        List<String> lines = label(arena, victim);
        String said = plugin.settings().getBoolean(arena, "corpses.last-words.enabled", true)
                ? plugin.chat().lastWords(victim.uuid(), arena.roundStart()) : null;
        if (said != null && !said.isBlank()) {
            lines.addAll(lastWords(arena, victim, said));
        }
        if (!lines.isEmpty()) {
            show(arena, String.join("\n", lines), location, seconds);
        }
    }

    private List<String> lastWords(Arena arena, GamePlayer victim, String text) {
        int max = plugin.settings().getInt(arena, "corpses.last-words.max-length", 40);
        if (text.length() > max) {
            text = text.substring(0, max) + "...";
        }
        String title = plugin.msg().rawString("last-words-title").replace("%player%", victim.name());
        String line = plugin.msg().rawString("last-words-line").replace("%text%", text.replace("&", ""));
        return List.of(title, line);
    }

    private void show(Arena arena, String text, Location location, int seconds) {
        Location spot = location.clone().add(0, plugin.settings().getDouble(arena, "corpses.last-words.height", 0.9), 0);
        org.bukkit.entity.TextDisplay display = spot.getWorld().spawn(spot, org.bukkit.entity.TextDisplay.class, entity -> {
            entity.setBillboard(org.bukkit.entity.Display.Billboard.CENTER);
            entity.setPersistent(false);
            entity.text(dev.paperstream.murder.util.Text.of(text));
        });
        dev.paperstream.murder.util.Tags.tag(display, "", dev.paperstream.murder.util.Tags.KIND_HOLOGRAM);
        words.computeIfAbsent(arena.name(), key -> new ArrayList<>()).add(display);
        if (seconds > 0) {
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                display.remove();
                words.getOrDefault(arena.name(), new ArrayList<>()).remove(display);
            }, seconds * 20L);
        }
    }

    public void removeArena(String arena) {
        List<org.bukkit.entity.TextDisplay> texts = words.remove(arena);
        if (texts != null) {
            texts.forEach(org.bukkit.entity.Entity::remove);
        }
        loot.values().removeIf(entry -> entry.arena().equals(arena));
        List<Object> corpses = roundCorpses.remove(arena);
        if (corpses != null) {
            for (Object corpse : corpses) {
                active().remove(corpse);
            }
        }
    }

    public void removeAll() {
        words.values().forEach(list -> list.forEach(org.bukkit.entity.Entity::remove));
        words.clear();
        loot.clear();
        try {
            active().removeAll();
        } catch (Throwable throwable) {
            plugin.getLogger().warning("Corpses could not be removed: " + throwable.getMessage());
        }
        roundCorpses.clear();
    }
}
