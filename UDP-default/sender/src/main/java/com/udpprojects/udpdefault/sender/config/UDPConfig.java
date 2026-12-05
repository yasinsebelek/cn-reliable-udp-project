package com.udpprojects.udpdefault.sender.config;

import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.nio.file.Path;

public final class UDPConfig {

    public static final String DEFAULT_RECEIVER_IP = "localhost";
    public static final int DEFAULT_RECEIVER_PORT = 5000;
    public static final int DEFAULT_CHUNK_SIZE = 1024;
    public static final Path DEFAULT_OUTBOX_DIR = Path.of("outbox");
    public static final Path DEFAULT_LOGS_DIR = Path.of("logs");

    private final String receiverIp;
    private final int receiverPort;
    private final int chunkSize;
    private final Path outboxDir;
    private final Path logsDir;

    public UDPConfig(String receiverIp, int receiverPort, int chunkSize, Path outboxDir, Path logsDir)
            throws UDPException {
        if (receiverIp == null || receiverIp.isBlank()) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Receiver IP cannot be blank.");
        }
        if (receiverPort < 1 || receiverPort > 65535) {
            throw new UDPException(
                    ErrorCode.INVALID_CONFIG,
                    "Receiver port must be between 1 and 65535: " + receiverPort
            );
        }
        if (chunkSize <= 0 || chunkSize > 65000) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Chunk size must be between 1 and 65000: " + chunkSize);
        }
        this.receiverIp = receiverIp;
        this.receiverPort = receiverPort;
        this.chunkSize = chunkSize;
        this.outboxDir = outboxDir;
        this.logsDir = logsDir;
    }

    public static UDPConfig fromArgs(String[] args) throws UDPException {
        String ip = DEFAULT_RECEIVER_IP;
        int port = DEFAULT_RECEIVER_PORT;

        if (args.length == 1) {
            try {
                port = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                ip = args[0];
            }
        } else if (args.length >= 2) {
            ip = args[0];
            port = parsePort(args[1]);
        }

        return new UDPConfig(ip, port, DEFAULT_CHUNK_SIZE, DEFAULT_OUTBOX_DIR, DEFAULT_LOGS_DIR);
    }

    private static int parsePort(String value) throws UDPException {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Invalid port number: " + value, e);
        }
    }

    public String getReceiverIp() {
        return receiverIp;
    }

    public int getReceiverPort() {
        return receiverPort;
    }

    public int getChunkSize() {
        return chunkSize;
    }

    public Path getOutboxDir() {
        return outboxDir;
    }

    public Path getLogsDir() {
        return logsDir;
    }
}
