package com.plusplus.vault.ledger;

import java.util.UUID;

final class NameIndex {

    private static final double LOAD = 0.8;

    private long[] keys;
    private long[] his;
    private long[] los;
    private int size;

    NameIndex(int expected) {
        allocate(capacity(expected));
    }

    private NameIndex(NameIndex other) {
        keys = other.keys.clone();
        his = other.his.clone();
        los = other.los.clone();
        size = other.size;
    }

    NameIndex copy() {
        return new NameIndex(this);
    }

    int size() {
        return size;
    }

    UUID get(long key) {
        int slot = find(key);
        return slot < 0 ? null : new UUID(his[slot], los[slot]);
    }

    boolean put(long key, long hi, long lo) {
        int slot = find(key);
        if (slot >= 0 && his[slot] == hi && los[slot] == lo) {
            return false;
        }
        if (slot < 0) {
            if (size + 1 > keys.length * LOAD) {
                resize();
                slot = find(key);
            }
            slot = -1 - slot;
            keys[slot] = key;
            size++;
        }
        his[slot] = hi;
        los[slot] = lo;
        return true;
    }

    void forEach(Visitor visitor) {
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != 0) {
                visitor.visit(keys[i], his[i], los[i]);
            }
        }
    }

    private int find(long key) {
        int slot = (int) (((key >>> 32) * keys.length) >>> 32);
        while (keys[slot] != 0) {
            if (keys[slot] == key) {
                return slot;
            }
            if (++slot == keys.length) {
                slot = 0;
            }
        }
        return -1 - slot;
    }

    private void resize() {
        long[] oldKeys = keys;
        long[] oldHis = his;
        long[] oldLos = los;
        allocate(capacity(size + size / 2 + 1));
        for (int i = 0; i < oldKeys.length; i++) {
            if (oldKeys[i] != 0) {
                int slot = -1 - find(oldKeys[i]);
                keys[slot] = oldKeys[i];
                his[slot] = oldHis[i];
                los[slot] = oldLos[i];
            }
        }
    }

    private void allocate(int capacity) {
        keys = new long[capacity];
        his = new long[capacity];
        los = new long[capacity];
    }

    private static int capacity(int expected) {
        return (int) Math.min(Integer.MAX_VALUE - 8, Math.max(16, (long) (expected / LOAD) + 1));
    }

    interface Visitor {

        void visit(long key, long hi, long lo);
    }
}
