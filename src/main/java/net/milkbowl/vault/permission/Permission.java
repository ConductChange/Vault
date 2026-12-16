package net.milkbowl.vault.permission;

import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionAttachmentInfo;
import org.bukkit.plugin.Plugin;

import java.util.logging.Logger;

@SuppressWarnings("deprecation")
public abstract class Permission {

    protected static final Logger log = Logger.getLogger("Minecraft");
    protected Plugin plugin = null;

    public abstract String getName();

    public abstract boolean isEnabled();

    public abstract boolean hasSuperPermsCompat();

    @Deprecated
    public boolean has(String world, String player, String permission) {
        return playerHas(world, player, permission);
    }

    @Deprecated
    public boolean has(World world, String player, String permission) {
        return playerHas(name(world), player, permission);
    }

    public boolean has(CommandSender sender, String permission) {
        return sender.hasPermission(permission);
    }

    public boolean has(Player player, String permission) {
        return player.hasPermission(permission);
    }

    @Deprecated
    public abstract boolean playerHas(String world, String player, String permission);

    @Deprecated
    public boolean playerHas(World world, String player, String permission) {
        return playerHas(name(world), player, permission);
    }

    public boolean playerHas(String world, OfflinePlayer player, String permission) {
        return playerHas(world, player.getName(), permission);
    }

    public boolean playerHas(Player player, String permission) {
        return player.hasPermission(permission);
    }

    @Deprecated
    public abstract boolean playerAdd(String world, String player, String permission);

    @Deprecated
    public boolean playerAdd(World world, String player, String permission) {
        return playerAdd(name(world), player, permission);
    }

    public boolean playerAdd(String world, OfflinePlayer player, String permission) {
        return playerAdd(world, player.getName(), permission);
    }

    public boolean playerAdd(Player player, String permission) {
        return playerAdd(player.getWorld().getName(), player, permission);
    }

    public boolean playerAddTransient(OfflinePlayer player, String permission) throws UnsupportedOperationException {
        Player online = player.getPlayer();
        if (online == null) {
            throw new UnsupportedOperationException("Transient permissions need an online player");
        }
        return playerAddTransient(online, permission);
    }

    public boolean playerAddTransient(Player player, String permission) {
        PermissionAttachment attachment = attachment(player);
        if (attachment == null) {
            attachment = player.addAttachment(plugin);
        }
        attachment.setPermission(permission, true);
        return true;
    }

    public boolean playerAddTransient(String worldName, OfflinePlayer player, String permission) {
        return playerAddTransient(player, permission);
    }

    public boolean playerAddTransient(String worldName, Player player, String permission) {
        return playerAddTransient(player, permission);
    }

    public boolean playerRemoveTransient(String worldName, OfflinePlayer player, String permission) {
        return playerRemoveTransient(player, permission);
    }

    public boolean playerRemoveTransient(String worldName, Player player, String permission) {
        return playerRemoveTransient(player, permission);
    }

    @Deprecated
    public abstract boolean playerRemove(String world, String player, String permission);

    public boolean playerRemove(String world, OfflinePlayer player, String permission) {
        return playerRemove(world, player.getName(), permission);
    }

    @Deprecated
    public boolean playerRemove(World world, String player, String permission) {
        return playerRemove(name(world), player, permission);
    }

    public boolean playerRemove(Player player, String permission) {
        return playerRemove(player.getWorld().getName(), player, permission);
    }

    public boolean playerRemoveTransient(OfflinePlayer player, String permission) {
        Player online = player.getPlayer();
        return online != null && playerRemoveTransient(online, permission);
    }

    public boolean playerRemoveTransient(Player player, String permission) {
        PermissionAttachment attachment = attachment(player);
        if (attachment == null) {
            return false;
        }
        attachment.unsetPermission(permission);
        return true;
    }

    public abstract boolean groupHas(String world, String group, String permission);

    public boolean groupHas(World world, String group, String permission) {
        return groupHas(name(world), group, permission);
    }

    public abstract boolean groupAdd(String world, String group, String permission);

    public boolean groupAdd(World world, String group, String permission) {
        return groupAdd(name(world), group, permission);
    }

    public abstract boolean groupRemove(String world, String group, String permission);

    public boolean groupRemove(World world, String group, String permission) {
        return groupRemove(name(world), group, permission);
    }

    @Deprecated
    public abstract boolean playerInGroup(String world, String player, String group);

    @Deprecated
    public boolean playerInGroup(World world, String player, String group) {
        return playerInGroup(name(world), player, group);
    }

    public boolean playerInGroup(String world, OfflinePlayer player, String group) {
        return playerInGroup(world, player.getName(), group);
    }

    public boolean playerInGroup(Player player, String group) {
        return playerInGroup(player.getWorld().getName(), player, group);
    }

    @Deprecated
    public abstract boolean playerAddGroup(String world, String player, String group);

    @Deprecated
    public boolean playerAddGroup(World world, String player, String group) {
        return playerAddGroup(name(world), player, group);
    }

    public boolean playerAddGroup(String world, OfflinePlayer player, String group) {
        return playerAddGroup(world, player.getName(), group);
    }

    public boolean playerAddGroup(Player player, String group) {
        return playerAddGroup(player.getWorld().getName(), player, group);
    }

    @Deprecated
    public abstract boolean playerRemoveGroup(String world, String player, String group);

    @Deprecated
    public boolean playerRemoveGroup(World world, String player, String group) {
        return playerRemoveGroup(name(world), player, group);
    }

    public boolean playerRemoveGroup(String world, OfflinePlayer player, String group) {
        return playerRemoveGroup(world, player.getName(), group);
    }

    public boolean playerRemoveGroup(Player player, String group) {
        return playerRemoveGroup(player.getWorld().getName(), player, group);
    }

    @Deprecated
    public abstract String[] getPlayerGroups(String world, String player);

    @Deprecated
    public String[] getPlayerGroups(World world, String player) {
        return getPlayerGroups(name(world), player);
    }

    public String[] getPlayerGroups(String world, OfflinePlayer player) {
        return getPlayerGroups(world, player.getName());
    }

    public String[] getPlayerGroups(Player player) {
        return getPlayerGroups(player.getWorld().getName(), player);
    }

    @Deprecated
    public abstract String getPrimaryGroup(String world, String player);

    @Deprecated
    public String getPrimaryGroup(World world, String player) {
        return getPrimaryGroup(name(world), player);
    }

    public String getPrimaryGroup(String world, OfflinePlayer player) {
        return getPrimaryGroup(world, player.getName());
    }

    public String getPrimaryGroup(Player player) {
        return getPrimaryGroup(player.getWorld().getName(), player);
    }

    public abstract String[] getGroups();

    public abstract boolean hasGroupSupport();

    private PermissionAttachment attachment(Player player) {
        for (PermissionAttachmentInfo info : player.getEffectivePermissions()) {
            PermissionAttachment attachment = info.getAttachment();
            if (attachment != null && attachment.getPlugin() == plugin) {
                return attachment;
            }
        }
        return null;
    }

    private static String name(World world) {
        return world == null ? null : world.getName();
    }
}
