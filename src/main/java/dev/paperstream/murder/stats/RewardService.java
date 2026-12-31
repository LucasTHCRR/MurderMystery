package dev.paperstream.murder.stats;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import dev.paperstream.murder.game.GamePlayer;
import dev.paperstream.murder.game.WinChecker;
import dev.paperstream.murder.util.Ph;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

public final class RewardService {

    private final MurderPlugin plugin;

    public RewardService(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    private boolean enabled() {
        return plugin.settings().getBoolean(null, "rewards.enabled", true);
    }

    private int coins(String path) {
        return plugin.settings().getInt(null, "rewards.coins." + path, 0);
    }

    public void onKill(Player killer) {
        if (!enabled()) {
            return;
        }
        give(killer, coins("per-kill"), plugin.msg().rawString("stats-kills"));
    }

    public void onRoundEnd(Arena arena, WinChecker.Result result) {
        if (!enabled() || result == WinChecker.Result.ABORTED) {
            return;
        }
        for (GamePlayer participant : arena.participants()) {
            if (participant.spectator() || participant.role() == null) {
                continue;
            }
            Player player = participant.player();
            int amount = coins("per-game") + participant.goldCollected() * coins("per-gold-collected");
            boolean won = WinChecker.won(arena, participant, result);
            if (won) {
                amount += switch (participant.role()) {
                    case MURDERER, INFECTED, ASSASSIN -> coins("murderer-win");
                    case DETECTIVE -> coins("detective-win");
                    default -> coins("innocent-win");
                };
                if (participant.hero()) {
                    amount += coins("hero");
                }
            }
            give(player, amount, plugin.msg().rawString("summary-header"));
            payVault(player, amount);
        }
    }

    private void give(Player player, int amount, String reason) {
        if (player == null || amount <= 0) {
            return;
        }
        PlayerStats stats = plugin.stats().get(player.getUniqueId());
        int before = xp(stats);
        stats.addCoins(amount);
        stats.xp(before + amount);
        plugin.msg().send(player, "coins-earned", Ph.of("amount", amount, "reason", reason));
        checkLevel(player, stats);
    }

    // Alte Statistiken haben noch kein XP, ihr Level soll beim Update nicht sinken
    private int xp(PlayerStats stats) {
        if (stats.xp() >= 0) {
            return stats.xp();
        }
        int base = plugin.settings().getInt(null, "rewards.level.base", 100);
        int growth = plugin.settings().getInt(null, "rewards.level.growth", 25);
        int spent = 0;
        for (int level = 0; level < stats.level(); level++) {
            spent += base + growth * level;
        }
        return Math.max(spent, stats.coins());
    }

    private void checkLevel(Player player, PlayerStats stats) {
        int base = plugin.settings().getInt(null, "rewards.level.base", 100);
        int growth = plugin.settings().getInt(null, "rewards.level.growth", 25);
        int level = 0;
        int needed = base;
        int spent = 0;
        while (stats.xp() >= spent + needed) {
            spent += needed;
            level++;
            needed = base + growth * level;
        }
        if (level > stats.level()) {
            stats.level(level);
            plugin.msg().send(player, "levelup", Ph.of("level", level));
            plugin.sounds().play(player, "levelup");
            if (plugin.settings().getBoolean(null, "rewards.level.broadcast-on-levelup", true)) {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    plugin.msg().send(online, "levelup-broadcast",
                            Ph.of("player", player.getName(), "level", level));
                }
            }
        }
    }

    private void payVault(Player player, int amount) {
        if (player == null || amount <= 0
                || !plugin.settings().getBoolean(null, "rewards.vault.enabled", false)
                || !plugin.hooks().isEnabled("Vault")) {
            return;
        }
        plugin.economy().deposit(player,
                amount * plugin.settings().getDouble(null, "rewards.vault.multiplier", 1.0));
    }
}
