package com.plusplus.vault;

import net.milkbowl.vault.permission.Permission;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class VaultPlugin extends JavaPlugin implements Listener {

    private final List<String> problems = new CopyOnWriteArrayList<>();
    private Hook hook;

    @Override
    public void onEnable() {
        getServer().getServicesManager().register(Permission.class, new SuperPerms(this), this, ServicePriority.Lowest);
        getServer().getPluginManager().registerEvents(this, this);
        Plugin plusPlus = getServer().getPluginManager().getPlugin("PlusPlus");
        if (plusPlus == null || !plusPlus.isEnabled() || older(plusPlus.getDescription().getVersion(), 1, 1, 0)) {
            problem("Vault needs PlusPlus 1.1.0 or newer, the economy is off");
            return;
        }
        try {
            hook = new Hook(this);
        } catch (IOException | RuntimeException e) {
            getLogger().log(Level.SEVERE, "Couldn't load balances", e);
            problem("Vault couldn't load balances, the economy is off");
        }
    }

    @Override
    public void onDisable() {
        if (hook != null) {
            hook.close();
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (player.isOp()) {
            for (String problem : problems) {
                player.sendMessage(ChatColor.RED + problem);
            }
        }
    }

    void problem(String message) {
        problems.add(message);
        getServer().getConsoleSender().sendMessage(ChatColor.RED + "[Vault] " + message);
    }

    static boolean older(String version, int... wanted) {
        Matcher numbers = Pattern.compile("\\d{1,9}").matcher(version);
        for (int number : wanted) {
            int part = numbers.find() ? Integer.parseInt(numbers.group()) : 0;
            if (part != number) {
                return part < number;
            }
        }
        return false;
    }
}
