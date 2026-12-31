package dev.paperstream.murder.listener;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;

public final class AutoJoinListener implements Listener {

    private final MurderPlugin plugin;

    public AutoJoinListener(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        schedule(event.getPlayer(), 1L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        // Erst nach dem Reconnect prüfen, der läuft nach 20 Ticks
        schedule(event.getPlayer(), 30L);
    }

    private void schedule(Player player, long delay) {
        if (!plugin.settings().getBoolean(null, "extras.auto-join-on-world-enter", false)) {
            return;
        }
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> join(player), delay);
    }

    private void join(Player player) {
        if (!player.isOnline() || plugin.arenas().arenaOf(player) != null
                || player.getGameMode() == GameMode.CREATIVE || player.getGameMode() == GameMode.SPECTATOR
                || plugin.cooldowns().isActive(player.getUniqueId(), "auto-join")) {
            return;
        }
        for (Arena arena : plugin.arenas().all()) {
            if (arena.bounds() != null && player.getWorld().getName().equals(arena.bounds().world())
                    && arena.canJoin(player)) {
                player.performCommand("murder join " + arena.name());
                return;
            }
        }
    }
}
