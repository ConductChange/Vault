package com.plusplus.vault.api;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface VaultApi {

    List<String> currencies();

    String defaultCurrency();

    BigDecimal balance(UUID player, String currency);

    boolean has(UUID player, String currency, BigDecimal amount);

    void deposit(UUID player, String currency, BigDecimal amount);

    boolean withdraw(UUID player, String currency, BigDecimal amount);

    boolean pay(UUID from, UUID to, String currency, BigDecimal amount);

    void set(UUID player, String currency, BigDecimal amount);

    String format(String currency, BigDecimal amount);

    CompletableFuture<List<UUID>> top(String currency);

    CompletableFuture<BigDecimal> total(String currency);

    UUID find(String name);

    int decimals(String currency);

    BigDecimal starting(String currency);
}
