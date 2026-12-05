package com.udpprojects.slidingwindow.sender.protocol;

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

    public static StartMetadata decode(byte[] payload) {
        if (payload == null || payload.length < FIXED_SIZE) {
            throw new IllegalArgumentException("START metadata payload is too short.");
        }

        ByteBuffer buffer = ByteBuffer.wrap(payload);
        long fileSize = buffer.getLong();
        int totalDataPackets = buffer.getInt();

        byte[] sha256 = new byte[SHA256_LENGTH];
        buffer.get(sha256);

        int nameLen = Short.toUnsignedInt(buffer.getShort());
        if (buffer.remaining() != nameLen) {
            throw new IllegalArgumentException("START metadata file name length mismatch.");
        }

        byte[] nameBytes = new byte[nameLen];
        buffer.get(nameBytes);
        String fileName = new String(nameBytes, StandardCharsets.UTF_8);

        return new StartMetadata(fileName, fileSize, totalDataPackets, sha256);
    }

    public String getFileName() {
        return fileName;
    }

    public long getFileSize() {
        return fileSize;
    }

    public int getTotalDataPackets() {
        return totalDataPackets;
    }

    public byte[] getSha256() {
        return Arrays.copyOf(sha256, sha256.length);
    }
}
