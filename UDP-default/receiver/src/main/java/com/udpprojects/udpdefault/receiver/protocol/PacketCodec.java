package com.udpprojects.udpdefault.receiver.protocol;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class PacketCodec {

    private static final byte[] FILE_START_PREFIX = "FILE_START:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_DATA_PREFIX = "FILE_DATA:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_END_PAYLOAD = "FILE_END".getBytes(StandardCharsets.UTF_8);

    private PacketCodec() {
    }

    public static Packet decode(byte[] data, int offset, int length) {
        if (startsWith(data, offset, length, FILE_START_PREFIX)) {
            byte[] payload = Arrays.copyOfRange(data, offset + FILE_START_PREFIX.length, offset + length);
            return new Packet(PacketType.FILE_START, payload);
        }

        if (startsWith(data, offset, length, FILE_DATA_PREFIX)) {
            byte[] payload = Arrays.copyOfRange(data, offset + FILE_DATA_PREFIX.length, offset + length);
            return new Packet(PacketType.FILE_DATA, payload);
        }

        if (equalsBytes(data, offset, length, FILE_END_PAYLOAD)) {
            return new Packet(PacketType.FILE_END, null);
        }

        byte[] raw = Arrays.copyOfRange(data, offset, offset + length);
        return new Packet(PacketType.UNKNOWN, raw);
    }

    private static boolean startsWith(byte[] data, int offset, int length, byte[] prefix) {
        if (length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[offset + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean equalsBytes(byte[] data, int offset, int length, byte[] target) {
        return length == target.length && startsWith(data, offset, length, target);
    }
}
