package dev.piny.serverSwap;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import io.papermc.paper.command.brigadier.argument.ArgumentTypes;
import io.papermc.paper.command.brigadier.argument.resolvers.selector.PlayerSelectorArgumentResolver;
import io.papermc.paper.plugin.lifecycle.event.LifecycleEventManager;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.Permission;
import org.bukkit.plugin.Plugin;

import java.util.List;

/**
 * Handles command registration and execution for the ServerSwap plugin
 */
public class Command {
    private final ServerSwap plugin;

    public Command(ServerSwap plugin) {
        this.plugin = plugin;
    }

    /**
     * Register all Brigadier commands for the plugin
     */
    public void registerCommands() {
        LifecycleEventManager<Plugin> manager = plugin.getLifecycleManager();
        manager.registerEventHandler(LifecycleEvents.COMMANDS, event -> {
            final Commands commands = event.registrar();

            // Register /serverswap reload command
            LiteralCommandNode<CommandSourceStack> serverswapCommand = Commands.literal("serverswap")
                .then(Commands.literal("reload")
                    .requires(source -> source.getSender().hasPermission("serverswap.reload"))
                    .executes(context -> {
                        CommandSourceStack source = context.getSource();
                        return executeReload(source);
                    })
                )
                .then(Commands.literal("swap")
                    .requires(source -> source.getSender().hasPermission("serverswap.swap"))
                    .then(Commands.argument("server", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            // Suggest server names from config
                            FileConfiguration config = plugin.getConfig();
                            if (config.getConfigurationSection("servers") != null) {
                                for (String serverName : config.getConfigurationSection("servers").getKeys(false)) {
                                    builder.suggest(serverName);
                                }
                            }
                            return builder.buildFuture();
                        })
                        .executes(context -> {
                            // Execute with just server argument (swap self)
                            CommandSourceStack source = context.getSource();
                            String serverName = StringArgumentType.getString(context, "server");
                            PlayerSelectorArgumentResolver targetResolver = null;

                        FileConfiguration config = plugin.getConfig();
                        String address = config.getString("servers.%s.address".formatted(serverName));
                        Integer port = config.getInt("servers.%s.port".formatted(serverName));

                        if (targetResolver != null) {
                            // But first a message from our sponsor ...wait no I mean we have to check for permission
                            if (!plugin.canUseServerSwap(context.getSource().getSender(), serverName, true)) {
                                source.getSender().sendMessage(
                                    Component.text("You do not have permission to swap other players to server " + serverName, NamedTextColor.RED)
                                );
                                return 0;
                            }

                            List<Player> targets = targetResolver.resolve(source);
                            source.getSender().sendMessage(
                                Component.text("Swapping " + targets.size() + " player(s) to server " + serverName, NamedTextColor.GREEN)
                            );

                            for (Player target : targets) {
                                plugin.redirectPlayer(target, address, port);
                            }
                        } else {
                            // Teleport themselves
                            if (!plugin.canUseServerSwap(context.getSource().getSender(), serverName, false)) {
                                source.getSender().sendMessage(
                                    Component.text("You do not have permission to swap yourself to server " + serverName, NamedTextColor.RED)
                                );
                                return 0;
                            }

                            if (!(source.getSender() instanceof Player player)) {
                                source.getSender().sendMessage(
                                    Component.text("Only players can swap themselves to another server.", NamedTextColor.RED)
                                );
                                return 0;
                            }

                            source.getSender().sendMessage(
                                Component.text("Swapping yourself to server " + serverName, NamedTextColor.GREEN)
                            );

                            plugin.redirectPlayer(player, address, port);
                        }

                        return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                        })
                        .then(Commands.argument("player", ArgumentTypes.players())
                            .executes(context -> {
                                // Execute with server and player arguments (swap others)
                                CommandSourceStack source = context.getSource();
                                String serverName = StringArgumentType.getString(context, "server");
                                PlayerSelectorArgumentResolver targetResolver = context.getArgument("player", PlayerSelectorArgumentResolver.class);

                                FileConfiguration config = plugin.getConfig();
                                String address = config.getString("servers.%s.address".formatted(serverName));
                                Integer port = config.getInt("servers.%s.port".formatted(serverName));

                                // Check permission to swap other players
                                if (!source.getSender().hasPermission("serverswap.use.others." + serverName)
                                    && !source.getSender().hasPermission("serverswap.use.others")) {
                                    source.getSender().sendMessage(
                                        Component.text("You do not have permission to swap other players to server " + serverName, NamedTextColor.RED)
                                    );
                                    return 0;
                                }

                                List<Player> targets = targetResolver.resolve(source);
                                source.getSender().sendMessage(
                                    Component.text("Swapping " + targets.size() + " player(s) to server " + serverName, NamedTextColor.GREEN)
                                );

                                for (Player target : targets) {
                                    plugin.redirectPlayer(target, address, port);
                                }

                                return com.mojang.brigadier.Command.SINGLE_SUCCESS;
                            })
                        )
                    )
                )
                .build();

            commands.register(serverswapCommand, "Switches players between servers", List.of("ss"));
        });
    }

    /**
     * Execute the reload command
     */
    private int executeReload(CommandSourceStack source) {
        try {
            // Reload the configuration
            plugin.reloadConfig();

            // Unregister old dynamic permissions
            for (Permission perm : plugin.getDynamicPermissions().values()) {
                Bukkit.getPluginManager().removePermission(perm);
            }
            plugin.getDynamicPermissions().clear();

            // Re-register dynamic permissions with new config
            plugin.registerDynamicPermissions();

            // Send success message
            source.getSender().sendMessage(
                Component.text("ServerSwap configuration reloaded successfully! ", NamedTextColor.GREEN)
                    .append(Component.text("Registered " + plugin.getDynamicPermissions().size() + " dynamic permissions.", NamedTextColor.GRAY))
            );

            plugin.getLogger().info("Configuration reloaded by " + source.getSender().getName());

            return com.mojang.brigadier.Command.SINGLE_SUCCESS;
        } catch (Exception e) {
            source.getSender().sendMessage(
                Component.text("Failed to reload configuration: " + e.getMessage(), NamedTextColor.RED)
            );
            plugin.getLogger().severe("Failed to reload configuration: " + e.getMessage());
            e.printStackTrace();
            return 0;
        }
    }
}

