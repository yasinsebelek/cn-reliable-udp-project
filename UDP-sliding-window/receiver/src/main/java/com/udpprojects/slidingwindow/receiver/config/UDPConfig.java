package com.udpprojects.slidingwindow.receiver.config;

import com.udpprojects.slidingwindow.receiver.exception.ErrorCode;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;

import java.nio.file.Path;

public final class UDPConfig {

    public static final int DEFAULT_RECEIVER_PORT = 5000;
    public static final int DEFAULT_ADVERTISED_WINDOW = 16;
    public static final int DEFAULT_BUFFER_SIZE = 2048;
    public static final int DEFAULT_IDLE_TIMEOUT_MS = 10_000;
    public static final Path DEFAULT_INBOX_DIR = Path.of("inbox");
    public static final Path DEFAULT_LOGS_DIR = Path.of("logs");

    private final int receiverPort;
    private final int advertisedWindow;
    private final int bufferSize;
    private final int idleTimeoutMs;
    private final Path inboxDir;
    private final Path logsDir;

    public UDPConfig(
            int receiverPort,
            int advertisedWindow,
            int bufferSize,
            int idleTimeoutMs,
            Path inboxDir,
            Path logsDir
    ) throws UDPException {
        if (receiverPort < 1 || receiverPort > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Receiver port must be between 1 and 65535: " + receiverPort
            );
        }
        if (advertisedWindow < 1 || advertisedWindow > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Advertised window must be between 1 and 65535: " + advertisedWindow
            );
        }
        if (bufferSize <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Buffer size must be positive: " + bufferSize);
        }
        if (idleTimeoutMs <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Idle timeout must be positive: " + idleTimeoutMs);
        }
        this.receiverPort = receiverPort;
        this.advertisedWindow = advertisedWindow;
        this.bufferSize = bufferSize;
        this.idleTimeoutMs = idleTimeoutMs;
        this.inboxDir = inboxDir;
        this.logsDir = logsDir;
    }

    /**
     * Supported CLI arguments:
     * - no args: port 5000, advertisedWindow 16
     * - [port]
     * - [port] [advertisedWindow]
     */
    public static UDPConfig fromArgs(String[] args) throws UDPException {
        int port = DEFAULT_RECEIVER_PORT;
        int window = DEFAULT_ADVERTISED_WINDOW;
        if (args.length >= 1) {
            port = parsePositiveInt("port", args[0]);
        }
        if (args.length >= 2) {
            window = parsePositiveInt("advertisedWindow", args[1]);
        }
        return new UDPConfig(
                port,
                window,
                DEFAULT_BUFFER_SIZE,
                DEFAULT_IDLE_TIMEOUT_MS,
                DEFAULT_INBOX_DIR,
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

    public int getReceiverPort() {
        return receiverPort;
    }

    public int getAdvertisedWindow() {
        return advertisedWindow;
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
