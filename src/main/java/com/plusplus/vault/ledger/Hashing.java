package com.plusplus.vault.ledger;

final class Hashing {

    private Hashing() {
    }

    static long mix(long hash) {
        hash ^= hash >>> 33;
        hash *= 0xff51afd7ed558ccdL;
        hash ^= hash >>> 33;
        hash *= 0xc4ceb9fe1a85ec53L;
        return hash ^ hash >>> 33;
    }

    static long name(String name) {
        long hash = 0xcbf29ce484222325L;
        for (int i = 0; i < name.length(); i++) {
            hash ^= Character.toLowerCase(name.charAt(i));
            hash *= 0x100000001b3L;
        }
        hash = mix(hash);
        return hash == 0 ? 1 : hash;
    }
}
