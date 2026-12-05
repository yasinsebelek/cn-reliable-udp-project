package com.udpprojects.udpdefault.sender.core;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;
import com.udpprojects.udpdefault.sender.io.HashUtil;
import com.udpprojects.udpdefault.sender.logging.UDPLogger;
import com.udpprojects.udpdefault.sender.network.UDPSocketManager;
import com.udpprojects.udpdefault.sender.protocol.PacketCodec;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public class DefaultSender {

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    public DefaultSender(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
    }

    public void sendFile(String fileNameOrPath) throws UDPException {
        Path filePath = resolveInputFile(fileNameOrPath);
        if (!Files.exists(filePath) || !Files.isRegularFile(filePath)) {
            throw new UDPException(ErrorCode.FILE_NOT_FOUND, "File not found: " + filePath.toAbsolutePath());
        }

        String fileName = filePath.getFileName().toString();
        long fileSize;
        try {
            fileSize = Files.size(filePath);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to read file size: " + e.getMessage(), e);
        }

        logger.info(String.format(
                "[FILE START] localPort=%d -> %s:%d | file=\"%s\" (%d bytes, chunk=%d B, plain UDP)",
                socketManager.getLocalPort(),
                socketManager.getReceiverHostAddress(),
                socketManager.getReceiverPort(),
                fileName,
                fileSize,
                config.getChunkSize()
        ));

        long startNanos = System.nanoTime();
        socketManager.send(PacketCodec.encodeFileStart(fileName));

        byte[] chunkBuffer = new byte[config.getChunkSize()];
        int dataPacketsSent = 0;
        long totalPayloadBytes = 0;

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            int bytesRead;
            while ((bytesRead = inputStream.read(chunkBuffer)) != -1) {
                socketManager.send(PacketCodec.encodeFileData(chunkBuffer, bytesRead));
                dataPacketsSent++;
                totalPayloadBytes += bytesRead;
            }
        } catch (IOException e) {
            throw new UDPException(
                    ErrorCode.FILE_IO_ERROR,
                    "Failed while reading file '" + fileName + "': " + e.getMessage(),
                    e
            );
        }

        socketManager.send(PacketCodec.encodeFileEnd());

        long elapsedNanos = Math.max(1L, System.nanoTime() - startNanos);
        long durationMs = elapsedNanos / 1_000_000L;
        double throughputKBps = (totalPayloadBytes / 1024.0) / (elapsedNanos / 1_000_000_000.0);
        String sha256Hex = HashUtil.toHex(HashUtil.sha256(filePath));

        logger.info(String.format(
                "[FILE SENT] localPort=%d -> %s:%d | file=\"%s\" (%d bytes) | dataPackets=%d | duration=%d ms | throughput=%.2f KB/s | localSha256=%s (no ACK / no retry)",
                socketManager.getLocalPort(),
                socketManager.getReceiverHostAddress(),
                socketManager.getReceiverPort(),
                fileName,
                totalPayloadBytes,
                dataPacketsSent,
                durationMs,
                throughputKBps,
                sha256Hex
        ));
    }

    public List<String> listOutboxFiles() throws UDPException {
        Path outbox = config.getOutboxDir();
        if (!Files.exists(outbox)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.list(outbox)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(path -> path.getFileName().toString())
                    .filter(name -> !name.startsWith("."))
                    .sorted()
                    .toList();
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to list outbox directory: " + e.getMessage(), e);
        }
    }

    private Path resolveInputFile(String fileNameOrPath) {
        Path candidate = Path.of(fileNameOrPath);
        if (candidate.isAbsolute() || Files.exists(candidate)) {
            return candidate;
        }
        return config.getOutboxDir().resolve(fileNameOrPath);
    }
}
