package dev.paperstream.murder.hook;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.region.Cuboid;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public final class RegionImport {

    private final MurderPlugin plugin;

    public RegionImport(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    public Cuboid worldEditSelection(Player player) {
        Plugin worldEdit = Bukkit.getPluginManager().getPlugin("WorldEdit");
        if (worldEdit == null || !plugin.hooks().isEnabled("WorldEdit")) {
            return null;
        }
        try {
            ClassLoader loader = worldEdit.getClass().getClassLoader();
            Object session = worldEdit.getClass().getMethod("getSession", Player.class).invoke(worldEdit, player);
            Object world = session.getClass().getMethod("getSelectionWorld").invoke(session);
            if (world == null) {
                return null;
            }
            Class<?> worldType = Class.forName("com.sk89q.worldedit.world.World", true, loader);
            Object region = session.getClass().getMethod("getSelection", worldType).invoke(session, world);
            Class<?> regionType = Class.forName("com.sk89q.worldedit.regions.Region", true, loader);
            return cuboid((String) worldType.getMethod("getName").invoke(world), regionType, region);
        } catch (ReflectiveOperationException | LinkageError exception) {
            // Auch eine unvollständige Auswahl landet hier
            return null;
        }
    }

    public Cuboid worldGuardRegion(World world, String id) {
        Plugin worldGuard = Bukkit.getPluginManager().getPlugin("WorldGuard");
        if (worldGuard == null || !plugin.hooks().isEnabled("WorldGuard")) {
            return null;
        }
        try {
            ClassLoader loader = worldGuard.getClass().getClassLoader();
            Class<?> api = Class.forName("com.sk89q.worldguard.WorldGuard", true, loader);
            Object platform = api.getMethod("getPlatform").invoke(api.getMethod("getInstance").invoke(null));
            Object container = Class.forName("com.sk89q.worldguard.internal.platform.WorldGuardPlatform", true, loader)
                    .getMethod("getRegionContainer").invoke(platform);
            Object adapted = Class.forName("com.sk89q.worldedit.bukkit.BukkitAdapter", true, loader)
                    .getMethod("adapt", World.class).invoke(null, world);
            Object manager = Class.forName("com.sk89q.worldguard.protection.regions.RegionContainer", true, loader)
                    .getMethod("get", Class.forName("com.sk89q.worldedit.world.World", true, loader))
                    .invoke(container, adapted);
            if (manager == null) {
                return null;
            }
            Object region = manager.getClass().getMethod("getRegion", String.class).invoke(manager, id);
            return region == null ? null : cuboid(world.getName(),
                    Class.forName("com.sk89q.worldguard.protection.regions.ProtectedRegion", true, loader), region);
        } catch (ReflectiveOperationException | LinkageError exception) {
            plugin.getLogger().warning("WorldGuard region " + id + " could not be read: " + exception);
            return null;
        }
    }

    private static Cuboid cuboid(String world, Class<?> type, Object region) throws ReflectiveOperationException {
        Object min = type.getMethod("getMinimumPoint").invoke(region);
        Object max = type.getMethod("getMaximumPoint").invoke(region);
        return new Cuboid(world, axis(min, "x"), axis(min, "y"), axis(min, "z"),
                axis(max, "x"), axis(max, "y"), axis(max, "z"));
    }

    // Ab WorldEdit 7.3 heißen die Getter x() statt getX()
    private static int axis(Object vector, String axis) throws ReflectiveOperationException {
        try {
            return ((Number) vector.getClass().getMethod(axis).invoke(vector)).intValue();
        } catch (NoSuchMethodException old) {
            return ((Number) vector.getClass().getMethod("get" + axis.toUpperCase()).invoke(vector)).intValue();
        }
    }
}
