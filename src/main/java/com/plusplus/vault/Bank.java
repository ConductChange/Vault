package com.plusplus.vault;

import com.plusplus.vault.api.VaultApi;
import com.plusplus.vault.ledger.Ledger;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public final class Bank implements VaultApi {

    private static final int DIGITS = 1000;

    private final Ledger ledger;
    private final Baltop baltop;
    private volatile Map<String, Currency> currencies = Collections.emptyMap();
    private volatile Currency main;
    private volatile boolean open = true;

    public Bank(Ledger ledger, Baltop baltop) {
        this.ledger = ledger;
        this.baltop = baltop;
    }

    public void currencies(Collection<Currency> all, Currency main) {
        Map<String, Currency> map = new LinkedHashMap<>();
        for (Currency currency : all) {
            ledger.start(currency.id(), currency.start());
            map.put(currency.name().toLowerCase(Locale.ROOT), currency);
        }
        currencies = Collections.unmodifiableMap(map);
        this.main = main;
        baltop.clear();
    }

    public Collection<Currency> all() {
        return currencies.values();
    }

    public Currency main() {
        return main;
    }

    public Currency currency(String name) {
        return currencies.get(name.toLowerCase(Locale.ROOT));
    }

    public boolean isOpen() {
        return open;
    }

    public void close() {
        open = false;
    }

    @Override
    public UUID find(String name) {
        return ledger.player(name);
    }

    public void remember(String name, UUID player) {
        ledger.name(name, player);
    }

    public boolean known(UUID player) {
        return ledger.holds(player);
    }

    public boolean open(UUID player, Currency currency) {
        return ledger.open(currency.id(), player);
    }

    public BigDecimal balance(UUID player, Currency currency) {
        return ledger.get(currency.id(), player);
    }

    public boolean has(UUID player, Currency currency, BigDecimal amount) {
        return ledger.has(currency.id(), player, check(amount));
    }

    public BigDecimal deposit(UUID player, Currency currency, BigDecimal amount) {
        return ledger.add(currency.id(), player, check(amount));
    }

    public boolean withdraw(UUID player, Currency currency, BigDecimal amount) {
        return ledger.take(currency.id(), player, check(amount));
    }

    public boolean pay(UUID from, UUID to, Currency currency, BigDecimal amount) {
        return ledger.transfer(currency.id(), from, to, check(amount));
    }

    public void set(UUID player, Currency currency, BigDecimal amount) {
        ledger.set(currency.id(), player, check(amount));
    }

    public CompletableFuture<List<Baltop.Rank>> top(Currency currency) {
        return open ? baltop.top(currency.id()) : closed();
    }

    public CompletableFuture<BigDecimal> total(Currency currency) {
        return open ? baltop.total(currency.id()) : closed();
    }

    @Override
    public List<String> currencies() {
        List<String> names = new ArrayList<>();
        for (Currency currency : all()) {
            names.add(currency.name());
        }
        return names;
    }

    @Override
    public String defaultCurrency() {
        return main.name();
    }

    @Override
    public BigDecimal balance(UUID player, String currency) {
        return balance(player, require(currency));
    }

    @Override
    public boolean has(UUID player, String currency, BigDecimal amount) {
        return has(player, require(currency), amount);
    }

    @Override
    public void deposit(UUID player, String currency, BigDecimal amount) {
        deposit(player, require(currency), amount);
    }

    @Override
    public boolean withdraw(UUID player, String currency, BigDecimal amount) {
        return withdraw(player, require(currency), amount);
    }

    @Override
    public boolean pay(UUID from, UUID to, String currency, BigDecimal amount) {
        return pay(from, to, require(currency), amount);
    }

    @Override
    public void set(UUID player, String currency, BigDecimal amount) {
        set(player, require(currency), amount);
    }

    @Override
    public String format(String currency, BigDecimal amount) {
        return require(currency).format(amount);
    }

    @Override
    public CompletableFuture<BigDecimal> total(String currency) {
        return total(require(currency));
    }

    @Override
    public int decimals(String currency) {
        return require(currency).decimals();
    }

    @Override
    public BigDecimal starting(String currency) {
        return require(currency).start();
    }

    @Override
    public CompletableFuture<List<UUID>> top(String currency) {
        return top(require(currency)).thenApply(ranks -> {
            List<UUID> players = new ArrayList<>(ranks.size());
            for (Baltop.Rank rank : ranks) {
                players.add(rank.player());
            }
            return players;
        });
    }

    static boolean reasonable(BigDecimal amount) {
        return amount.scale() <= DIGITS && amount.precision() - amount.scale() <= DIGITS;
    }

    private static <T> CompletableFuture<T> closed() {
        CompletableFuture<T> closed = new CompletableFuture<>();
        closed.completeExceptionally(new IllegalStateException("Vault is closed"));
        return closed;
    }

    private Currency require(String name) {
        Currency currency = currency(name);
        if (currency == null) {
            throw new IllegalArgumentException("Unknown currency " + name);
        }
        return currency;
    }

    private BigDecimal check(BigDecimal amount) {
        if (!open) {
            throw new IllegalStateException("Vault is closed");
        }
        if (amount.signum() < 0) {
            throw new IllegalArgumentException("Amounts can't be negative");
        }
        if (!reasonable(amount)) {
            throw new IllegalArgumentException("Amounts are limited to " + DIGITS + " digits");
        }
        return amount;
    }
}
