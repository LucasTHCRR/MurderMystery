package dev.paperstream.murder.cleanup;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import dev.paperstream.murder.game.GameState;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldCreator;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockState;
import org.bukkit.block.data.Bisected;
import org.bukkit.block.data.Openable;
import org.bukkit.block.data.Powerable;
import org.bukkit.block.data.type.Door;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockBurnEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockFadeEvent;
import org.bukkit.event.block.BlockFormEvent;
import org.bukkit.event.block.BlockFromToEvent;
import org.bukkit.event.block.BlockIgniteEvent;
import org.bukkit.event.block.BlockMultiPlaceEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.block.BlockSpreadEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.EntityChangeBlockEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerInteractEvent;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

public final class WorldResetService implements Listener {

    // level.dat bleibt unberührt, darin stehen nur Einstellungen der Welt
    private static final List<String> FOLDERS = List.of("region", "entities", "poi");
    private static final String STAGE = "mm-reset";

    private record Pos(String world, int x, int y, int z) {
    }

    private final MurderPlugin plugin;
    private final Map<String, Map<Pos, BlockState>> changes = new HashMap<>();

    public WorldResetService(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    private String mode(Arena arena) {
        return plugin.settings().getString(arena, "world-reset.mode", "BLOCK_LOG").toUpperCase(Locale.ROOT);
    }

    private void record(Block block) {
        record(block, null);
    }

    private void record(Block block, BlockState before) {
        for (Arena arena : plugin.arenas().all()) {
            if (arena.state() != GameState.RUNNING && arena.state() != GameState.ENDING) {
                continue;
            }
            if (arena.bounds() == null || !arena.bounds().contains(block.getLocation()) || "NONE".equals(mode(arena))) {
                continue;
            }
            changes.computeIfAbsent(arena.name(), key -> new LinkedHashMap<>())
                    .computeIfAbsent(new Pos(block.getWorld().getName(), block.getX(), block.getY(), block.getZ()),
                            key -> before == null ? block.getState() : before);
        }
    }

    public int restore(Arena arena, long deadline) {
        Map<Pos, BlockState> log = changes.remove(arena.name());
        if (log == null) {
            return 0;
        }
        boolean blocks = plugin.settings().getBoolean(arena, "cleanup.reset-blocks", true);
        boolean fire = plugin.settings().getBoolean(arena, "cleanup.extinguish-fire", true);
        List<BlockState> states = new ArrayList<>(log.values());
        Collections.reverse(states);
        int restored = 0;
        for (BlockState state : states) {
            if (System.currentTimeMillis() > deadline) {
                plugin.getLogger().severe("Resetting " + arena.name() + " took longer than cleanup.timeout-seconds, "
                        + (states.size() - restored) + " blocks were not restored.");
                break;
            }
            Material now = state.getBlock().getType();
            boolean burning = now == Material.FIRE || now == Material.SOUL_FIRE;
            if (burning ? fire : blocks) {
                if (burning && !blocks) {
                    state.getBlock().setType(Material.AIR, false);
                } else {
                    state.update(true, false);
                }
            }
            restored++;
        }
        return restored;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (event instanceof BlockMultiPlaceEvent multi) {
            for (BlockState state : multi.getReplacedBlockStates()) {
                record(state.getBlock(), state);
            }
            return;
        }
        record(event.getBlock(), event.getBlockReplacedState());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent event) {
        event.blockList().forEach(this::record);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityExplode(EntityExplodeEvent event) {
        event.blockList().forEach(this::record);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBurn(BlockBurnEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onIgnite(BlockIgniteEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onSpread(BlockSpreadEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onForm(BlockFormEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFade(BlockFadeEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onFlow(BlockFromToEvent event) {
        record(event.getToBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onEntityChange(EntityChangeBlockEvent event) {
        record(event.getBlock());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInteract(PlayerInteractEvent event) {
        Block block = event.getClickedBlock();
        if (block == null || event.getAction() != Action.RIGHT_CLICK_BLOCK
                || event.useInteractedBlock() == Event.Result.DENY) {
            return;
        }
        if (!(block.getBlockData() instanceof Openable) && !(block.getBlockData() instanceof Powerable)) {
            return;
        }
        record(block);
        if (block.getBlockData() instanceof Door door) {
            record(block.getRelative(door.getHalf() == Bisected.Half.TOP ? BlockFace.DOWN : BlockFace.UP));
        }
    }

    private File template(Arena arena) {
        String path = plugin.settings().getString(arena, "world-reset.template-folder", "templates/%arena%");
        return new File(plugin.getDataFolder(), path.replace("%arena%", arena.name()));
    }

    private static File dataFolder(World world) {
        File root = world.getWorldFolder();
        String sub = switch (world.getEnvironment()) {
            case NETHER -> "DIM-1";
            case THE_END -> "DIM1";
            default -> "";
        };
        File nested = new File(root, sub);
        return !sub.isEmpty() && new File(nested, "region").isDirectory() ? nested : root;
    }

    private World worldOf(Arena arena) {
        return arena.bounds() == null || arena.bounds().world() == null
                ? null : Bukkit.getWorld(arena.bounds().world());
    }

    public boolean copies(Arena arena) {
        if (!plugin.isEnabled() || !"COPY".equals(mode(arena))) {
            return false;
        }
        World world = worldOf(arena);
        if (world == null) {
            return false;
        }
        String problem = null;
        if (world.equals(Bukkit.getWorlds().get(0))) {
            problem = "the main world cannot be replaced";
        } else if (!new File(template(arena), "region").isDirectory()) {
            problem = "there is no template yet, run /murder savetemplate " + arena.name();
        } else {
            for (Arena other : plugin.arenas().all()) {
                if (other != arena && other.bounds() != null && world.getName().equals(other.bounds().world())
                        && (!other.participants().isEmpty() || other.resetting())) {
                    problem = "arena " + other.name() + " is using the same world";
                }
            }
        }
        if (problem != null) {
            plugin.getLogger().warning("World reset of " + arena.name() + " skipped: " + problem
                    + ". Changed blocks were restored one by one instead.");
            return false;
        }
        return true;
    }

    public void saveTemplate(Arena arena, java.util.function.Consumer<String> done) {
        World world = worldOf(arena);
        if (world == null) {
            done.accept("the arena has no bounds");
            return;
        }
        world.save();
        File source = dataFolder(world);
        File target = template(arena);
        // Der Server schreibt Chunks nach save() noch im Hintergrund weg
        plugin.getServer().getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            String error = null;
            try {
                for (String folder : FOLDERS) {
                    delete(new File(target, folder).toPath());
                    copyFolder(new File(source, folder).toPath(), new File(target, folder).toPath(), Long.MAX_VALUE);
                }
            } catch (IOException exception) {
                error = exception.getMessage();
            }
            String result = error;
            plugin.getServer().getScheduler().runTask(plugin, () -> done.accept(result));
        }, 100L);
    }

    public void copy(Arena arena, Runnable done) {
        World world = worldOf(arena);
        if (world == null) {
            done.run();
            return;
        }
        WorldCreator creator = new WorldCreator(world.getName()).copy(world);
        Map<Arena, List<Location>> affected = new HashMap<>();
        for (Arena other : plugin.arenas().all()) {
            affected.put(other, other.locationsIn(world));
        }
        List<Location> global = new ArrayList<>();
        for (Location location : new Location[]{plugin.arenas().globalLobby(), plugin.arenas().exit()}) {
            if (location != null && location.isWorldLoaded() && world.equals(location.getWorld())) {
                global.add(location);
            }
        }
        File target = dataFolder(world);
        File template = template(arena);
        boolean unloadFirst = plugin.settings().getBoolean(arena, "world-reset.unload-before-copy", true);
        boolean async = plugin.settings().getBoolean(arena, "world-reset.async-copy", true);
        long timeout = Math.max(1, plugin.settings().getInt(arena, "cleanup.timeout-seconds", 10)) * 1000L;

        if (unloadFirst && !unload(world)) {
            done.run();
            return;
        }
        Runnable job = () -> {
            boolean staged = stage(arena, template, target, System.currentTimeMillis() + timeout);
            Runnable finish = () -> {
                if (staged && (unloadFirst || unload(world))) {
                    swap(arena, target);
                }
                if (Bukkit.getWorld(creator.name()) == null) {
                    World loaded = creator.createWorld();
                    if (loaded != null) {
                        affected.forEach((other, locations) -> {
                            locations.forEach(location -> location.setWorld(loaded));
                            if (!locations.isEmpty()) {
                                other.invalidateMap();
                            }
                        });
                        global.forEach(location -> location.setWorld(loaded));
                    } else {
                        plugin.getLogger().severe("World " + creator.name() + " could not be loaded again.");
                    }
                }
                done.run();
            };
            if (Bukkit.isPrimaryThread()) {
                finish.run();
            } else if (plugin.isEnabled()) {
                plugin.getServer().getScheduler().runTask(plugin, finish);
            }
        };
        if (async) {
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, job);
        } else {
            job.run();
        }
    }

    private boolean unload(World world) {
        World main = Bukkit.getWorlds().get(0);
        for (Player player : new ArrayList<>(world.getPlayers())) {
            Location exit = plugin.arenas().exitOrLobby(player);
            player.teleport(exit == null || !exit.isWorldLoaded() || world.equals(exit.getWorld())
                    ? main.getSpawnLocation() : exit);
        }
        if (Bukkit.unloadWorld(world, false)) {
            return true;
        }
        plugin.getLogger().severe("World " + world.getName() + " could not be unloaded, it stays as it is.");
        return false;
    }

    private boolean stage(Arena arena, File template, File target, long deadline) {
        Path stage = new File(target, STAGE).toPath();
        try {
            delete(stage);
            for (String folder : FOLDERS) {
                copyFolder(new File(template, folder).toPath(), stage.resolve(folder), deadline);
            }
            return true;
        } catch (IOException exception) {
            plugin.getLogger().severe("World reset of " + arena.name() + " failed: " + exception.getMessage());
            try {
                delete(stage);
            } catch (IOException ignored) {
                plugin.getLogger().warning("Leftover folder: " + stage);
            }
            return false;
        }
    }

    private void swap(Arena arena, File target) {
        Path stage = new File(target, STAGE).toPath();
        try {
            for (String folder : FOLDERS) {
                delete(new File(target, folder).toPath());
                if (Files.isDirectory(stage.resolve(folder))) {
                    Files.move(stage.resolve(folder), new File(target, folder).toPath());
                }
            }
            delete(stage);
        } catch (IOException exception) {
            plugin.getLogger().severe("World reset of " + arena.name() + " failed: " + exception.getMessage());
        }
    }

    private static void copyFolder(Path from, Path to, long deadline) throws IOException {
        if (!Files.isDirectory(from)) {
            return;
        }
        try (Stream<Path> files = Files.walk(from)) {
            for (Path file : (Iterable<Path>) files::iterator) {
                if (System.currentTimeMillis() > deadline) {
                    throw new IOException("copying took longer than cleanup.timeout-seconds");
                }
                Path target = to.resolve(from.relativize(file).toString());
                if (Files.isDirectory(file)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void delete(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> files = Files.walk(path)) {
            for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(file);
            }
        }
    }
}
