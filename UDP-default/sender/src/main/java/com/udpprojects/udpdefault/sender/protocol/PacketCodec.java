package com.udpprojects.udpdefault.sender.protocol;

import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.nio.charset.StandardCharsets;

public final class PacketCodec {

    public static final byte TYPE_START = 0x01;
    public static final byte TYPE_DATA = 0x02;
    public static final byte TYPE_END = 0x03;

    private PacketCodec() {
    }

    public static byte[] encodeFileStart(String fileName) {
        byte[] nameBytes = fileName.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[1 + nameBytes.length];
        payload[0] = TYPE_START;
        System.arraycopy(nameBytes, 0, payload, 1, nameBytes.length);
        return payload;
    }

    public static byte[] encodeFileData(byte[] chunk, int chunkLength) throws UDPException {
        if (chunkLength < 0 || chunkLength > chunk.length) {
            throw new UDPException(ErrorCode.PAYLOAD_TOO_LARGE, "Invalid chunk length: " + chunkLength);
        }
        byte[] payload = new byte[1 + chunkLength];
        payload[0] = TYPE_DATA;
        System.arraycopy(chunk, 0, payload, 1, chunkLength);
        return payload;
    }

    public static byte[] encodeFileEnd() {
        return new byte[]{TYPE_END};
    }
}
