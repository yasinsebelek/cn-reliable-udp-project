package com.udpprojects.slidingwindow.receiver.io;

import com.udpprojects.slidingwindow.receiver.exception.ErrorCode;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class HashUtil {

    private static final int READ_BUFFER_SIZE = 8192;

    private HashUtil() {
    }

    public static byte[] sha256(Path filePath) throws UDPException {
        MessageDigest digest = createSha256Digest();
        byte[] buffer = new byte[READ_BUFFER_SIZE];

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            int bytesRead;
            while ((bytesRead = inputStream.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
            return digest.digest();
        } catch (IOException e) {
            throw new UDPException(
                    ErrorCode.FILE_IO_ERROR,
                    "Failed to compute SHA-256 for '" + filePath + "': " + e.getMessage(),
                    e
            );
        }
    }

    public static String toHex(byte[] hash) {
        StringBuilder sb = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            sb.append(String.format("%02x", Byte.toUnsignedInt(b)));
        }
        return sb.toString();
    }

    private static MessageDigest createSha256Digest() throws UDPException {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new UDPException(ErrorCode.UNEXPECTED_ERROR, "SHA-256 algorithm not available in JVM.", e);
        }
    }
}
