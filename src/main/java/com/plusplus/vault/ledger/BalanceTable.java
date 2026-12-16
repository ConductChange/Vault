package com.plusplus.vault.ledger;

import java.math.BigInteger;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

final class BalanceTable {

    static final long BIG = -1;
    private static final double LOAD = 0.8;
    private static final BigInteger MAX = BigInteger.valueOf(Long.MAX_VALUE);

    private final Map<UUID, BigInteger> big;
    private long[] his;
    private long[] los;
    private long[] values;
    private boolean[] used;
    private int size;

    BalanceTable(int expected) {
        big = new HashMap<>();
        allocate(capacity(expected));
    }

    private BalanceTable(BalanceTable other) {
        big = new HashMap<>(other.big);
        his = other.his.clone();
        los = other.los.clone();
        values = other.values.clone();
        used = other.used.clone();
        size = other.size;
    }

    BalanceTable copy() {
        return new BalanceTable(this);
    }

    int size() {
        return size;
    }

    boolean contains(long hi, long lo) {
        return find(hi, lo) >= 0;
    }

    BigInteger get(long hi, long lo) {
        int slot = find(hi, lo);
        if (slot < 0) {
            return BigInteger.ZERO;
        }
        return values[slot] == BIG ? big.get(new UUID(hi, lo)) : BigInteger.valueOf(values[slot]);
    }

    void set(long hi, long lo, BigInteger value) {
        if (value.compareTo(MAX) <= 0) {
            set(hi, lo, value.longValue());
        } else {
            set(hi, lo, BIG);
            big.put(new UUID(hi, lo), value);
        }
    }

    void set(long hi, long lo, long value) {
        int slot = find(hi, lo);
        if (slot < 0) {
            if (size + 1 > values.length * LOAD) {
                resize();
                slot = find(hi, lo);
            }
            slot = -1 - slot;
            his[slot] = hi;
            los[slot] = lo;
            used[slot] = true;
            size++;
        } else if (values[slot] == BIG && value != BIG) {
            big.remove(new UUID(hi, lo));
        }
        values[slot] = value;
    }

    BigInteger rescale(int shift) {
        if (shift == 0) {
            return BigInteger.ZERO;
        }
        BigInteger factor = BigInteger.TEN.pow(Math.abs(shift));
        BigInteger lost = BigInteger.ZERO;
        for (int i = 0; i < values.length; i++) {
            if (!used[i]) {
                continue;
            }
            BigInteger value = get(his[i], los[i]);
            if (shift > 0) {
                value = value.multiply(factor);
            } else {
                BigInteger[] parts = value.divideAndRemainder(factor);
                value = parts[0];
                lost = lost.add(parts[1]);
            }
            set(his[i], los[i], value);
        }
        return lost;
    }

    void forEach(Visitor visitor) {
        for (int i = 0; i < values.length; i++) {
            if (used[i]) {
                long value = values[i];
                visitor.visit(his[i], los[i], value, value == BIG ? big.get(new UUID(his[i], los[i])) : null);
            }
        }
    }

    private int find(long hi, long lo) {
        int slot = (int) (((Hashing.mix(hi * 31 + lo) >>> 32) * values.length) >>> 32);
        while (used[slot]) {
            if (his[slot] == hi && los[slot] == lo) {
                return slot;
            }
            if (++slot == values.length) {
                slot = 0;
            }
        }
        return -1 - slot;
    }

    private void resize() {
        long[] oldHis = his;
        long[] oldLos = los;
        long[] oldValues = values;
        boolean[] oldUsed = used;
        allocate(capacity(size + size / 2 + 1));
        for (int i = 0; i < oldValues.length; i++) {
            if (oldUsed[i]) {
                int slot = -1 - find(oldHis[i], oldLos[i]);
                his[slot] = oldHis[i];
                los[slot] = oldLos[i];
                values[slot] = oldValues[i];
                used[slot] = true;
            }
        }
    }

    private void allocate(int capacity) {
        his = new long[capacity];
        los = new long[capacity];
        values = new long[capacity];
        used = new boolean[capacity];
    }

    private static int capacity(int expected) {
        return (int) Math.min(Integer.MAX_VALUE - 8, Math.max(16, (long) (expected / LOAD) + 1));
    }

    interface Visitor {

        void visit(long hi, long lo, long value, BigInteger big);
    }
}
