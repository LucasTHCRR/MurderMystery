package dev.paperstream.murder.game;

import dev.paperstream.murder.MurderPlugin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class RoleAssigner {

    private final MurderPlugin plugin;

    private final Map<String, Set<UUID>> recentMurderers = new HashMap<>();

    private final Map<UUID, Role> forced = new HashMap<>();

    public RoleAssigner(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    public void force(UUID player, Role role) {
        forced.put(player, role);
    }

    public Role forcedRole(UUID player) {
        return forced.get(player);
    }

    public void clearForced(UUID player) {
        forced.remove(player);
    }

    public void assign(Arena arena) {
        List<GamePlayer> pool = new ArrayList<>(arena.participants());
        pool.removeIf(GamePlayer::spectator);
        if (pool.isEmpty()) {
            return;
        }

        if (arena.type() == GameType.ASSASSINS) {
            for (GamePlayer participant : pool) {
                forced.remove(participant.uuid());
                participant.role(Role.ASSASSIN);
                participant.startRole(Role.ASSASSIN);
            }
            return;
        }

        int total = pool.size();
        int murderers = murderers(arena, total);
        int detectives = detectives(arena, total);

        murderers = Math.min(murderers, Math.max(1, total - 1));
        if (arena.type() == GameType.INFECTION) {
            detectives = 0;
        } else {
            detectives = Math.max(total >= 2 ? 1 : 0, Math.min(detectives, Math.max(0, total - murderers - 1)));
            detectives = Math.min(detectives, Math.max(0, total - murderers));
        }

        List<GamePlayer> remaining = new ArrayList<>(pool);
        List<GamePlayer> chosenMurderers = new ArrayList<>();
        List<GamePlayer> chosenDetectives = new ArrayList<>();

        for (GamePlayer participant : new ArrayList<>(remaining)) {
            Role role = forced.remove(participant.uuid());
            if (role == null) {
                continue;
            }
            if (role == Role.MURDERER && chosenMurderers.size() < murderers) {
                chosenMurderers.add(participant);
                remaining.remove(participant);
            } else if (role == Role.DETECTIVE && chosenDetectives.size() < detectives) {
                chosenDetectives.add(participant);
                remaining.remove(participant);
            } else if (role == Role.INNOCENT) {
                participant.role(Role.INNOCENT);
                remaining.remove(participant);
            }
        }

        Collections.shuffle(remaining);

        boolean avoidRepeat = plugin.settings().getBoolean(arena, "roles.avoid-repeat-murderer", true);
        Set<UUID> recent = recentMurderers.computeIfAbsent(arena.name(), key -> new HashSet<>());
        if (avoidRepeat) {
            List<GamePlayer> fresh = new ArrayList<>();
            List<GamePlayer> used = new ArrayList<>();
            for (GamePlayer participant : remaining) {
                (recent.contains(participant.uuid()) ? used : fresh).add(participant);
            }
            if (fresh.size() < murderers - chosenMurderers.size()) {

                recent.clear();
            } else {
                remaining = new ArrayList<>(fresh);
                remaining.addAll(used);
            }
        }

        while (chosenMurderers.size() < murderers && !remaining.isEmpty()) {
            chosenMurderers.add(remaining.remove(0));
        }
        Collections.shuffle(remaining);
        while (chosenDetectives.size() < detectives && !remaining.isEmpty()) {
            chosenDetectives.add(remaining.remove(0));
        }

        recent.clear();
        for (GamePlayer murderer : chosenMurderers) {
            murderer.role(Role.MURDERER);
            recent.add(murderer.uuid());
        }
        for (GamePlayer detective : chosenDetectives) {
            detective.role(Role.DETECTIVE);
        }
        for (GamePlayer participant : pool) {
            if (participant.role() == null) {
                participant.role(Role.INNOCENT);
            }
            if (arena.type() == GameType.INFECTION) {
                participant.role(participant.role() == Role.MURDERER ? Role.INFECTED : Role.SURVIVOR);
            }
            participant.startRole(participant.role());
        }
    }

    private int murderers(Arena arena, int total) {
        if (arena.type() == GameType.INFECTION) {
            return Math.max(1, plugin.settings().getInt(arena, "modes.infection.start-infected", 1));
        }
        if (arena.forcedMurderers() > 0) {
            return arena.forcedMurderers();
        }
        if (arena.type() == GameType.DOUBLE_UP) {
            // Kleine Runden bekommen weniger Murderer, sonst sind sie sofort vorbei
            return Math.min(Math.max(1, plugin.settings().getInt(arena, "modes.double-up.murderers", 2)),
                    Math.max(1, (total - 1) / 2));
        }
        return Math.max(1, ceilDiv(total, plugin.settings().getInt(arena, "roles.players-per-murderer", 16)));
    }

    private int detectives(Arena arena, int total) {
        if (arena.forcedDetectives() >= 0) {
            return arena.forcedDetectives();
        }
        if (arena.type() == GameType.DOUBLE_UP) {
            return Math.max(1, plugin.settings().getInt(arena, "modes.double-up.detectives", 2));
        }
        return Math.max(1, ceilDiv(total, plugin.settings().getInt(arena, "roles.players-per-detective", 16)));
    }

    public void forget(String arena) {
        recentMurderers.remove(arena);
    }

    private static int ceilDiv(int value, int divisor) {
        if (divisor <= 0) {
            return 1;
        }
        return (value + divisor - 1) / divisor;
    }
}
