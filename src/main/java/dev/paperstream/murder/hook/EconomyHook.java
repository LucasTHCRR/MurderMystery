package dev.paperstream.murder.hook;

import dev.paperstream.murder.MurderPlugin;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

public final class EconomyHook {

    private final MurderPlugin plugin;

    public EconomyHook(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    private Object provider(String type) throws ReflectiveOperationException {
        if (!plugin.hooks().isEnabled("Vault")) {
            return null;
        }
        var registration = Bukkit.getServicesManager()
                .getRegistration(Class.forName(type).asSubclass(Object.class));
        return registration == null ? null : registration.getProvider();
    }

    private Object call(String method, Player player, double amount) {
        try {
            String type = "net.milkbowl.vault.economy.Economy";
            Object economy = provider(type);
            if (economy == null) {
                return null;
            }
            Class<?> api = Class.forName(type);
            return "getBalance".equals(method)
                    ? api.getMethod(method, OfflinePlayer.class).invoke(economy, player)
                    : api.getMethod(method, OfflinePlayer.class, double.class).invoke(economy, player, amount);
        } catch (ReflectiveOperationException | LinkageError exception) {
            plugin.getLogger().fine("Vault call " + method + " failed: " + exception);
            return null;
        }
    }

    private static boolean success(Object response) {
        try {
            return response != null
                    && Boolean.TRUE.equals(response.getClass().getMethod("transactionSuccess").invoke(response));
        } catch (ReflectiveOperationException exception) {
            return false;
        }
    }

    public boolean available() {
        try {
            return provider("net.milkbowl.vault.economy.Economy") != null;
        } catch (ReflectiveOperationException | LinkageError exception) {
            return false;
        }
    }

    public double balance(Player player) {
        return call("getBalance", player, 0) instanceof Number number ? number.doubleValue() : 0D;
    }

    public boolean withdraw(Player player, double amount) {
        return success(call("withdrawPlayer", player, amount));
    }

    public boolean deposit(Player player, double amount) {
        return success(call("depositPlayer", player, amount));
    }

    public String rankPrefix(Player player) {
        try {
            String type = "net.milkbowl.vault.chat.Chat";
            Object chat = provider(type);
            Object prefix = chat == null ? null
                    : Class.forName(type).getMethod("getPlayerPrefix", Player.class).invoke(chat, player);
            return prefix == null ? "" : prefix.toString().replace('\u00a7', '&');
        } catch (ReflectiveOperationException | LinkageError exception) {
            return "";
        }
    }
}
