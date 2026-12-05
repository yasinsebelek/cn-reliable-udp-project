package com.udpprojects.proxy.config;

import java.nio.file.Path;

public final class ProxyConfig {

    public static final int DEFAULT_LISTEN_PORT = 5001;
    public static final String DEFAULT_TARGET_HOST = "localhost";
    public static final int DEFAULT_TARGET_PORT = 5000;
    public static final int DEFAULT_BUFFER_SIZE = 65535;
    public static final Path DEFAULT_LOGS_DIR = Path.of("logs");

    private final int listenPort;
    private final String targetHost;
    private final int targetPort;
    private final int bufferSize;
    private final Path logsDir;

    public ProxyConfig(int listenPort,
                       String targetHost,
                       int targetPort,
                       int bufferSize,
                       Path logsDir)
    {
        validatePort("listenPort", listenPort);
        if (targetHost == null || targetHost.isBlank()) {
            throw new IllegalArgumentException("Target host cannot be blank.");
        }
        validatePort("targetPort", targetPort);
        if (bufferSize <= 0) {
            throw new IllegalArgumentException("Buffer size must be positive: " + bufferSize);
        }
        this.listenPort = listenPort;
        this.targetHost = targetHost;
        this.targetPort = targetPort;
        this.bufferSize = bufferSize;
        this.logsDir = logsDir;
    }


    public static ProxyConfig fromArgs(String[] args) {
        int listenPort = DEFAULT_LISTEN_PORT;
        String targetHost = DEFAULT_TARGET_HOST;
        int targetPort = DEFAULT_TARGET_PORT;

        if (args.length >= 1) {
            listenPort = parsePort("listenPort", args[0]);
        }
        if (args.length >= 2) {
            targetHost = args[1];
        }
        if (args.length >= 3) {
            targetPort = parsePort("targetPort", args[2]);
        }

        return new ProxyConfig(listenPort, targetHost, targetPort, DEFAULT_BUFFER_SIZE, DEFAULT_LOGS_DIR);
    }

    private static void validatePort(String name, int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException(name + " must be between 1 and 65535: " + port);
        }
    }

    private static int parsePort(String name, String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Invalid " + name + ": " + value, e);
        }
    }

    public int getListenPort() {
        return listenPort;
    }

    public String getTargetHost() {
        return targetHost;
    }

    public int getTargetPort() {
        return targetPort;
    }

    public int getBufferSize() {
        return bufferSize;
    }

    public Path getLogsDir() {
        return logsDir;
    }
}
