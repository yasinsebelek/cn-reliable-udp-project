package com.udpprojects.slidingwindow.receiver.io;

import com.udpprojects.slidingwindow.receiver.exception.ErrorCode;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;

/**
 * Reconstructs an incoming file into a temporary '.part' file and only promotes it
 * to its final path in inbox/ after local SHA-256 verification succeeds.
 */
public class FileAssembler implements AutoCloseable {

    private final Path inboxDir;

    private OutputStream outputStream;
    private Path partPath;
    private Path finalPath;
    private byte[] expectedSha256;
    private long bytesWritten;

    public FileAssembler(Path inboxDir) {
        this.inboxDir = inboxDir;
    }

    public void start(int transferId, String rawFileName, byte[] expectedSha256) throws UDPException {
        abort();

        String safeName = sanitizeFileName(rawFileName);
        try {
            Files.createDirectories(inboxDir);
            this.finalPath = inboxDir.resolve(safeName);
            this.partPath = inboxDir.resolve(safeName + "." + transferId + ".part");
            this.expectedSha256 = expectedSha256;
            this.bytesWritten = 0;
            this.outputStream = Files.newOutputStream(partPath);
        } catch (IOException e) {
            throw new UDPException(
                    ErrorCode.FILE_IO_ERROR,
                    "Failed to create temp file for '" + safeName + "': " + e.getMessage(),
                    e
            );
        }
    }

    public void append(byte[] chunk) throws UDPException {
        if (outputStream == null) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "No active file assembly session.");
        }
        if (chunk.length > 0) {
            try {
                outputStream.write(chunk);
                bytesWritten += chunk.length;
            } catch (IOException e) {
                throw new UDPException(
                        ErrorCode.FILE_IO_ERROR,
                        "Failed to write chunk to '" + partPath + "': " + e.getMessage(),
                        e
                );
            }
        }
    }

    public VerificationResult finishAndVerify() throws UDPException {
        if (outputStream == null) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "No active file assembly session to finalize.");
        }

        Path currentPart = this.partPath;
        Path targetFinal = this.finalPath;
        byte[] expected = this.expectedSha256;
        long totalWritten = this.bytesWritten;

        closeStreamOnly();

        byte[] actualSha256 = HashUtil.sha256(currentPart);
        boolean matched = MessageDigest.isEqual(expected, actualSha256);

        try {
            if (matched) {
                Files.move(currentPart, targetFinal, StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.deleteIfExists(currentPart);
            }
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to finalize '" + targetFinal + "': " + e.getMessage(), e);
        }

        clearState();
        return new VerificationResult(matched, targetFinal, actualSha256, totalWritten);
    }

    public void abort() throws UDPException {
        Path leftover = this.partPath;
        closeStreamOnly();
        clearState();
        if (leftover != null) {
            try {
                Files.deleteIfExists(leftover);
            } catch (IOException e) {
                throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to delete temp file '" + leftover + "': " + e.getMessage(), e);
            }
        }
    }

    private void closeStreamOnly() throws UDPException {
        if (outputStream != null) {
            try {
                outputStream.flush();
                outputStream.close();
            } catch (IOException e) {
                throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to close temp file stream: " + e.getMessage(), e);
            } finally {
                outputStream = null;
            }
        }
    }

    private void clearState() {
        partPath = null;
        finalPath = null;
        expectedSha256 = null;
        bytesWritten = 0;
    }

    private static String sanitizeFileName(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            return "received-file.bin";
        }
        Path name = Path.of(rawName.trim()).getFileName();
        return name != null ? name.toString() : "received-file.bin";
    }

    @Override
    public void close() throws UDPException {
        abort();
    }

    public record VerificationResult(boolean hashMatched, Path finalPath, byte[] actualSha256, long bytesWritten) {
    }
}
