package com.plusplus.vault;

import com.plusplus.vault.ledger.Ledger;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

public final class Baltop {

    private static final int SIZE = 1000;
    private static final long FRESH = TimeUnit.SECONDS.toNanos(60);
    private static final Comparator<Rank> RICHER = Comparator.comparing(Rank::balance);

    private final Ledger ledger;
    private final Executor async;
    private final Map<Integer, Ranking> rankings = new ConcurrentHashMap<>();

    public Baltop(Ledger ledger, Executor async) {
        this.ledger = ledger;
        this.async = async;
    }

    public CompletableFuture<List<Rank>> top(int currency) {
        return rankings.compute(currency, (id, ranking) -> ranking != null && ranking.usable()
                ? ranking : new Ranking(CompletableFuture.supplyAsync(() -> rank(id), async))).ranks;
    }

    public void clear() {
        rankings.clear();
    }

    private List<Rank> rank(int currency) {
        PriorityQueue<Rank> heap = new PriorityQueue<>(SIZE + 1, RICHER);
        ledger.forEachBalance(currency, (player, balance) -> {
            if (heap.size() < SIZE) {
                heap.add(new Rank(player, balance));
            } else if (heap.peek().balance.compareTo(balance) < 0) {
                heap.poll();
                heap.add(new Rank(player, balance));
            }
        });
        List<Rank> ranks = new ArrayList<>(heap);
        ranks.sort(RICHER.reversed());
        return Collections.unmodifiableList(ranks);
    }

    public static final class Rank {

        private final UUID player;
        private final BigDecimal balance;
        private volatile String name;

        Rank(UUID player, BigDecimal balance) {
            this.player = player;
            this.balance = balance;
        }

        public UUID player() {
            return player;
        }

        public BigDecimal balance() {
            return balance;
        }

        public String name() {
            return name;
        }

        public void name(String name) {
            this.name = name;
        }
    }

    private static final class Ranking {

        final long made = System.nanoTime();
        final CompletableFuture<List<Rank>> ranks;

        Ranking(CompletableFuture<List<Rank>> ranks) {
            this.ranks = ranks;
        }

        boolean usable() {
            return !ranks.isCompletedExceptionally() && System.nanoTime() - made < FRESH;
        }
    }
}
