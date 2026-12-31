package dev.paperstream.murder;

import de.empireblocks.updaterapi.AutoUpdater;
import de.empireblocks.updaterapi.UpdateNotifier;
import de.empireblocks.updaterapi.UpdateVersion;
import de.empireblocks.updaterapi.UpdaterAPI;
import de.empireblocks.updaterapi.provider.CodebergProvider;
import de.empireblocks.updaterapi.provider.ModrinthProvider;
import dev.paperstream.murder.util.Ph;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.File;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;

final class UpdateService implements Listener {

    private static final String MODRINTH = "M81APAwP";

    private final MurderPlugin plugin;
    private final File jar;
    private final AutoUpdater updater;
    private final UpdateNotifier notifier;
    private volatile String found;
    private volatile boolean staged;

    UpdateService(MurderPlugin plugin, File jar) {
        this.plugin = plugin;
        this.jar = jar;
        String version = plugin.getPluginMeta().getVersion();
        String agent = "LucasTHCR/MurderMystery/" + version + " (https://paperstream.dev)";
        UpdaterAPI api = UpdaterAPI.builder(version, agent)
                .detectMinecraftVersion()
                .acceptedTypes(version.toUpperCase(Locale.ROOT).endsWith("-RELEASE")
                        ? Set.of("release") : Set.of("release", "beta"))
                .logger(plugin.getLogger())
                .addProvider(new ModrinthProvider(MODRINTH, agent))
                .addProvider(new CodebergProvider("LucasTHCR", "MurderMystery", agent))
                .build();
        updater = new AutoUpdater(api, agent);
        notifier = UpdateNotifier.builder(api)
                .interval(Duration.ofHours(6))
                .initialDelay(Duration.ofSeconds(10))
                .onUpdate(this::onUpdate)
                .build();
    }

    void start() {
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            if (enabled("auto-update") || enabled("update-notify")) {
                notifier.tick();
            }
        }, 200L, 1200L);
    }

    private boolean enabled(String key) {
        return plugin.settings().getBoolean(null, key, true);
    }

    // Läuft schon im Async-Task des Schedulers
    private void onUpdate(UpdateVersion version) {
        boolean ready = false;
        if (enabled("auto-update")) {
            AutoUpdater.Result result = updater.stage(version, jar, plugin.getServer().getUpdateFolderFile());
            updater.logResult(result, plugin.getLogger(), "MurderMystery");
            ready = result.status() == AutoUpdater.Status.STAGED
                    || result.status() == AutoUpdater.Status.ALREADY_STAGED;
            if (result.status() == AutoUpdater.Status.FAILED) {
                notifier.reset();
            }
        } else {
            plugin.getLogger().info("MurderMystery " + version.versionNumber() + " is available.");
        }
        boolean known = version.versionNumber().equals(found) && ready == staged;
        staged = ready;
        found = version.versionNumber();
        if (!known && plugin.isEnabled()) {
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> plugin.getServer().getOnlinePlayers().forEach(this::tell));
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) {
                tell(player);
            }
        }, 60L);
    }

    private void tell(CommandSender sender) {
        if (found != null && sender.hasPermission("murder.admin") && enabled("update-notify")) {
            plugin.msg().send(sender, staged ? "update-staged" : "update-available", Ph.of("version", found));
        }
    }
}
