package com.udpprojects.udpdefault.receiver.protocol;

import java.util.Arrays;

public final class PacketCodec {

    public static final byte TYPE_START = 0x01;
    public static final byte TYPE_DATA = 0x02;
    public static final byte TYPE_END = 0x03;

    private PacketCodec() {
    }

    public static Packet decode(byte[] data, int offset, int length) {
        if (length < 1) {
            return new Packet(PacketType.UNKNOWN, null);
        }

        byte type = data[offset];
        if (type == TYPE_START) {
            byte[] payload = Arrays.copyOfRange(data, offset + 1, offset + length);
            return new Packet(PacketType.FILE_START, payload);
        }
        if (type == TYPE_DATA) {
            byte[] payload = Arrays.copyOfRange(data, offset + 1, offset + length);
            return new Packet(PacketType.FILE_DATA, payload);
        }
        if (type == TYPE_END && length == 1) {
            return new Packet(PacketType.FILE_END, null);
        }

        byte[] raw = Arrays.copyOfRange(data, offset, offset + length);
        return new Packet(PacketType.UNKNOWN, raw);
    }
}
