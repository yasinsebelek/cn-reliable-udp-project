package com.udpprojects.udpdefault.sender.core;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;
import com.udpprojects.udpdefault.sender.logging.UDPLogger;
import com.udpprojects.udpdefault.sender.network.UDPSocketManager;

import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

public class Sender {

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final PacketBuilder packetBuilder;
    private final UDPLogger logger;

    public Sender(
            UDPConfig config,
            UDPSocketManager socketManager,
            PacketBuilder packetBuilder,
            UDPLogger logger
    ) {
        this.config = config;
        this.socketManager = socketManager;
        this.packetBuilder = packetBuilder;
        this.logger = logger;
    }

    public void sendMessage(String message) throws UDPException {
        DatagramPacket packet = packetBuilder.buildMessagePacket(message);
        socketManager.send(packet);

        logger.info(String.format(
                "[SENT] localPort=%d -> %s:%d | %d bytes | message=\"%s\"",
                socketManager.getLocalPort(),
                packet.getAddress().getHostAddress(),
                packet.getPort(),
                packet.getLength(),
                message
        ));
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

        DatagramPacket startPacket = packetBuilder.buildFileStartPacket(fileName);
        socketManager.send(startPacket);

        logger.info(String.format(
                "[FILE START] localPort=%d -> %s:%d | file=\"%s\" (%d bytes)",
                socketManager.getLocalPort(),
                startPacket.getAddress().getHostAddress(),
                startPacket.getPort(),
                fileName,
                fileSize
        ));

        byte[] chunkBuffer = new byte[packetBuilder.getMaxFileChunkSize()];
        int dataPacketsSent = 0;
        long totalPayloadBytes = 0;
        long startNanos = System.nanoTime();

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            int bytesRead;
            while ((bytesRead = inputStream.read(chunkBuffer)) != -1) {
                DatagramPacket dataPacket = packetBuilder.buildFileDataPacket(chunkBuffer, bytesRead);
                socketManager.send(dataPacket);
                dataPacketsSent++;
                totalPayloadBytes += bytesRead;
            }
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed while reading file '" + fileName + "': " + e.getMessage(), e);
        }

        DatagramPacket endPacket = packetBuilder.buildFileEndPacket();
        socketManager.send(endPacket);
        long durationMs = (System.nanoTime() - startNanos) / 1_000_000;

        logger.info(String.format(
                "[FILE SENT] localPort=%d -> %s:%d | file=\"%s\" (%d bytes) | dataPackets=%d | totalBytesSent=%d | duration=%d ms (no ACK / no retry)",
                socketManager.getLocalPort(),
                startPacket.getAddress().getHostAddress(),
                startPacket.getPort(),
                fileName,
                fileSize,
                dataPacketsSent,
                totalPayloadBytes,
                durationMs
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
