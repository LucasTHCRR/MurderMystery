package dev.paperstream.murder.game;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.util.Ph;
import net.kyori.adventure.title.Title;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

public final class Modes {

    private final MurderPlugin plugin;

    public Modes(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    public void start(Arena arena, List<GamePlayer> playing) {
        arena.targets().clear();
        if (arena.type() == GameType.ASSASSINS) {
            for (int i = 0; i < playing.size(); i++) {
                arena.targets().put(playing.get(i).uuid(), playing.get((i + 1) % playing.size()).uuid());
            }
            for (GamePlayer participant : playing) {
                announceTarget(arena, participant);
            }
            return;
        }
        if (arena.type().classic()) {
            tellPartners(arena);
        }
    }

    private void tellPartners(Arena arena) {
        List<GamePlayer> murderers = arena.aliveOf(Role.MURDERER);
        for (GamePlayer murderer : murderers) {
            List<String> others = new ArrayList<>();
            for (GamePlayer other : murderers) {
                if (other != murderer) {
                    others.add(other.name());
                }
            }
            Player player = murderer.player();
            if (player != null && !others.isEmpty()) {
                plugin.msg().send(player, "murderer-partner", Ph.of("player", String.join(", ", others)));
            }
        }
    }

    public boolean mayHit(Arena arena, GamePlayer attacker, GamePlayer victim) {
        return switch (arena.type()) {
            case INFECTION -> attacker.role() == Role.INFECTED && victim.role() == Role.SURVIVOR
                    || attacker.role() == Role.SURVIVOR && victim.role() == Role.INFECTED;
            case ASSASSINS -> victim.uuid().equals(arena.targets().get(attacker.uuid()))
                    || attacker.uuid().equals(arena.targets().get(victim.uuid()));
            default -> attacker.role() != Role.MURDERER || victim.role() != Role.MURDERER;
        };
    }

    public void tick(Arena arena) {
        if (arena.type() == GameType.INFECTION) {
            int speed = plugin.settings().getInt(arena, "modes.infection.infected-speed", 0);
            long now = System.currentTimeMillis();
            for (GamePlayer participant : new ArrayList<>(arena.participants())) {
                Player player = participant.player();
                if (player == null || participant.spectator() || participant.role() != Role.INFECTED) {
                    continue;
                }
                if (!participant.alive() && participant.respawnAt() > 0) {
                    if (now >= participant.respawnAt()) {
                        respawn(arena, participant, player);
                    }
                } else if (participant.alive() && speed > 0) {
                    player.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, speed - 1, false, false, true));
                }
            }
        } else if (arena.type() == GameType.ASSASSINS
                && plugin.settings().getBoolean(arena, "modes.assassins.compass", true)) {
            for (GamePlayer participant : arena.aliveOf(Role.ASSASSIN)) {
                GamePlayer target = target(arena, participant);
                Player player = participant.player();
                Player targetPlayer = target == null ? null : target.player();
                if (player != null && targetPlayer != null && player.getWorld().equals(targetPlayer.getWorld())) {
                    player.setCompassTarget(targetPlayer.getLocation());
                }
            }
        }
    }

    // Läuft vor jeder Siegprüfung, damit nach einem Quit niemand ohne Ziel oder Gegner dasteht
    public void repair(Arena arena) {
        if (arena.type() == GameType.INFECTION) {
            repairInfection(arena);
        } else if (arena.type() == GameType.ASSASSINS) {
            repairTargets(arena);
        }
    }

    private void repairInfection(Arena arena) {
        for (GamePlayer participant : arena.participants()) {
            if (!participant.spectator() && participant.role() == Role.INFECTED) {
                return;
            }
        }
        List<GamePlayer> survivors = arena.aliveOf(Role.SURVIVOR);
        survivors.removeIf(participant -> participant.player() == null);
        if (survivors.size() < 2) {
            return;
        }
        GamePlayer chosen = survivors.get(ThreadLocalRandom.current().nextInt(survivors.size()));
        chosen.role(Role.INFECTED);
        chosen.startRole(Role.INFECTED);
        arena.broadcast("infection-new-first", Ph.of("player", chosen.name()));
        respawn(arena, chosen, chosen.player());
    }

    private void repairTargets(Arena arena) {
        for (GamePlayer participant : arena.aliveOf(Role.ASSASSIN)) {
            UUID before = arena.targets().get(participant.uuid());
            UUID next = before;
            for (int guard = 0; next != null && !isAlive(arena, next) && guard <= arena.targets().size(); guard++) {
                next = arena.targets().get(next);
            }
            if (next == null || next.equals(before) || next.equals(participant.uuid())) {
                continue;
            }
            arena.targets().put(participant.uuid(), next);
            announceTarget(arena, participant);
            giveTargetItems(arena, participant);
        }
    }

    private boolean isAlive(Arena arena, UUID uuid) {
        GamePlayer participant = arena.participant(uuid);
        return participant != null && participant.alive() && !participant.spectator();
    }

    public GamePlayer target(Arena arena, GamePlayer participant) {
        UUID uuid = arena.targets().get(participant.uuid());
        return uuid == null ? null : arena.participant(uuid);
    }

    private void announceTarget(Arena arena, GamePlayer participant) {
        GamePlayer target = target(arena, participant);
        Player player = participant.player();
        if (player != null && target != null) {
            plugin.msg().send(player, "assassin-target", Ph.of("player", target.name()));
            plugin.sounds().play(player, "bow-received");
        }
    }

    public void giveTargetItems(Arena arena, GamePlayer participant) {
        GamePlayer target = target(arena, participant);
        Player player = participant.player();
        if (player == null || target == null || !arena.weaponsGiven()) {
            return;
        }
        ItemStack head = plugin.items().build("target", Material.PLAYER_HEAD, Ph.of("player", target.name()));
        Player targetPlayer = target.player();
        if (targetPlayer != null && head.getItemMeta() instanceof SkullMeta meta) {
            meta.setPlayerProfile(targetPlayer.getPlayerProfile());
            head.setItemMeta(meta);
        }
        player.getInventory().setItem(plugin.items().slot("target", 4), head);
        if (plugin.settings().getBoolean(arena, "modes.assassins.compass", true)) {
            player.getInventory().setItem(plugin.items().slot("target-compass", 3),
                    plugin.items().build("target-compass", Material.COMPASS, Ph.of("player", target.name())));
        }
    }

    public void infect(Arena arena, GamePlayer victim, Player killer, String messageKey) {
        Player player = victim.player();
        Location location = player == null ? null : player.getLocation().clone();
        boolean fresh = victim.role() == Role.SURVIVOR;
        if (plugin.settings().getBoolean(arena, "nametags.hide-in-death-messages", false)) {
            arena.broadcast(fresh ? "infection-infected-anonymous" : "death-anonymous-shot");
        } else {
            arena.broadcast(fresh ? "infection-infected" : messageKey, Ph.of("player", victim.name()));
        }
        if (fresh && location != null) {
            if (plugin.settings().feature("corpses")) {
                plugin.corpses().spawn(arena, victim, location);
            }
            plugin.stats().playDeathEffect(victim.uuid(), location);
        }
        arena.creditKill(killer);

        int seconds = Math.max(1, plugin.settings().getInt(arena, "modes.infection.respawn-seconds", 5));
        victim.role(Role.INFECTED);
        victim.alive(false);
        victim.hasBow(false);
        victim.gold(0);
        victim.respawnAt(System.currentTimeMillis() + seconds * 1000L);
        if (player != null) {
            plugin.sounds().play(player, "death-self");
            plugin.kali().clearPlayer(victim.uuid(), player);
            arena.ghost(player);
            if (plugin.settings().feature("titles")) {
                player.showTitle(Title.title(
                        plugin.msg().get(player, "infection-respawn-title", Ph.none()),
                        plugin.msg().get(player, "infection-respawn-sub", Ph.of("seconds", seconds)),
                        Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))));
            }
        }
        plugin.nametags().refresh(arena);
        arena.refreshVisibility();
        plugin.boards().refresh(arena);
        arena.checkWin();
    }

    private void respawn(Arena arena, GamePlayer participant, Player player) {
        participant.alive(true);
        participant.hasBow(false);
        participant.gold(0);
        participant.respawnAt(0L);
        participant.resetJoinTime();
        arena.enter(participant, player);
        if (arena.weaponsGiven()) {
            arena.equip(participant, player);
        }
        arena.announceRole(participant, player);
        plugin.nametags().refresh(arena);
        arena.refreshVisibility();
        plugin.boards().refresh(arena);
    }
}
