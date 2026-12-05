package com.udpprojects.stopandwait.sender.protocol;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class StartMetadata {

    public static final int SHA256_LENGTH = 32;
    private static final int FIXED_SIZE = Long.BYTES + Integer.BYTES + SHA256_LENGTH + Short.BYTES;

    private final String fileName;
    private final long fileSize;
    private final int totalDataPackets;
    private final byte[] sha256;

    public StartMetadata(String fileName, long fileSize, int totalDataPackets, byte[] sha256) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("File name cannot be blank.");
        }
        if (fileSize < 0) {
            throw new IllegalArgumentException("File size cannot be negative: " + fileSize);
        }
        if (totalDataPackets < 0) {
            throw new IllegalArgumentException("Total data packets cannot be negative: " + totalDataPackets);
        }
        if (sha256 == null || sha256.length != SHA256_LENGTH) {
            throw new IllegalArgumentException("SHA-256 hash must be exactly 32 bytes.");
        }
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.totalDataPackets = totalDataPackets;
        this.sha256 = Arrays.copyOf(sha256, SHA256_LENGTH);
    }

    public byte[] encode() {
        byte[] nameBytes = fileName.getBytes(StandardCharsets.UTF_8);
        if (nameBytes.length > Short.MAX_VALUE) {
            throw new IllegalArgumentException("File name is too long.");
        }

        ByteBuffer buffer = ByteBuffer.allocate(FIXED_SIZE + nameBytes.length);
        buffer.putLong(fileSize);
        buffer.putInt(totalDataPackets);
        buffer.put(sha256);
        buffer.putShort((short) nameBytes.length);
        buffer.put(nameBytes);
        return buffer.array();
    }

}
