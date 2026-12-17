package com.plusplus.vault;

import org.bukkit.ChatColor;
import org.bukkit.Server;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

final class Commands implements TabExecutor {

    private static final int PAGE = 10;
    private static final List<String> ECO = Arrays.asList("give", "take", "set");

    private final Plugin plugin;
    private final Server server;
    private final Bank bank;

    Commands(Plugin plugin, Bank bank) {
        this.plugin = plugin;
        this.server = plugin.getServer();
        this.bank = bank;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!bank.isOpen()) {
            sender.sendMessage(ChatColor.RED + "The economy is off");
            return true;
        }
        switch (command.getName()) {
            case "balance":
                return balance(sender, args);
            case "pay":
                return pay(sender, args);
            case "eco":
                return eco(sender, args);
            default:
                return baltop(sender, args);
        }
    }

    private boolean balance(CommandSender sender, String[] args) {
        boolean own = args.length == 0 || args.length == 1 && bank.currency(args[0]) != null;
        if (own && !(sender instanceof Player)) {
            return false;
        }
        Currency currency = currency(sender, args, own ? 0 : 1);
        if (currency == null) {
            return true;
        }
        if (own) {
            UUID self = ((Player) sender).getUniqueId();
            sender.sendMessage(ChatColor.GREEN + "Balance: " + currency.format(bank.balance(self, currency)));
            return true;
        }
        UUID target = player(sender, args[0]);
        if (target != null) {
            String balance = currency.format(bank.balance(target, currency));
            sender.sendMessage(ChatColor.GREEN + name(args[0]) + " has " + balance);
        }
        return true;
    }

    private boolean pay(CommandSender sender, String[] args) {
        if (args.length < 2 || !(sender instanceof Player)) {
            return false;
        }
        Player payer = (Player) sender;
        Currency currency = currency(sender, args, 2);
        if (currency == null) {
            return true;
        }
        UUID target = player(sender, args[0]);
        if (target == null) {
            return true;
        }
        BigDecimal amount = amount(sender, args[1], currency, false);
        if (amount == null) {
            return true;
        }
        if (target.equals(payer.getUniqueId())) {
            sender.sendMessage(ChatColor.RED + "You can't pay yourself");
            return true;
        }
        if (!bank.pay(payer.getUniqueId(), target, currency, amount)) {
            sender.sendMessage(ChatColor.RED + "You don't have " + currency.format(amount));
            return true;
        }
        sender.sendMessage(ChatColor.GREEN + "Sent " + currency.format(amount) + " to " + name(args[0]));
        Player online = server.getPlayer(target);
        if (online != null) {
            online.sendMessage(ChatColor.GREEN + payer.getName() + " sent you " + currency.format(amount));
        }
        return true;
    }

    private boolean eco(CommandSender sender, String[] args) {
        if (args.length < 3 || !ECO.contains(args[0].toLowerCase(Locale.ROOT))) {
            return false;
        }
        Currency currency = currency(sender, args, 3);
        if (currency == null) {
            return true;
        }
        UUID target = player(sender, args[1]);
        if (target == null) {
            return true;
        }
        String action = args[0].toLowerCase(Locale.ROOT);
        BigDecimal amount = amount(sender, args[2], currency, action.equals("set"));
        if (amount == null) {
            return true;
        }
        if (action.equals("give")) {
            bank.deposit(target, currency, amount);
        } else if (action.equals("set")) {
            bank.set(target, currency, amount);
        } else if (!bank.withdraw(target, currency, amount)) {
            String balance = currency.format(bank.balance(target, currency));
            sender.sendMessage(ChatColor.RED + name(args[1]) + " only has " + balance);
            return true;
        }
        String balance = currency.format(bank.balance(target, currency));
        sender.sendMessage(ChatColor.GREEN + name(args[1]) + " now has " + balance);
        return true;
    }

    private boolean baltop(CommandSender sender, String[] args) {
        int page = 1;
        String currencyName = null;
        for (String arg : args) {
            if (arg.matches("\\d{1,6}")) {
                page = Math.max(1, Integer.parseInt(arg));
            } else {
                currencyName = arg;
            }
        }
        Currency currency = currencyName == null ? bank.main() : bank.currency(currencyName);
        if (currency == null) {
            sender.sendMessage(ChatColor.RED + "Unknown currency " + currencyName);
            return true;
        }
        int shown = page;
        bank.top(currency).thenAcceptAsync(ranks -> {
            int pages = Math.max(1, (ranks.size() + PAGE - 1) / PAGE);
            int from = (Math.min(shown, pages) - 1) * PAGE;
            List<Baltop.Rank> rows = ranks.subList(from, Math.min(ranks.size(), from + PAGE));
            for (Baltop.Rank rank : rows) {
                if (rank.name() == null) {
                    String name = server.getOfflinePlayer(rank.player()).getName();
                    rank.name(name != null ? name : rank.player().toString().substring(0, 8));
                }
            }
            server.getScheduler().runTask(plugin, () -> {
                String progress = Math.min(shown, pages) + "/" + pages;
                sender.sendMessage(ChatColor.GOLD + "Top " + currency.plural() + " (" + progress + ")");
                for (int i = 0; i < rows.size(); i++) {
                    Baltop.Rank rank = rows.get(i);
                    sender.sendMessage(ChatColor.GRAY + "" + (from + i + 1) + ". " + ChatColor.WHITE + rank.name()
                            + ChatColor.GRAY + " - " + currency.format(rank.balance()));
                }
            });
        }, task -> server.getScheduler().runTaskAsynchronously(plugin, task));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        int currencyArg;
        switch (command.getName()) {
            case "balance":
                if (args.length == 1) {
                    List<String> options = new ArrayList<>(bank.currencies());
                    for (Player player : server.getOnlinePlayers()) {
                        options.add(player.getName());
                    }
                    return matching(options, args[0]);
                }
                currencyArg = 1;
                break;
            case "pay":
                currencyArg = 2;
                break;
            case "eco":
                if (args.length == 1) {
                    return matching(ECO, args[0]);
                }
                currencyArg = 3;
                break;
            default:
                currencyArg = 0;
        }
        if (args.length == currencyArg + 1) {
            return matching(bank.currencies(), args[currencyArg]);
        }
        return command.getName().equals("baltop") ? Collections.emptyList() : null;
    }

    private Currency currency(CommandSender sender, String[] args, int index) {
        if (args.length <= index) {
            return bank.main();
        }
        Currency currency = bank.currency(args[index]);
        if (currency == null) {
            sender.sendMessage(ChatColor.RED + "Unknown currency " + args[index]);
        }
        return currency;
    }

    private UUID player(CommandSender sender, String name) {
        Player online = server.getPlayerExact(name);
        UUID player = online != null ? online.getUniqueId() : bank.find(name);
        if (player == null) {
            sender.sendMessage(ChatColor.RED + "Nobody called " + name + " has played here");
        }
        return player;
    }

    private String name(String typed) {
        Player online = server.getPlayerExact(typed);
        return online != null ? online.getName() : typed;
    }

    private static BigDecimal amount(CommandSender sender, String text, Currency currency, boolean zero) {
        BigDecimal amount = parse(text);
        if (amount != null && Bank.reasonable(amount)) {
            int sign = amount.setScale(currency.decimals(), RoundingMode.DOWN).signum();
            if (sign > 0 || (zero && sign == 0)) {
                return amount;
            }
        }
        sender.sendMessage(ChatColor.RED + text + " isn't a valid amount");
        return null;
    }

    private static BigDecimal parse(String text) {
        try {
            return new BigDecimal(text.replace(",", ""));
        } catch (NumberFormatException notANumber) {
            return null;
        }
    }

    private static List<String> matching(List<String> options, String typed) {
        List<String> matches = new ArrayList<>();
        for (String option : options) {
            if (option.regionMatches(true, 0, typed, 0, typed.length())) {
                matches.add(option);
            }
        }
        return matches;
    }
}
