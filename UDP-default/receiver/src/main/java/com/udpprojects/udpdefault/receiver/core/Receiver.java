package com.udpprojects.udpdefault.receiver.core;

import com.udpprojects.udpdefault.receiver.config.UDPConfig;
import com.udpprojects.udpdefault.receiver.exception.ErrorCode;
import com.udpprojects.udpdefault.receiver.exception.ExceptionHandler;
import com.udpprojects.udpdefault.receiver.exception.UDPException;
import com.udpprojects.udpdefault.receiver.logging.UDPLogger;
import com.udpprojects.udpdefault.receiver.network.UDPSocketManager;

import java.io.IOException;
import java.io.OutputStream;
import java.net.DatagramPacket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class Receiver implements AutoCloseable {

    private static final byte[] FILE_START_PREFIX = "FILE_START:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_DATA_PREFIX = "FILE_DATA:".getBytes(StandardCharsets.UTF_8);
    private static final byte[] FILE_END_PAYLOAD = "FILE_END".getBytes(StandardCharsets.UTF_8);

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    private OutputStream currentFileOut;
    private Path currentFilePath;
    private int currentFilePackets;
    private long currentFileBytes;
    private long currentFileStartNanos;

    public Receiver(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
    }

    public void startListening() throws UDPException {
        byte[] buffer = new byte[config.getBufferSize()];
        DatagramPacket packet = new DatagramPacket(buffer, buffer.length);

        while (!socketManager.isClosed()) {
            packet.setLength(buffer.length);
            try {
                socketManager.receive(packet);
            } catch (UDPException e) {
                if (socketManager.isClosed()) {
                    break;
                }
                throw e;
            }

            try {
                handlePacket(packet);
            } catch (UDPException e) {
                ExceptionHandler.handle(e, logger);
            }
        }
    }

    private void handlePacket(DatagramPacket packet) throws UDPException {
        byte[] data = packet.getData();
        int offset = packet.getOffset();
        int length = packet.getLength();
        String senderIp = packet.getAddress().getHostAddress();
        int senderPort = packet.getPort();

        if (startsWith(data, offset, length, FILE_START_PREFIX)) {
            String rawName = new String(
                    data,
                    offset + FILE_START_PREFIX.length,
                    length - FILE_START_PREFIX.length,
                    StandardCharsets.UTF_8
            ).trim();
            handleFileStart(rawName, senderIp, senderPort);
            return;
        }

        if (startsWith(data, offset, length, FILE_DATA_PREFIX)) {
            int payloadOffset = offset + FILE_DATA_PREFIX.length;
            int payloadLength = length - FILE_DATA_PREFIX.length;
            handleFileData(data, payloadOffset, payloadLength, senderIp, senderPort);
            return;
        }

        if (equalsBytes(data, offset, length, FILE_END_PAYLOAD)) {
            handleFileEnd(senderIp, senderPort);
            return;
        }

        String message = new String(data, offset, length, StandardCharsets.UTF_8);
        logger.info(String.format(
                "[RECEIVED] from %s:%d | %d bytes | message=\"%s\"",
                senderIp,
                senderPort,
                length,
                message
        ));
    }

    private void handleFileStart(String rawName, String senderIp, int senderPort) throws UDPException {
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
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to open inbox file '" + safeFileName + "': " + e.getMessage(), e);
        }
        currentFilePackets = 0;
        currentFileBytes = 0;
        currentFileStartNanos = System.nanoTime();

        logger.info(String.format(
                "[FILE START] from %s:%d | saving to \"%s\"",
                senderIp,
                senderPort,
                currentFilePath
        ));
    }

    private void handleFileData(byte[] data, int offset, int length, String senderIp, int senderPort)
            throws UDPException {
        if (currentFileOut == null) {
            logger.warn(String.format(
                    "Received FILE_DATA (%d bytes) from %s:%d without an active FILE_START; packet ignored.",
                    length,
                    senderIp,
                    senderPort
            ));
            return;
        }
        try {
            currentFileOut.write(data, offset, length);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed to write file chunk: " + e.getMessage(), e);
        }
        currentFilePackets++;
        currentFileBytes += length;
    }

    private void handleFileEnd(String senderIp, int senderPort) throws UDPException {
        if (currentFileOut == null) {
            logger.warn(String.format(
                    "Received FILE_END from %s:%d without an active transfer.",
                    senderIp,
                    senderPort
            ));
            return;
        }
        Path savedPath = currentFilePath;
        int packets = currentFilePackets;
        long totalBytes = currentFileBytes;
        long durationMs = (System.nanoTime() - currentFileStartNanos) / 1_000_000;
        closeCurrentFileIfOpen();

        logger.info(String.format(
                "[FILE SAVED] from %s:%d | path=\"%s\" | dataPackets=%d | totalBytes=%d | duration=%d ms",
                senderIp,
                senderPort,
                savedPath,
                packets,
                totalBytes,
                durationMs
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

    private static boolean startsWith(byte[] data, int offset, int length, byte[] prefix) {
        if (length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[offset + i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static boolean equalsBytes(byte[] data, int offset, int length, byte[] target) {
        return length == target.length && startsWith(data, offset, length, target);
    }

    @Override
    public void close() throws UDPException {
        closeCurrentFileIfOpen();
    }
}
