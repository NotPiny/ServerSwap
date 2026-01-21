package dev.piny.serverSwap;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;

import java.util.HashMap;
import java.util.UUID;

public class JoinTracker implements Listener {
    ServerSwap plugin;
    public JoinTracker(ServerSwap plugin) {
        this.plugin = plugin;
        Bukkit.getServer().getPluginManager().registerEvents(this, plugin);
    }

    HashMap<UUID, String> pendingRedirects = new HashMap<>();

    @EventHandler
    public void onPlayerLogin(PlayerLoginEvent event) {
        FileConfiguration config = plugin.getConfig();
        String hostname = event.getHostname().split(":")[0]; // strip port if present

        if (
                config.getString("autoRedirect.%s".formatted(hostname)) != null
        ) {
            String serverName = config.getString("autoRedirect.%s".formatted(hostname));
            pendingRedirects.putIfAbsent(event.getPlayer().getUniqueId(), serverName);
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        // We're now in the PLAY state, it is safe to transfer the player
        UUID playerId = event.getPlayer().getUniqueId();
        if (pendingRedirects.containsKey(playerId)) {
            String serverName = pendingRedirects.get(playerId);
            plugin.getLogger().info("Auto-redirecting player %s to server %s".formatted(event.getPlayer().getName(), serverName));
            // Lookup server info from config
            FileConfiguration config = plugin.getConfig();
            String address = config.getString("servers.%s.address".formatted(serverName));
            int port = config.getInt("servers.%s.port".formatted(serverName), 25565);
            if (address != null) {
                plugin.redirectPlayer(event.getPlayer(), address, port);
            } else {
                plugin.getLogger().severe("No address found for server %s, cannot redirect player %s".formatted(serverName, event.getPlayer().getName()));
            }
            pendingRedirects.remove(playerId);
        }
    }
}
