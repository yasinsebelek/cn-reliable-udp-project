package com.udpprojects.stopandwait.sender.core;

import com.udpprojects.stopandwait.sender.config.UDPConfig;
import com.udpprojects.stopandwait.sender.exception.CorruptPacketException;
import com.udpprojects.stopandwait.sender.exception.ErrorCode;
import com.udpprojects.stopandwait.sender.exception.UDPException;
import com.udpprojects.stopandwait.sender.io.HashUtil;
import com.udpprojects.stopandwait.sender.logging.UDPLogger;
import com.udpprojects.stopandwait.sender.network.UDPSocketManager;
import com.udpprojects.stopandwait.sender.protocol.Packet;
import com.udpprojects.stopandwait.sender.protocol.PacketFlags;
import com.udpprojects.stopandwait.sender.protocol.StartMetadata;

import java.io.IOException;
import java.io.InputStream;
import java.net.SocketTimeoutException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.stream.Stream;

public class StopAndWaitSender {

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    private volatile int activeTransferId;
    private volatile int activeSeq;

    public StopAndWaitSender(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
    }

    public void abortActiveTransfer() {
        int id = activeTransferId;
        int seq = activeSeq;
        if (id != 0) {
            activeTransferId = 0;
            sendAbortQuietly(id, seq);
        }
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

        int chunkSize = config.getChunkSize();
        int totalDataPackets = fileSize == 0 ? 0 : (int) ((fileSize + chunkSize - 1) / chunkSize);
        byte[] sha256 = HashUtil.sha256(filePath);
        int maxRestarts = config.getMaxRestarts();

        TransferMetrics metrics = new TransferMetrics();
        long overallStartNanos = System.nanoTime();
        ErrorCode lastErrorCode = ErrorCode.RECEIVER_UNREACHABLE;
        String lastFailureReason = "Unknown error";

        for (int restart = 0; restart <= maxRestarts; restart++) {
            int transferId = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);

            if (restart == 0) {
                logger.info(String.format(
                        Locale.US,
                        "[TRANSFER START] id=%d | localPort=%d -> %s:%d | file=\"%s\" (%d bytes, %d data packets, chunk=%d B, timeout=%d ms, maxRetries=%d, maxRestarts=%d) | sha256=%s",
                        transferId,
                        socketManager.getLocalPort(),
                        socketManager.getReceiverHostAddress(),
                        socketManager.getReceiverPort(),
                        fileName,
                        fileSize,
                        totalDataPackets,
                        chunkSize,
                        config.getTimeoutMs(),
                        config.getMaxRetries(),
                        maxRestarts,
                        HashUtil.toHex(sha256)
                ));
            } else {
                metrics.restarts++;
                logger.warn(String.format(
                        "[TRANSFER RESTART] Restarting \"%s\" from scratch (restart %d/%d) with new id=%d | previousReason=%s",
                        fileName,
                        restart,
                        maxRestarts,
                        transferId,
                        lastFailureReason
                ));
            }

            try {
                activeTransferId = transferId;
                activeSeq = 0;

                StartMetadata metadata = new StartMetadata(fileName, fileSize, totalDataPackets, sha256);
                Packet startPacket = Packet.start(transferId, metadata.encode());
                sendAndWaitAck(startPacket, PacketFlags.START, metrics);

                if (totalDataPackets == 0) {
                    activeSeq = 1;
                    Packet emptyFin = Packet.fin(transferId, 1);
                    sendAndWaitAck(emptyFin, PacketFlags.FIN, metrics);
                } else {
                    sendDataChunks(filePath, transferId, totalDataPackets, chunkSize, metrics);
                }

                activeTransferId = 0;
                long durationMs = Math.max(1, (System.nanoTime() - overallStartNanos) / 1_000_000);
                double throughputKBps = (fileSize / 1024.0) / (durationMs / 1000.0);

                logger.info(String.format(
                        Locale.US,
                        "[TRANSFER COMPLETE] id=%d | file=\"%s\" (%d bytes) | dataPackets=%d | duration=%d ms (%.2f s) | throughput=%.2f KB/s | retransmissions=%d | nacks=%d | corruptAcks=%d | restarts=%d | sha256=%s",
                        transferId,
                        fileName,
                        fileSize,
                        totalDataPackets,
                        durationMs,
                        durationMs / 1000.0,
                        throughputKBps,
                        metrics.retransmissions,
                        metrics.nacksReceived,
                        metrics.corruptAcksIgnored,
                        metrics.restarts,
                        HashUtil.toHex(sha256)
                ));
                return;
            } catch (UDPException e) {
                int failedSeq = activeSeq;
                activeTransferId = 0;
                sendAbortQuietly(transferId, failedSeq);
                if (e.getErrorCode() != ErrorCode.RECEIVER_UNREACHABLE) {
                    throw e;
                }
                lastErrorCode = e.getErrorCode();
                lastFailureReason = e.getMessage();
            }
        }

