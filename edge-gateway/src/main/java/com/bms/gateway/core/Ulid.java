package com.bms.gateway.core;

import java.security.SecureRandom;

/**
 * ULID（mqtt-protocol 3：mid 使用 ULID，便于去重与排查）。
 */
public final class Ulid {

    private static final char[] ENCODING = "0123456789ABCDEFGHJKMNPQRSTVWXYZ".toCharArray();

    private static final SecureRandom RANDOM = new SecureRandom();

    private Ulid() {
    }

    public static String next() {
        return next(System.currentTimeMillis());
    }

    public static String next(long timestamp) {
        char[] out = new char[26];
        long time = timestamp;
        for (int index = 9; index >= 0; index--) {
            out[index] = ENCODING[(int) (time & 0x1F)];
            time >>>= 5;
        }
        byte[] random = new byte[10];
        RANDOM.nextBytes(random);
        int bits = 0;
        long buffer = 0;
        int position = 10;
        for (byte value : random) {
            buffer = (buffer << 8) | (value & 0xFF);
            bits += 8;
            while (bits >= 5) {
                out[position++] = ENCODING[(int) ((buffer >>> (bits - 5)) & 0x1F)];
                bits -= 5;
            }
        }
        if (position < 26) {
            out[position] = ENCODING[(int) ((buffer << (5 - bits)) & 0x1F)];
        }
        return new String(out);
    }
}
