package com.udpprojects.udpdefault.receiver.protocol;

import java.nio.charset.StandardCharsets;

public final class Packet {

    private static final byte[] EMPTY_PAYLOAD = new byte[0];

    private final PacketType type;
    private final byte[] payload;

    public Packet(PacketType type, byte[] payload) {
        this.type = type;
        this.payload = payload != null ? payload : EMPTY_PAYLOAD;
    }

    public PacketType getType() {
        return type;
    }

    public byte[] getPayload() {
        return payload;
    }

    public String getPayloadAsUtf8() {
        return new String(payload, StandardCharsets.UTF_8);
    }
}
