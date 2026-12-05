package com.udpprojects.udpdefault.sender.protocol;

import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.nio.charset.StandardCharsets;

public final class PacketCodec {

    private static final byte[] FILE_START_PREFIX = "FILE_START:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_DATA_PREFIX = "FILE_DATA:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_END_PAYLOAD = "FILE_END".getBytes(StandardCharsets.UTF_8);

    private PacketCodec() {
    }

    public static byte[] encodeFileStart(String fileName) {
        byte[] nameBytes = fileName.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[FILE_START_PREFIX.length + nameBytes.length];
        System.arraycopy(FILE_START_PREFIX, 0, payload, 0, FILE_START_PREFIX.length);
        System.arraycopy(nameBytes, 0, payload, FILE_START_PREFIX.length, nameBytes.length);
        return payload;
    }

    public static byte[] encodeFileData(byte[] chunk, int chunkLength) throws UDPException {
        if (chunkLength < 0 || chunkLength > chunk.length) {
            throw new UDPException(ErrorCode.PAYLOAD_TOO_LARGE, "Invalid chunk length: " + chunkLength);
        }
        byte[] payload = new byte[FILE_DATA_PREFIX.length + chunkLength];
        System.arraycopy(FILE_DATA_PREFIX, 0, payload, 0, FILE_DATA_PREFIX.length);
        System.arraycopy(chunk, 0, payload, FILE_DATA_PREFIX.length, chunkLength);
        return payload;
    }

    public static byte[] encodeFileEnd() {
        return FILE_END_PAYLOAD.clone();
    }
}
