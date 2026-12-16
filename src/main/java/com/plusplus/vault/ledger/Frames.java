package com.plusplus.vault.ledger;

import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.util.zip.CRC32;

final class Frames {

    private static final int MAX = 1 << 26;

    private Frames() {
    }

    static byte[] frame(byte[] payload, int length) {
        byte[] frame = new byte[length + 8];
        writeInt(frame, 0, length);
        writeInt(frame, 4, crc(payload, length));
        System.arraycopy(payload, 0, frame, 8, length);
        return frame;
    }

    static void write(OutputStream out, Buffer buffer) throws IOException {
        if (buffer.size() == 0) {
            return;
        }
        out.write(frame(buffer.array(), buffer.size()));
        buffer.clear();
    }

    static byte[] read(DataInputStream in) throws IOException {
        int length;
        try {
            length = in.readInt();
        } catch (EOFException e) {
            return null;
        }
        if (length < 0 || length > MAX) {
            throw new Damaged();
        }
        try {
            int crc = in.readInt();
            byte[] payload = new byte[length];
            in.readFully(payload);
            if (crc(payload, length) != crc) {
                throw new Damaged();
            }
            return payload;
        } catch (EOFException e) {
            throw new Damaged();
        }
    }

    private static int crc(byte[] bytes, int length) {
        CRC32 crc = new CRC32();
        crc.update(bytes, 0, length);
        return (int) crc.getValue();
    }

    private static void writeInt(byte[] bytes, int at, int value) {
        bytes[at] = (byte) (value >>> 24);
        bytes[at + 1] = (byte) (value >>> 16);
        bytes[at + 2] = (byte) (value >>> 8);
        bytes[at + 3] = (byte) value;
    }

    static final class Damaged extends IOException {

        Damaged() {
            super("Damaged frame");
        }
    }
}
