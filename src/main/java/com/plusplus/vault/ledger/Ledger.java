package com.plusplus.vault.ledger;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

public final class Ledger {

    private static final int FRAME = 1 << 16;

    private final List<Column> columns = new ArrayList<>();
    private final Buffer journal = new Buffer();
    private NameIndex names = new NameIndex(16);

    public synchronized int id(String currency) {
        for (int id = 0; id < columns.size(); id++) {
            Column column = columns.get(id);
            if (column != null && column.name.equalsIgnoreCase(currency)) {
                return id;
            }
        }
        return -1;
    }

    public synchronized int decimals(int id) {
        return columns.get(id).decimals;
    }

    public synchronized List<String> currencies() {
        List<String> names = new ArrayList<>();
        for (Column column : columns) {
            if (column != null) {
                names.add(column.name);
            }
        }
        return names;
    }

    public synchronized int define(String currency, int decimals) {
        int id = id(currency);
        if (id < 0) {
            id = columns.size();
            columns.add(new Column(id, currency, decimals, new BalanceTable(16)));
            Records.currency(journal, id, currency, decimals, 0);
        }
        return id;
    }

    public synchronized BigInteger rescale(int id, int decimals) {
        Column column = columns.get(id);
        BigInteger lost = column.table.rescale(decimals - column.decimals);
        column.decimals = decimals;
        Records.currency(journal, id, column.name, decimals, 0);
        return lost;
    }

    public synchronized BigDecimal get(int id, UUID player) {
        Column column = columns.get(id);
        return new BigDecimal(column.units(player), column.decimals);
    }

    public synchronized boolean has(int id, UUID player, BigDecimal amount) {
        Column column = columns.get(id);
        return column.units(player).compareTo(column.units(amount)) >= 0;
    }

    public synchronized void set(int id, UUID player, BigDecimal amount) {
        Column column = columns.get(id);
        write(column, player, column.units(amount));
    }

    public synchronized BigDecimal add(int id, UUID player, BigDecimal amount) {
        Column column = columns.get(id);
        BigInteger units = column.units(player).add(column.units(amount));
        write(column, player, units);
        return new BigDecimal(units, column.decimals);
    }

    public synchronized boolean take(int id, UUID player, BigDecimal amount) {
        Column column = columns.get(id);
        BigInteger units = column.units(player).subtract(column.units(amount));
        if (units.signum() < 0) {
            return false;
        }
        write(column, player, units);
        return true;
    }

    public synchronized boolean transfer(int id, UUID from, UUID to, BigDecimal amount) {
        if (!take(id, from, amount)) {
            return false;
        }
        add(id, to, amount);
        return true;
    }

    public synchronized boolean holds(UUID player) {
        for (Column column : columns) {
            long hi = player.getMostSignificantBits();
            long lo = player.getLeastSignificantBits();
            if (column != null && column.table.contains(hi, lo)) {
                return true;
            }
        }
        return false;
    }

    public synchronized UUID player(String name) {
        return names.get(Hashing.name(name));
    }

    public synchronized void name(String name, UUID player) {
        long key = Hashing.name(name);
        if (names.put(key, player.getMostSignificantBits(), player.getLeastSignificantBits())) {
            Records.name(journal, key, player.getMostSignificantBits(), player.getLeastSignificantBits());
        }
    }

    public synchronized void start(int id, BigDecimal start) {
        columns.get(id).start = start;
    }

    public synchronized boolean open(int id, UUID player) {
        Column column = columns.get(id);
        if (column.has(player)) {
            return false;
        }
        write(column, player, column.units(column.start));
        return true;
    }

    public void forEachBalance(int id, BiConsumer<UUID, BigDecimal> action) {
        BalanceTable copy;
        int decimals;
        synchronized (this) {
            copy = table(id).copy();
            decimals = columns.get(id).decimals;
        }
        copy.forEach((hi, lo, value, big) ->
                action.accept(new UUID(hi, lo),
                        new BigDecimal(big != null ? big : BigInteger.valueOf(value), decimals)));
    }

    synchronized byte[] drain() {
        if (journal.size() == 0) {
            return null;
        }
        byte[] payload = journal.toArray();
        journal.clear();
        return payload;
    }

    void writeSnapshot(int gen, OutputStream out) throws IOException {
        List<Column> copies = new ArrayList<>();
        NameIndex index;
        synchronized (this) {
            for (Column column : columns) {
                if (column != null) {
                    copies.add(column.copy());
                }
            }
            index = names.copy();
        }
        Buffer buffer = new Buffer();
        Records.gen(buffer, gen, index.size());
        for (Column column : copies) {
            Records.currency(buffer, column.id, column.name, column.decimals, column.table.size());
        }
        try {
            index.forEach((key, hi, lo) -> {
                Records.name(buffer, key, hi, lo);
                spill(out, buffer);
            });
            for (Column column : copies) {
                column.table.forEach((hi, lo, value, big) -> {
                    Records.balance(buffer, column.id, hi, lo, value, big);
                    spill(out, buffer);
                });
            }
        } catch (UncheckedIOException e) {
            throw e.getCause();
        }
        Records.end(buffer);
        Frames.write(out, buffer);
    }

    synchronized void restoreNames(int expected) {
        if (names.size() == 0) {
            names = new NameIndex(expected);
        }
    }

    synchronized void restoreCurrency(int id, String name, int decimals, int size) {
        while (columns.size() <= id) {
            columns.add(null);
        }
        Column column = columns.get(id);
        if (column == null) {
            columns.set(id, new Column(id, name, decimals, new BalanceTable(size)));
            return;
        }
        column.table.rescale(decimals - column.decimals);
        column.decimals = decimals;
    }

    synchronized void restoreBalance(int id, long hi, long lo, long value, BigInteger big) throws IOException {
        if (id >= columns.size() || columns.get(id) == null) {
            throw new Frames.Damaged();
        }
        if (big != null) {
            table(id).set(hi, lo, big);
        } else {
            table(id).set(hi, lo, value);
        }
    }

    synchronized void restoreName(long key, long hi, long lo) {
        names.put(key, hi, lo);
    }

    private void write(Column column, UUID player, BigInteger units) {
        long hi = player.getMostSignificantBits();
        long lo = player.getLeastSignificantBits();
        column.table.set(hi, lo, units);
        Records.balance(journal, column.id, hi, lo, units);
    }

    private static void spill(OutputStream out, Buffer buffer) {
        if (buffer.size() >= FRAME) {
            try {
                Frames.write(out, buffer);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }

    private BalanceTable table(int id) {
        return columns.get(id).table;
    }

    private static final class Column {

        final int id;
        final String name;
        final BalanceTable table;
        int decimals;
        BigDecimal start = BigDecimal.ZERO;

        Column(int id, String name, int decimals, BalanceTable table) {
            this.id = id;
            this.name = name;
            this.decimals = decimals;
            this.table = table;
        }

        Column copy() {
            Column copy = new Column(id, name, decimals, table.copy());
            copy.start = start;
            return copy;
        }

        boolean has(UUID player) {
            return table.contains(player.getMostSignificantBits(), player.getLeastSignificantBits());
        }

        BigInteger units(UUID player) {
            if (!has(player)) {
                return units(start);
            }
            return table.get(player.getMostSignificantBits(), player.getLeastSignificantBits());
        }

        BigInteger units(BigDecimal amount) {
            return amount.movePointRight(decimals).setScale(0, RoundingMode.DOWN).toBigInteger();
        }
    }
}
