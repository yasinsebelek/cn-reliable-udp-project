package com.udpprojects.slidingwindow.sender.config;

import com.udpprojects.slidingwindow.sender.exception.ErrorCode;
import com.udpprojects.slidingwindow.sender.exception.UDPException;

import java.nio.file.Path;

public final class UDPConfig {

    public static final String DEFAULT_RECEIVER_IP = "localhost";
    public static final int DEFAULT_RECEIVER_PORT = 5000;
    public static final int DEFAULT_WINDOW_SIZE = 8;
    public static final int DEFAULT_CHUNK_SIZE = 1024;
    public static final int DEFAULT_TIMEOUT_MS = 500;
    public static final int DEFAULT_MAX_RETRIES = 5;
    public static final int DEFAULT_MAX_RESTARTS = 2;
    public static final Path DEFAULT_OUTBOX_DIR = Path.of("outbox");
    public static final Path DEFAULT_LOGS_DIR = Path.of("logs");

    private final String receiverIp;
    private final int receiverPort;
    private final int windowSize;
    private final int chunkSize;
    private final int timeoutMs;
    private final int maxRetries;
    private final int maxRestarts;
    private final Path outboxDir;
    private final Path logsDir;

    public UDPConfig(
            String receiverIp,
            int receiverPort,
            int windowSize,
            int chunkSize,
            int timeoutMs,
            int maxRetries,
            int maxRestarts,
            Path outboxDir,
            Path logsDir
    ) throws UDPException {
        if (receiverIp == null || receiverIp.isBlank()) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Receiver IP cannot be blank.");
        }
        if (receiverPort < 1 || receiverPort > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Receiver port must be between 1 and 65535: " + receiverPort
            );
        }
        if (windowSize < 1 || windowSize > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Window size must be between 1 and 65535: " + windowSize
            );
        }
        if (chunkSize <= 0 || chunkSize > 65000) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Chunk size must be between 1 and 65000: " + chunkSize
            );
        }
        if (timeoutMs <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Timeout must be positive: " + timeoutMs);
        }
        if (maxRetries <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Max retries must be positive: " + maxRetries);
        }
        if (maxRestarts < 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Max restarts cannot be negative: " + maxRestarts);
        }
        this.receiverIp = receiverIp;
        this.receiverPort = receiverPort;
        this.windowSize = windowSize;
        this.chunkSize = chunkSize;
        this.timeoutMs = timeoutMs;
        this.maxRetries = maxRetries;
        this.maxRestarts = maxRestarts;
        this.outboxDir = outboxDir;
        this.logsDir = logsDir;
    }

    /**
     * Supported CLI arguments:
     * - no args: localhost 5000 8 500
     * - [port]
     * - [host] [port]
     * - [host] [port] [windowSize]
     * - [host] [port] [windowSize] [timeoutMs]
     */
    public static UDPConfig fromArgs(String[] args) throws UDPException {
        String ip = DEFAULT_RECEIVER_IP;
        int port = DEFAULT_RECEIVER_PORT;
        int windowSize = DEFAULT_WINDOW_SIZE;
        int timeoutMs = DEFAULT_TIMEOUT_MS;

        if (args.length == 1) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                ip = args[0];
            }
        } else if (args.length >= 2) {
            ip = args[0];
            port = parsePositiveInt("port", args[1]);
        }
        if (args.length >= 3) {
            windowSize = parsePositiveInt("windowSize", args[2]);
        }
        if (args.length >= 4) {
            timeoutMs = parsePositiveInt("timeoutMs", args[3]);
        }

        return new UDPConfig(
                ip,
                port,
                windowSize,
                DEFAULT_CHUNK_SIZE,
                timeoutMs,
                DEFAULT_MAX_RETRIES,
                DEFAULT_MAX_RESTARTS,
                DEFAULT_OUTBOX_DIR,
                DEFAULT_LOGS_DIR
        );
    }

    private static int parsePositiveInt(String name, String value) throws UDPException {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Invalid " + name + ": " + value, e);
        }
    }

    public String getReceiverIp() {
        return receiverIp;
    }

    public int getReceiverPort() {
        return receiverPort;
    }

    public int getWindowSize() {
        return windowSize;
    }

    public int getChunkSize() {
        return chunkSize;
    }

    public int getTimeoutMs() {
        return timeoutMs;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public int getMaxRestarts() {
        return maxRestarts;
    }

    public Path getOutboxDir() {
        return outboxDir;
    }

    public Path getLogsDir() {
        return logsDir;
    }
}
