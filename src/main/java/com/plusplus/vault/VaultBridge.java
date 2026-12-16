package com.plusplus.vault;

import net.milkbowl.vault.economy.AbstractEconomy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.OfflinePlayer;
import org.bukkit.Server;
import org.bukkit.entity.Player;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

final class VaultBridge extends AbstractEconomy {

    private static final EconomyResponse NO_BANKS =
            new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks are not supported");

    private final Bank bank;
    private final Server server;

    VaultBridge(Bank bank, Server server) {
        this.bank = bank;
        this.server = server;
    }

    @Override
    public boolean isEnabled() {
        return bank.isOpen();
    }

    @Override
    public String getName() {
        return "PlusPlus";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return bank.main().decimals();
    }

    @Override
    public String format(double amount) {
        return finite(amount) ? bank.main().format(BigDecimal.valueOf(amount)) : String.valueOf(amount);
    }

    @Override
    public String currencyNamePlural() {
        return bank.main().plural();
    }

    @Override
    public String currencyNameSingular() {
        return bank.main().singular();
    }

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        return bank.known(player.getUniqueId());
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    public boolean hasAccount(String playerName) {
        return find(playerName) != null;
    }

    @Override
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        return balance(player.getUniqueId());
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    public double getBalance(String playerName) {
        UUID player = find(playerName);
        return player == null ? 0 : balance(player);
    }

    @Override
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        return has(player.getUniqueId(), amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    public boolean has(String playerName, double amount) {
        UUID player = find(playerName);
        return player != null ? has(player, amount) : amount <= 0;
    }

    @Override
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        return withdraw(player.getUniqueId(), amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdraw(account(playerName), amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        return deposit(player.getUniqueId(), amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return deposit(account(playerName), amount);
    }

    @Override
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        if (player.getName() != null) {
            bank.remember(player.getName(), player.getUniqueId());
        }
        return bank.isOpen() && bank.open(player.getUniqueId(), bank.main());
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    @Override
    public boolean createPlayerAccount(String playerName) {
        return bank.isOpen() && bank.open(account(playerName), bank.main());
    }

    @Override
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    @Override
    public EconomyResponse createBank(String name, String player) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse isBankOwner(String name, String playerName) {
        return NO_BANKS;
    }

    @Override
    public EconomyResponse isBankMember(String name, String playerName) {
        return NO_BANKS;
    }

    @Override
    public List<String> getBanks() {
        return Collections.emptyList();
    }

    private double balance(UUID player) {
        return bank.isOpen() ? number(bank.balance(player, bank.main())) : 0;
    }

    private boolean has(UUID player, double amount) {
        if (amount <= 0) {
            return true;
        }
        Currency currency = bank.main();
        return finite(amount) && bank.isOpen() && bank.has(player, currency, rounded(amount, currency));
    }

    private EconomyResponse withdraw(UUID player, double amount) {
        EconomyResponse refused = refuse(amount);
        if (refused != null) {
            return refused;
        }
        Currency currency = bank.main();
        BigDecimal taken = rounded(amount, currency);
        boolean done = bank.withdraw(player, currency, taken);
        double balance = number(bank.balance(player, currency));
        return done ? new EconomyResponse(taken.doubleValue(), balance, ResponseType.SUCCESS, null)
                : new EconomyResponse(0, balance, ResponseType.FAILURE, "Insufficient funds");
    }

    private EconomyResponse deposit(UUID player, double amount) {
        EconomyResponse refused = refuse(amount);
        if (refused != null) {
            return refused;
        }
        Currency currency = bank.main();
        BigDecimal given = rounded(amount, currency);
        BigDecimal balance = bank.deposit(player, currency, given);
        return new EconomyResponse(given.doubleValue(), number(balance), ResponseType.SUCCESS, null);
    }

    private EconomyResponse refuse(double amount) {
        if (!bank.isOpen()) {
            return new EconomyResponse(0, 0, ResponseType.FAILURE, "The economy is off");
        }
        if (!finite(amount)) {
            return new EconomyResponse(0, 0, ResponseType.FAILURE, "That isn't a number");
        }
        if (amount < 0) {
            return new EconomyResponse(0, 0, ResponseType.FAILURE, "Amounts can't be negative");
        }
        return null;
    }

    private UUID find(String name) {
        Player online = server.getPlayerExact(name);
        return online != null ? online.getUniqueId() : bank.find(name);
    }

    private UUID account(String name) {
        UUID player = find(name);
        if (player == null) {
            player = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
            bank.remember(name, player);
        }
        return player;
    }

    private static BigDecimal rounded(double amount, Currency currency) {
        return BigDecimal.valueOf(amount).setScale(currency.decimals(), RoundingMode.HALF_EVEN);
    }

    private static boolean finite(double amount) {
        return !Double.isNaN(amount) && !Double.isInfinite(amount);
    }

    private static double number(BigDecimal amount) {
        double value = amount.doubleValue();
        return Double.isInfinite(value) ? Double.MAX_VALUE : value;
    }
}
