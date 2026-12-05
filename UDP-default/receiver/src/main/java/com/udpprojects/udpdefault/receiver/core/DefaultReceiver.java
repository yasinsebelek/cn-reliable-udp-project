package com.udpprojects.udpdefault.receiver.core;

import com.udpprojects.udpdefault.receiver.config.UDPConfig;
import com.udpprojects.udpdefault.receiver.exception.ErrorCode;
import com.udpprojects.udpdefault.receiver.exception.ExceptionHandler;
import com.udpprojects.udpdefault.receiver.exception.UDPException;
import com.udpprojects.udpdefault.receiver.io.HashUtil;
import com.udpprojects.udpdefault.receiver.logging.UDPLogger;
import com.udpprojects.udpdefault.receiver.network.ReceivedDatagram;
import com.udpprojects.udpdefault.receiver.network.UDPSocketManager;
import com.udpprojects.udpdefault.receiver.protocol.Packet;

import java.io.IOException;
import java.io.OutputStream;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;

public class DefaultReceiver implements AutoCloseable {

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    private OutputStream currentFileOut;
    private Path currentFilePath;
    private int currentFilePackets;
    private long currentFileBytes;
    private long currentFileStartNanos;

    public DefaultReceiver(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
    }

    public void startListening() throws UDPException {
        while (!socketManager.isClosed()) {
            ReceivedDatagram received;
            try {
                received = socketManager.receive();
            } catch (UDPException e) {
                if (socketManager.isClosed()) {
                    break;
                }
                throw e;
            }

            try {
                handlePacket(received.packet(), received.senderAddress());
            } catch (UDPException e) {
                ExceptionHandler.handle(e, logger);
            }
        }
    }

    private void handlePacket(Packet packet, SocketAddress senderAddress) throws UDPException {
        switch (packet.getType()) {
            case FILE_START -> handleFileStart(packet.getPayloadAsUtf8().trim(), senderAddress);
            case FILE_DATA -> handleFileData(packet.getPayload(), senderAddress);
            case FILE_END -> handleFileEnd(senderAddress);
            case UNKNOWN -> logger.warn(String.format(
                    "[UNKNOWN] Ignoring unrecognized datagram from %s (%d bytes)",
                    senderAddress,
                    packet.getPayload().length
            ));
        }
    }

    private void handleFileStart(String rawName, SocketAddress senderAddress) throws UDPException {
        if (currentFileOut != null) {
            logger.warn("Previous file transfer \"" + currentFilePath + "\" did not receive FILE_END; closing it.");
            closeCurrentFileIfOpen();
        }

        String safeFileName = sanitizeFileName(rawName);
        try {
            Files.createDirectories(config.getInboxDir());
            currentFilePath = config.getInboxDir().resolve(safeFileName);
            currentFileOut = Files.newOutputStream(currentFilePath);
        } catch (IOException e) {
            throw new UDPException(
                    ErrorCode.FILE_IO_ERROR,
                    "Failed to open inbox file '" + safeFileName + "': " + e.getMessage(),
                    e
            );
        }
        currentFilePackets = 0;
        currentFileBytes = 0;
        currentFileStartNanos = System.nanoTime();

        logger.info(String.format(
                "[FILE START] from %s | saving to \"%s\" (plain UDP)",
                senderAddress,
                currentFilePath
        ));
    }

    private void handleFileData(byte[] payload, SocketAddress senderAddress) throws UDPException {
        if (currentFileOut == null) {
            logger.warn(String.format(
                    "Received FILE_DATA (%d bytes) from %s without an active FILE_START; packet ignored.",
                    payload.length,
                    senderAddress
            ));
            return;
        }
        try {
            currentFileOut.write(payload);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to write file chunk: " + e.getMessage(), e);
        }
        currentFilePackets++;
        currentFileBytes += payload.length;
    }

    private void handleFileEnd(SocketAddress senderAddress) throws UDPException {
        if (currentFileOut == null) {
            logger.warn(String.format(
                    "Received FILE_END from %s without an active transfer.",
                    senderAddress
            ));
            return;
        }
        Path savedPath = currentFilePath;
        int packets = currentFilePackets;
        long totalBytes = currentFileBytes;
        long elapsedNanos = Math.max(1L, System.nanoTime() - currentFileStartNanos);
        long durationMs = elapsedNanos / 1_000_000L;
        double throughputKBps = (totalBytes / 1024.0) / (elapsedNanos / 1_000_000_000.0);

        closeCurrentFileIfOpen();
        String sha256Hex = HashUtil.toHex(HashUtil.sha256(savedPath));

        logger.info(String.format(
                "[FILE SAVED] from %s | path=\"%s\" | dataPackets=%d | totalBytes=%d | duration=%d ms | throughput=%.2f KB/s | localSha256=%s",
                senderAddress,
                savedPath,
                packets,
                totalBytes,
                durationMs,
                throughputKBps,
                sha256Hex
        ));
    }

    private void closeCurrentFileIfOpen() throws UDPException {
        if (currentFileOut != null) {
            try {
                currentFileOut.flush();
                currentFileOut.close();
            } catch (IOException e) {
                throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to close file output stream: " + e.getMessage(), e);
            } finally {
                currentFileOut = null;
                currentFilePath = null;
                currentFilePackets = 0;
                currentFileBytes = 0;
            }
        }
    }

    private static String sanitizeFileName(String rawName) {
        if (rawName.isEmpty()) {
            return "received-file.bin";
        }
        Path fileName = Path.of(rawName).getFileName();
        return fileName != null ? fileName.toString() : "received-file.bin";
    }

    @Override
    public void close() throws UDPException {
        closeCurrentFileIfOpen();
    }
}
