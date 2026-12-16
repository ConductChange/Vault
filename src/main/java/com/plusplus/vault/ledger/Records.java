package com.plusplus.vault.ledger;

import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;

final class Records {

    private static final int END = 0;
    private static final int GEN = 1;
    private static final int CURRENCY = 2;
    private static final int BALANCE = 3;
    private static final int NAME = 4;

    private Records() {
    }

    static void gen(Buffer out, int gen, int names) {
        out.writeByte(GEN);
        out.writeVarInt(gen);
        out.writeVarInt(names);
    }

    static void currency(Buffer out, int id, String name, int decimals, int size) {
        out.writeByte(CURRENCY);
        out.writeVarInt(id);
        out.writeString(name);
        out.writeVarInt(decimals);
        out.writeVarInt(size);
    }

    static void balance(Buffer out, int id, long hi, long lo, long value, BigInteger big) {
        out.writeByte(BALANCE);
        out.writeVarInt(id);
        out.writeLong(hi);
        out.writeLong(lo);
        if (big != null) {
            byte[] bytes = big.toByteArray();
            out.writeBytes(bytes, bytes[0] == 0 ? 1 : 0);
            return;
        }
        int length = (Long.SIZE - Long.numberOfLeadingZeros(value) + 7) / Byte.SIZE;
        out.writeVarInt(length);
        for (int shift = (length - 1) * 8; shift >= 0; shift -= 8) {
            out.writeByte((int) (value >>> shift));
        }
    }

    static void balance(Buffer out, int id, long hi, long lo, BigInteger value) {
        if (value.bitLength() < 64) {
            balance(out, id, hi, lo, value.longValue(), null);
        } else {
            balance(out, id, hi, lo, 0, value);
        }
    }

    static void name(Buffer out, long key, long hi, long lo) {
        out.writeByte(NAME);
        out.writeLong(key);
        out.writeLong(hi);
        out.writeLong(lo);
    }

    static void end(Buffer out) {
        out.writeByte(END);
    }

    static void read(byte[] payload, Handler handler) throws IOException {
        Reader in = new Reader(payload);
        while (in.more()) {
            int type = in.readByte();
            switch (type) {
                case END:
                    handler.end();
                    break;
                case GEN:
                    handler.gen(in.readVarInt(), in.readVarInt());
                    break;
                case CURRENCY:
                    handler.currency(in.readVarInt(), in.readString(), in.readVarInt(), in.readVarInt());
                    break;
                case BALANCE:
                    int id = in.readVarInt();
                    long hi = in.readLong();
                    long lo = in.readLong();
                    int length = in.readVarInt();
                    if (length < Long.BYTES) {
                        handler.balance(id, hi, lo, in.readUnsigned(length), null);
                    } else {
                        handler.balance(id, hi, lo, BalanceTable.BIG, new BigInteger(1, in.readBytes(length)));
                    }
                    break;
                case NAME:
                    handler.name(in.readLong(), in.readLong(), in.readLong());
                    break;
                default:
                    throw new Frames.Damaged();
            }
        }
    }

    interface Handler {

        void gen(int gen, int names);

        void currency(int id, String name, int decimals, int size) throws IOException;

        void balance(int id, long hi, long lo, long value, BigInteger big) throws IOException;

        void name(long key, long hi, long lo);

        void end();
    }

    private static final class Reader {

        private final byte[] bytes;
        private int at;

        Reader(byte[] bytes) {
            this.bytes = bytes;
        }

        boolean more() {
            return at < bytes.length;
        }

        int readByte() throws IOException {
            if (at >= bytes.length) {
                throw new Frames.Damaged();
            }
            return bytes[at++] & 0xFF;
        }

        int readVarInt() throws IOException {
            int value = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = readByte();
                value |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    return value;
                }
            }
            throw new Frames.Damaged();
        }

        long readLong() throws IOException {
            return readUnsigned(8);
        }

        long readUnsigned(int length) throws IOException {
            long value = 0;
            for (int i = 0; i < length; i++) {
                value = value << 8 | readByte();
            }
            return value;
        }

        byte[] readBytes(int length) throws IOException {
            if (length < 0 || length > bytes.length - at) {
                throw new Frames.Damaged();
            }
            byte[] value = new byte[length];
            System.arraycopy(bytes, at, value, 0, length);
            at += length;
            return value;
        }

        String readString() throws IOException {
            return new String(readBytes(readVarInt()), StandardCharsets.UTF_8);
        }
    }
}
