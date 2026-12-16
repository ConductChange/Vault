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
import java.util.function.BiConsumer;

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
        return ranking(currency).thenApply(board -> board.ranks);
    }

    public CompletableFuture<BigDecimal> total(int currency) {
        return ranking(currency).thenApply(board -> board.total);
    }

    private CompletableFuture<Board> ranking(int currency) {
        return rankings.compute(currency, (id, ranking) -> ranking != null && ranking.usable()
                ? ranking : new Ranking(CompletableFuture.supplyAsync(() -> rank(id), async))).board;
    }

    public void clear() {
        rankings.clear();
    }

    private Board rank(int currency) {
        Tally tally = new Tally();
        ledger.forEachBalance(currency, tally);
        List<Rank> ranks = new ArrayList<>(tally.heap);
        ranks.sort(RICHER.reversed());
        return new Board(Collections.unmodifiableList(ranks), tally.total);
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

    private static final class Tally implements BiConsumer<UUID, BigDecimal> {

        final PriorityQueue<Rank> heap = new PriorityQueue<>(SIZE + 1, RICHER);
        BigDecimal total = BigDecimal.ZERO;

        @Override
        public void accept(UUID player, BigDecimal balance) {
            total = total.add(balance);
            if (heap.size() < SIZE) {
                heap.add(new Rank(player, balance));
            } else if (heap.peek().balance.compareTo(balance) < 0) {
                heap.poll();
                heap.add(new Rank(player, balance));
            }
        }
    }

    private static final class Board {

        final List<Rank> ranks;
        final BigDecimal total;

        Board(List<Rank> ranks, BigDecimal total) {
            this.ranks = ranks;
            this.total = total;
        }
    }

    private static final class Ranking {

        final long made = System.nanoTime();
        final CompletableFuture<Board> board;

        Ranking(CompletableFuture<Board> board) {
            this.board = board;
        }

        boolean usable() {
            return !board.isCompletedExceptionally() && System.nanoTime() - made < FRESH;
        }
    }
}
