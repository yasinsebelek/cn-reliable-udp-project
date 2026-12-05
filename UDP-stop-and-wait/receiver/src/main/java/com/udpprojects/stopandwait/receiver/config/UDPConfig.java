package com.udpprojects.stopandwait.receiver.config;

import com.udpprojects.stopandwait.receiver.exception.ErrorCode;
import com.udpprojects.stopandwait.receiver.exception.UDPException;

import java.nio.file.Path;

public final class UDPConfig {

    public static final int DEFAULT_RECEIVER_PORT = 5000;
    public static final int DEFAULT_BUFFER_SIZE = 2048;
    public static final int DEFAULT_IDLE_TIMEOUT_MS = 10_000;
    public static final Path DEFAULT_INBOX_DIR = Path.of("inbox");
    public static final Path DEFAULT_LOGS_DIR = Path.of("logs");

    private final int receiverPort;
    private final int bufferSize;
    private final int idleTimeoutMs;
    private final Path inboxDir;
    private final Path logsDir;

    public UDPConfig(int receiverPort, int bufferSize, int idleTimeoutMs, Path inboxDir, Path logsDir)
            throws UDPException {
        if (receiverPort < 1 || receiverPort > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Receiver port must be between 1 and 65535: " + receiverPort
            );
        }
        if (bufferSize <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Buffer size must be positive: " + bufferSize);
        }
        if (idleTimeoutMs <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Idle timeout must be positive: " + idleTimeoutMs);
        }
        this.receiverPort = receiverPort;
        this.bufferSize = bufferSize;
        this.idleTimeoutMs = idleTimeoutMs;
        this.inboxDir = inboxDir;
        this.logsDir = logsDir;
    }

    public static UDPConfig fromArgs(String[] args) throws UDPException {
        int port = DEFAULT_RECEIVER_PORT;
        if (args.length >= 1) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                throw new UDPException(ErrorCode.INVALID_CONFIG, "Invalid port number: " + args[0], e);
            }
        }
        return new UDPConfig(port, DEFAULT_BUFFER_SIZE, DEFAULT_IDLE_TIMEOUT_MS, DEFAULT_INBOX_DIR, DEFAULT_LOGS_DIR);
    }

    public int getReceiverPort() {
        return receiverPort;
    }

    public int getBufferSize() {
        return bufferSize;
    }

    public int getIdleTimeoutMs() {
        return idleTimeoutMs;
    }

    public Path getInboxDir() {
        return inboxDir;
    }

    public Path getLogsDir() {
        return logsDir;
    }
}