        long durationMs = (System.nanoTime() - overallStartNanos) / 1_000_000;
        throw new UDPException(
                lastErrorCode,
                String.format(
                        Locale.US,
                        "Transfer failed for \"%s\" after %d restarts (duration=%d ms, retransmissions=%d, nacks=%d): %s",
                        fileName,
                        maxRestarts,
                        durationMs,
                        metrics.retransmissions,
                        metrics.nacksReceived,
                        lastFailureReason
                )
        );
    }

    private void sendDataChunks(
            Path filePath,
            int transferId,
            int totalDataPackets,
            int chunkSize,
            TransferMetrics metrics
    ) throws UDPException {
        byte[] buffer = new byte[chunkSize];

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            for (int seq = 1; seq <= totalDataPackets; seq++) {
                activeSeq = seq;
                int bytesRead = readFully(inputStream, buffer);
                if (bytesRead <= 0) {
                    throw new UDPException(ErrorCode.FILE_IO_ERROR, "Unexpected EOF while reading file at seq=" + seq);
                }

                byte[] chunk = bytesRead == buffer.length ? buffer : Arrays.copyOf(buffer, bytesRead);
                boolean isLast = (seq == totalDataPackets);

                if (isLast) {
                    Packet dataFinPacket = Packet.dataFin(transferId, seq, chunk);
                    sendAndWaitAck(dataFinPacket, PacketFlags.FIN, metrics);
                } else {
                    Packet dataPacket = Packet.data(transferId, seq, chunk);
                    sendAndWaitAck(dataPacket, (byte) 0, metrics);
                }
            }
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed while reading file: " + e.getMessage(), e);
        }
    }

    private Packet sendAndWaitAck(Packet packet,
                                  byte requiredExtraFlag,
                                  TransferMetrics metrics) throws UDPException
    {
        int expectedSeq = packet.getSequenceNumber();
        int maxRetries = config.getMaxRetries();
        long timeoutNanos = config.getTimeoutMs() * 1_000_000L;

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            if (attempt > 0) {
                metrics.retransmissions++;
                logger.warn(String.format(
                        "[RETRANSMIT] id=%d | flags=%s | seq=%d | retry=%d/%d",
                        packet.getTransferId(),
                        PacketFlags.describe(packet.getFlags()),
                        expectedSeq,
                        attempt,
                        maxRetries
                ));
            }

            socketManager.send(packet);
            long deadline = System.nanoTime() + timeoutNanos;

            while (true) {
                long remainingNanos = deadline - System.nanoTime();
                if (remainingNanos <= 0) {
                    break;
                }

                int remainingMs = (int) Math.max(1, (remainingNanos + 999_999L) / 1_000_000L);
                try {
                    Packet reply = socketManager.receive(remainingMs);

                    if (isNackFor(reply, packet.getTransferId(), expectedSeq)) {
                        metrics.nacksReceived++;
                        logger.warn(String.format(
                                "[NACK RECEIVED] id=%d | seq=%d | Receiver reported corrupt packet -> retransmitting immediately",
                                packet.getTransferId(),
                                expectedSeq
                        ));
                        break;
                    }

                    if (isExpectedAck(reply, packet.getTransferId(), expectedSeq, requiredExtraFlag)) {
                        return reply;
                    }
                } catch (SocketTimeoutException e) {
                    break;
                } catch (CorruptPacketException e) {
                    metrics.corruptAcksIgnored++;
                    logger.warn(String.format(
                            "[CORRUPT ACK] id=%d | waitingForSeq=%d | %s",
                            packet.getTransferId(),
                            expectedSeq,
                            e.formatMessage()
                    ));
                }
            }
        }

        throw new UDPException(
                ErrorCode.RECEIVER_UNREACHABLE,
                "No valid ACK for " + PacketFlags.describe(packet.getFlags())
                        + " seq=" + expectedSeq
                        + " after " + maxRetries + " retries"
        );
    }

    private static boolean isNackFor(Packet reply, int transferId, int expectedSeq) {
        return reply.getTransferId() == transferId
                && reply.hasFlag(PacketFlags.ACK)
                && reply.hasFlag(PacketFlags.ERR)
                && !reply.hasFlag(PacketFlags.FIN)
                && reply.getAckNumber() == expectedSeq;
    }

    private static boolean isExpectedAck(Packet reply, int transferId, int expectedAckNum, byte requiredExtraFlag) {
        if (reply.getTransferId() != transferId) {
            return false;
        }
        if (!reply.hasFlag(PacketFlags.ACK) || reply.hasFlag(PacketFlags.ERR)) {
            return false;
        }
        if (requiredExtraFlag != 0 && !reply.hasFlag(requiredExtraFlag)) {
            return false;
        }
        return reply.getAckNumber() == expectedAckNum;
    }

    private static int readFully(InputStream in, byte[] buffer) throws IOException {
        int totalRead = 0;
        while (totalRead < buffer.length) {
            int n = in.read(buffer, totalRead, buffer.length - totalRead);
            if (n == -1) {
                break;
            }
            totalRead += n;
        }
        return totalRead;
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

    private void sendAbortQuietly(int transferId, int seq) {
        try {
            socketManager.send(Packet.abort(transferId, seq));
            logger.warn(String.format("[TRANSFER ABORT] id=%d | seq=%d | Sent FIN|ERR to notify receiver", transferId, seq));
        } catch (UDPException ignored) {
            // Best-effort notification; receiver's idle timeout acts as fallback
        }
    }

    private Path resolveInputFile(String fileNameOrPath) {
        Path candidate = Path.of(fileNameOrPath);
        if (candidate.isAbsolute() || Files.exists(candidate)) {
            return candidate;
        }
        return config.getOutboxDir().resolve(fileNameOrPath);
    }

    private static final class TransferMetrics {
        int retransmissions;
        int nacksReceived;
        int corruptAcksIgnored;
        int restarts;
    }
}
