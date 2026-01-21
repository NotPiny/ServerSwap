package dev.piny.serverSwap;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionDefault;

import java.util.*;

public final class ServerSwap extends JavaPlugin {
    // cache of registered dynamic permissions for bookkeeping
    private final Map<String, Permission> dynamicPermissions = new HashMap<>();

    // Commands handler
    private Command commandHandler;

    public void redirectPlayer(Player player, String address, Integer port) {
        // Use Paper's native transfer API (available in 1.20.5+)
        // This is more reliable than using ProtocolLib for the TRANSFER packet
        try {
            player.transfer(address, port);
        } catch (Exception e) {
            getLogger().severe("Failed to transfer player " + player.getName() + " to " + address + ":" + port);
            e.printStackTrace();
        }
    }

    @Override
    public void onEnable() {
        // ensure default config is saved to the plugin folder
        saveDefaultConfig();

        // register dynamic permissions based on configured server names
        registerDynamicPermissions();

        // Initialize and register Brigadier commands
        commandHandler = new Command(this);
        commandHandler.registerCommands();

        // Listen to players joining for auto-redirects
        new JoinTracker(this);

        getLogger().info("ServerSwap enabled. Registered " + dynamicPermissions.size() + " dynamic permissions.");
    }

    @Override
    public void onDisable() {
        // Plugin shutdown logic
        getLogger().info("ServerSwap disabled.");
    }

    // Load server list from config and register permissions like:
    // serverswap.use.<server>
    // serverswap.use.others.<server>
    // Plus wildcard parents: serverswap.use.* and serverswap.use.others.*
    public void registerDynamicPermissions() {
        FileConfiguration cfg = getConfig();
        List<String> servers = cfg.getStringList("servers");

        // normalize server names to lowercase and remove duplicates via map
        for (String raw : servers) {
            if (raw == null) continue;
            String server = raw.trim().toLowerCase(Locale.ROOT);
            if (server.isEmpty()) continue;

            registerPermissionIfMissing("serverswap.use." + server, "Allows using /serverswap to switch to " + server, PermissionDefault.OP);
            registerPermissionIfMissing("serverswap.use.others." + server, "Allows using /serverswap on other players to go to " + server, PermissionDefault.OP);
        }

        // register wildcard parents that can be granted to allow all servers
        // children map is left empty; permission checks will also explicitly check wildcard nodes
        registerPermissionIfMissing("serverswap.use.*", "Allows using /serverswap to any configured server", PermissionDefault.OP);
        registerPermissionIfMissing("serverswap.use.others.*", "Allows using /serverswap on other players to any configured server", PermissionDefault.OP);
    }

    private void registerPermissionIfMissing(String node, String description, PermissionDefault def) {
        if (Bukkit.getPluginManager().getPermission(node) != null) {
            // already registered by another plugin or earlier
            dynamicPermissions.put(node, Bukkit.getPluginManager().getPermission(node));
            return;
        }

        Permission perm = new Permission(node, description, def);
        // register with the server
        Bukkit.getPluginManager().addPermission(perm);
        dynamicPermissions.put(node, perm);
        getLogger().fine("Registered dynamic permission: " + node);
    }

    // Public helper to check permission to use serverswap for a given target server.
    // Checks in this order:
    // - operator default/global permission nodes (serverswap.use, serverswap.use.*)
    // - specific node: serverswap.use.<server>
    // - if forOthers==true: serverswap.use.others.<server> and serverswap.use.others.*
    public boolean canUseServerSwap(CommandSender sender, String serverName, boolean forOthers) {
        if (sender == null || serverName == null) return false;
        String server = serverName.trim().toLowerCase(Locale.ROOT);

        // Base permission (declared in plugin.yml)
        if (sender.hasPermission("serverswap.use")) return true;
        if (sender.hasPermission("serverswap.use.*")) return true;

        // Specific server permission
        if (sender.hasPermission("serverswap.use." + server)) return true;

        if (forOthers) {
            if (sender.hasPermission("serverswap.use.others")) return true;
            if (sender.hasPermission("serverswap.use.others.*")) return true;
            if (sender.hasPermission("serverswap.use.others." + server)) return true;
        }

        return false;
    }

    // Convenience overload when checking a Player only (for example before sending transfer packet)
    public boolean canUseServerSwap(Player player, String serverName, boolean forOthers) {
        return canUseServerSwap((CommandSender) player, serverName, forOthers);
    }

    /**
     * Get the dynamic permissions map
     */
    public Map<String, Permission> getDynamicPermissions() {
        return dynamicPermissions;
    }
}
