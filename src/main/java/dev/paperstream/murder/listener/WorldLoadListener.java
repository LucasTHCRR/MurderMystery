package dev.paperstream.murder.listener;

import dev.paperstream.murder.MurderPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.world.WorldLoadEvent;

public final class WorldLoadListener implements Listener {

    private final MurderPlugin plugin;

    public WorldLoadListener(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onWorldLoad(WorldLoadEvent event) {
        plugin.arenas().resolve();
        plugin.signs().resolve();
        plugin.npcs().resolve();
    }
}
