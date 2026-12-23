package dev.atlasminimap.paper;

import com.google.gson.JsonObject;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class AtlasPolicyPlugin extends JavaPlugin implements Listener, TabExecutor {
    public static final String CHANNEL = "atlas_minimap:policy";

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        getServer().getPluginManager().registerEvents(this, this);
        PluginCommand cmd = getCommand("atlaspolicy");
        if (cmd != null) {
            cmd.setExecutor(this);
            cmd.setTabCompleter(this);
        }
        getLogger().info("AtlasPolicy enabled on channel " + CHANNEL);
    }

    @Override
    public void onDisable() {
        getServer().getMessenger().unregisterOutgoingPluginChannel(this, CHANNEL);
    }

    @EventHandler
    public void onRegisterChannel(PlayerRegisterChannelEvent event) {
        if (CHANNEL.equals(event.getChannel())) {
            sendPolicy(event.getPlayer());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (player.isOnline()) sendPolicy(player);
        }, 10L);
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        sendPolicy(event.getPlayer());
    }

    public void reloadAndBroadcast() {
        reloadConfig();
        for (Player player : Bukkit.getOnlinePlayers()) {
            sendPolicy(player);
        }
    }

    public void sendPolicy(Player player) {
        if (!player.getListeningPluginChannels().contains(CHANNEL)) return;
        byte[] payload = encodePolicy(player);
        player.sendPluginMessage(this, CHANNEL, payload);
    }

    private byte[] encodePolicy(Player player) {
        JsonObject json = new JsonObject();
        json.addProperty("version", 1);
        if (getConfig().getBoolean("respect-bypass-permission", false) && player.hasPermission("atlaspolicy.bypass")) {
            json.addProperty("reset", true);
            return json.toString().getBytes(StandardCharsets.UTF_8);
        }
        PolicyValues values = resolveWorldPolicy(player.getWorld());
        json.addProperty("minimap", values.minimap);
        json.addProperty("worldMap", values.worldMap);
        json.addProperty("waypoints", values.waypoints);
        json.addProperty("message", values.message);
        return json.toString().getBytes(StandardCharsets.UTF_8);
    }

    private PolicyValues resolveWorldPolicy(World world) {
        boolean minimap = getConfig().getBoolean("minimap", true);
        boolean worldMap = getConfig().getBoolean("worldMap", true);
        boolean waypoints = getConfig().getBoolean("waypoints", true);
        String message = getConfig().getString("message", "");
        ConfigurationSection worlds = getConfig().getConfigurationSection("worlds");
        if (worlds != null && world != null) {
            ConfigurationSection section = worlds.getConfigurationSection(world.getName());
            if (section != null) {
                minimap = section.getBoolean("minimap", minimap);
                worldMap = section.getBoolean("worldMap", worldMap);
                waypoints = section.getBoolean("waypoints", waypoints);
                message = section.getString("message", message);
            }
        }
        return new PolicyValues(minimap, worldMap, waypoints, message == null ? "" : message);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage("§7Usage: §f/" + label + " <reload|status|set>");
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                reloadAndBroadcast();
                sender.sendMessage("§a[AtlasPolicy] Config reloaded and policy sent to " + Bukkit.getOnlinePlayers().size() + " online player(s).");
                return true;
            }
            case "status" -> {
                boolean minimap = getConfig().getBoolean("minimap", true);
                boolean worldMap = getConfig().getBoolean("worldMap", true);
                boolean waypoints = getConfig().getBoolean("waypoints", true);
                String message = getConfig().getString("message", "");
                sender.sendMessage("§b[AtlasPolicy]§7 minimap=§f" + minimap + "§7, worldMap=§f" + worldMap + "§7, waypoints=§f" + waypoints);
                sender.sendMessage("§7message: §f" + message);
                return true;
            }
            case "set" -> {
                if (args.length < 3) {
                    sender.sendMessage("§7Usage: §f/" + label + " set <minimap|worldMap|waypoints|all> <true|false>");
                    return true;
                }
                String target = args[1];
                String rawVal = args[2].toLowerCase(Locale.ROOT);
                if (!"true".equals(rawVal) && !"false".equals(rawVal)) {
                    sender.sendMessage("§cValue must be true or false.");
                    return true;
                }
                boolean value = Boolean.parseBoolean(rawVal);
                switch (target.toLowerCase(Locale.ROOT)) {
                    case "minimap" -> getConfig().set("minimap", value);
                    case "worldmap" -> getConfig().set("worldMap", value);
                    case "waypoints" -> getConfig().set("waypoints", value);
                    case "all" -> {
                        getConfig().set("minimap", value);
                        getConfig().set("worldMap", value);
                        getConfig().set("waypoints", value);
                    }
                    default -> {
                        sender.sendMessage("§cUnknown target: " + target + ". Use minimap, worldMap, waypoints, or all.");
                        return true;
                    }
                }
                saveConfig();
                reloadAndBroadcast();
                sender.sendMessage("§a[AtlasPolicy] Updated §f" + target + "=" + value + "§a and synced online players.");
                return true;
            }
            default -> {
                sender.sendMessage("§7Usage: §f/" + label + " <reload|status|set>");
                return true;
            }
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return filter(List.of("reload", "status", "set"), args[0]);
        }
        if (args.length == 2 && "set".equalsIgnoreCase(args[0])) {
            return filter(List.of("minimap", "worldMap", "waypoints", "all"), args[1]);
        }
        if (args.length == 3 && "set".equalsIgnoreCase(args[0])) {
            return filter(List.of("true", "false"), args[2]);
        }
        return List.of();
    }

    private static List<String> filter(List<String> options, String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return options.stream().filter(o -> o.toLowerCase(Locale.ROOT).startsWith(lower)).toList();
    }

    private record PolicyValues(boolean minimap, boolean worldMap, boolean waypoints, String message) {}
}
