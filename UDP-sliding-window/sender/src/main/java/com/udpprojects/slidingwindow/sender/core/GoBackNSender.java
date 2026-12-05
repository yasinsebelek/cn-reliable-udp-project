package com.udpprojects.slidingwindow.sender.core;

import com.udpprojects.slidingwindow.sender.config.UDPConfig;
import com.udpprojects.slidingwindow.sender.exception.CorruptPacketException;
import com.udpprojects.slidingwindow.sender.exception.ErrorCode;
import com.udpprojects.slidingwindow.sender.exception.UDPException;
import com.udpprojects.slidingwindow.sender.io.HashUtil;
import com.udpprojects.slidingwindow.sender.logging.UDPLogger;
import com.udpprojects.slidingwindow.sender.network.UDPSocketManager;
import com.udpprojects.slidingwindow.sender.protocol.Packet;
import com.udpprojects.slidingwindow.sender.protocol.PacketFlags;
import com.udpprojects.slidingwindow.sender.protocol.SlidingWindow;
import com.udpprojects.slidingwindow.sender.protocol.StartMetadata;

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

public class GoBackNSender {

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    private volatile int configuredWindowSize;
    private volatile int activeTransferId;
    private volatile int activeBaseSeq;

    public GoBackNSender(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
        this.configuredWindowSize = config.getWindowSize();
    }

    public int getConfiguredWindowSize() {
        return configuredWindowSize;
    }

    public void setConfiguredWindowSize(int windowSize) throws UDPException {
        if (windowSize < 1 || windowSize > 65535) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Window size must be between 1 and 65535: " + windowSize);
        }
        this.configuredWindowSize = windowSize;
    }

    public void abortActiveTransfer() {
        int id = activeTransferId;
        int seq = activeBaseSeq;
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
        int senderWindow = this.configuredWindowSize;
        int totalDataPackets = fileSize == 0 ? 0 : (int) ((fileSize + chunkSize - 1) / chunkSize);
        byte[] sha256 = HashUtil.sha256(filePath);
        int maxRestarts = config.getMaxRestarts();

        TransferMetrics metrics = new TransferMetrics();
        long overallStartNanos = System.nanoTime();
        String lastFailureReason = "Unknown error";

        for (int restart = 0; restart <= maxRestarts; restart++) {
            int transferId = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);

            if (restart == 0) {
                logger.info(String.format(
                        Locale.US,
                        "[TRANSFER START] id=%d | localPort=%d -> %s:%d | file=\"%s\" (%d bytes, %d data packets, window=%d, chunk=%d B, timeout=%d ms, maxRetries=%d, maxRestarts=%d) | sha256=%s",
                        transferId,
                        socketManager.getLocalPort(),
                        socketManager.getReceiverHostAddress(),
                        socketManager.getReceiverPort(),
                        fileName,
                        fileSize,
                        totalDataPackets,
                        senderWindow,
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
                activeBaseSeq = 0;

                // 1. START handshake (seq = 0 -> expect START | ACK with receiver's advertised window)
                StartMetadata metadata = new StartMetadata(fileName, fileSize, totalDataPackets, sha256);
                Packet startPacket = Packet.start(transferId, senderWindow, metadata.encode());
                Packet startAck = sendControlAndWaitAck(startPacket, PacketFlags.START, metrics);
                int receiverWindow = startAck.getWindowSize();

                int effectiveWindow;
                if (totalDataPackets == 0) {
                    activeBaseSeq = 1;
                    effectiveWindow = receiverWindow > 0 ? Math.min(senderWindow, receiverWindow) : senderWindow;
                    Packet emptyFin = Packet.fin(transferId, 1, effectiveWindow);
                    sendControlAndWaitAck(emptyFin, PacketFlags.FIN, metrics);
                } else {
                    effectiveWindow = sendWithGoBackN(
                            filePath,
                            transferId,
                            totalDataPackets,
                            chunkSize,
                            senderWindow,
                            receiverWindow,
                            metrics
                    );
                }

                activeTransferId = 0;
                long durationMs = Math.max(1, (System.nanoTime() - overallStartNanos) / 1_000_000);
                double throughputKBps = (fileSize / 1024.0) / (durationMs / 1000.0);

                logger.info(String.format(
                        Locale.US,
                        "[TRANSFER COMPLETE] id=%d | file=\"%s\" (%d bytes) | dataPackets=%d | window=%d (effective=%d) | duration=%d ms (%.2f s) | throughput=%.2f KB/s | retransmissions=%d (gbnEvents=%d) | nacks=%d | corruptAcks=%d | restarts=%d | sha256=%s",
                        transferId,
                        fileName,
                        fileSize,
                        totalDataPackets,
                        senderWindow,
                        effectiveWindow,
                        durationMs,
                        durationMs / 1000.0,
                        throughputKBps,
                        metrics.retransmissions,
                        metrics.gbnEvents,
                        metrics.nacksReceived,
                        metrics.corruptAcksIgnored,
                        metrics.restarts,
                        HashUtil.toHex(sha256)
                ));
                return;
            } catch (UDPException e) {
                int failedSeq = activeBaseSeq;
                activeTransferId = 0;
                sendAbortQuietly(transferId, failedSeq);
                if (e.getErrorCode() != ErrorCode.RECEIVER_UNREACHABLE) {
                    throw e;
                }
                lastFailureReason = e.getMessage();
            }
        }

        long durationMs = (System.nanoTime() - overallStartNanos) / 1_000_000;
        throw new UDPException(
                ErrorCode.RECEIVER_UNREACHABLE,
                String.format(
                        Locale.US,
                        "Transfer failed for \"%s\" after %d restarts (duration=%d ms, retransmissions=%d, gbnEvents=%d, nacks=%d): %s",
                        fileName,
                        maxRestarts,
                        durationMs,
                        metrics.retransmissions,
                        metrics.gbnEvents,
                        metrics.nacksReceived,
                        lastFailureReason
                )
        );
    }

    /**
     * Core Go-Back-N pipelined transfer loop:
     * - Keeps up to effectiveWindow packets in flight simultaneously.
     * - Runs a single timer for the oldest unacknowledged packet (base).
     * - Slides window forward on cumulative ACKs and adapts to receiver's advertised WindowSize.
     * - On timeout or NACK for base, retransmits all unacknowledged packets [base .. nextSeqNum-1].
     */
    private int sendWithGoBackN(
            Path filePath,
            int transferId,
            int totalDataPackets,
            int chunkSize,
            int senderWindow,
            int receiverWindow,
            TransferMetrics metrics
    ) throws UDPException {
        SlidingWindow window = new SlidingWindow(senderWindow, receiverWindow);
        long timeoutNanos = config.getTimeoutMs() * 1_000_000L;
        int maxRetries = config.getMaxRetries();

        byte[] readBuffer = new byte[chunkSize];
        long timerDeadlineNanos = 0;
        int consecutiveRetriesAtBase = 0;
        boolean finAcknowledged = false;

        try (InputStream inputStream = Files.newInputStream(filePath)) {
            while (!finAcknowledged) {
                // Step A: Fill available window slots with new DATA / DATA|FIN packets
                while (window.canSendMore() && window.getNextSeqNum() <= totalDataPackets) {
                    int seq = window.getNextSeqNum();
                    int bytesRead = readFully(inputStream, readBuffer);
                    if (bytesRead <= 0) {
                        throw new UDPException(ErrorCode.FILE_IO_ERROR, "Unexpected EOF while reading file at seq=" + seq);
                    }

                    byte[] chunk = Arrays.copyOf(readBuffer, bytesRead);
                    int advertisedWindow = window.getEffectiveWindowSize();
                    boolean isLast = (seq == totalDataPackets);

                    Packet packet = isLast
                            ? Packet.dataFin(transferId, seq, advertisedWindow, chunk)
                            : Packet.data(transferId, seq, advertisedWindow, chunk);

                    boolean wasEmpty = window.isEmpty();
                    window.addPacket(packet);
                    if (wasEmpty) {
                        timerDeadlineNanos = System.nanoTime() + timeoutNanos;
                    }
                    activeBaseSeq = window.getBase();
                    socketManager.send(packet);
                }

                // Step B: Wait for cumulative ACK / FIN|ACK / NACK until base timer expires
                long remainingNanos = timerDeadlineNanos - System.nanoTime();
                if (remainingNanos <= 0) {
                    consecutiveRetriesAtBase = retransmitWindow(
                            transferId,
                            window,
                            consecutiveRetriesAtBase,
                            maxRetries,
                            "TIMEOUT",
                            metrics
                    );
                    timerDeadlineNanos = System.nanoTime() + timeoutNanos;
                    continue;
                }

                int remainingMs = (int) Math.max(1, (remainingNanos + 999_999L) / 1_000_000L);
                try {
                    Packet reply = socketManager.receive(remainingMs);
                    if (reply.getTransferId() != transferId) {
                        continue;
                    }

                    // 1. NACK (ACK|ERR without FIN) for current base -> immediate Go-Back-N retransmit
                    if (isNackFor(reply, transferId, window.getBase())) {
                        metrics.nacksReceived++;
                        window.updateReceiverWindow(reply.getWindowSize());
                        logger.warn(String.format(
                                "[NACK RECEIVED] id=%d | base=%d | Receiver reported corrupt packet -> immediate Go-Back-N",
                                transferId,
                                window.getBase()
                        ));
                        consecutiveRetriesAtBase = retransmitWindow(
                                transferId,
                                window,
                                consecutiveRetriesAtBase,
                                maxRetries,
                                "NACK",
                                metrics
                        );
                        timerDeadlineNanos = System.nanoTime() + timeoutNanos;
                        continue;
                    }

                    // 2. Normal cumulative ACK or FIN|ACK (must have ACK and no ERR)
                    if (!reply.hasFlag(PacketFlags.ACK) || reply.hasFlag(PacketFlags.ERR)) {
                        continue;
                    }
                    if (reply.hasFlag(PacketFlags.START)) {
                        continue; // stale START|ACK
                    }

                    window.updateReceiverWindow(reply.getWindowSize());
                    int ackNum = reply.getAckNumber();

                    if (reply.hasFlag(PacketFlags.FIN) && ackNum == totalDataPackets) {
                        window.acknowledgeUpTo(totalDataPackets);
                        finAcknowledged = true;
                        continue;
                    }

                    if (window.acknowledgeUpTo(ackNum)) {
                        consecutiveRetriesAtBase = 0;
                        activeBaseSeq = window.getBase();
                        if (window.getBase() > totalDataPackets) {
                            finAcknowledged = true;
                        } else if (!window.isEmpty()) {
                            // Restart single timer for the new oldest unacknowledged packet (base)
                            timerDeadlineNanos = System.nanoTime() + timeoutNanos;
                        }
                    }
                } catch (SocketTimeoutException e) {
                    consecutiveRetriesAtBase = retransmitWindow(
                            transferId,
                            window,
                            consecutiveRetriesAtBase,
                            maxRetries,
                            "TIMEOUT",
                            metrics
                    );
                    timerDeadlineNanos = System.nanoTime() + timeoutNanos;
                } catch (CorruptPacketException e) {
                    metrics.corruptAcksIgnored++;
                    logger.warn(String.format(
                            "[CORRUPT ACK] id=%d | base=%d | %s",
                            transferId,
                            window.getBase(),
                            e.formatMessage()
                    ));
                }
            }
        } catch (IOException e) {
            throw new UDPException(ErrorCode.FILE_IO_ERROR, "Failed while reading file: " + e.getMessage(), e);
        }

        return window.getEffectiveWindowSize();
    }

    private int retransmitWindow(
            int transferId,
            SlidingWindow window,
            int consecutiveRetriesAtBase,
            int maxRetries,
            String trigger,
            TransferMetrics metrics
    ) throws UDPException {
        int nextRetry = consecutiveRetriesAtBase + 1;
        if (nextRetry > maxRetries) {
            throw new UDPException(
                    ErrorCode.RECEIVER_UNREACHABLE,
                    "No valid cumulative ACK advancing base=" + window.getBase() + " after " + maxRetries + " retries"
            );
        }

        List<Packet> toResend = window.getUnacknowledgedPackets();
        int firstSeq = toResend.get(0).getSequenceNumber();
        int lastSeq = toResend.get(toResend.size() - 1).getSequenceNumber();

        metrics.gbnEvents++;
        logger.warn(String.format(
                "[GO-BACK-N] id=%d | trigger=%s | resending seq [%d..%d] (%d packets) | retry=%d/%d",
                transferId,
                trigger,
                firstSeq,
                lastSeq,
                toResend.size(),
                nextRetry,
                maxRetries
        ));

        for (Packet packet : toResend) {
            socketManager.send(packet);
            metrics.retransmissions++;
        }
        return nextRetry;
    }

    private Packet sendControlAndWaitAck(Packet packet, byte requiredExtraFlag, TransferMetrics metrics)
            throws UDPException {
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
                        break;
                    }
                    if (reply.getTransferId() == packet.getTransferId()
                            && reply.hasFlag(PacketFlags.ACK)
                            && !reply.hasFlag(PacketFlags.ERR)
                            && reply.hasFlag(requiredExtraFlag)
                            && reply.getAckNumber() == expectedSeq) {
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

    private void sendAbortQuietly(int transferId, int seq) {
        try {
            socketManager.send(Packet.abort(transferId, seq));
            logger.warn(String.format("[TRANSFER ABORT] id=%d | seq=%d | Sent FIN|ERR to notify receiver", transferId, seq));
        } catch (UDPException ignored) {
            // Best-effort notification; receiver's idle timeout acts as fallback
        }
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

    private Path resolveInputFile(String fileNameOrPath) {
        Path candidate = Path.of(fileNameOrPath);
        if (candidate.isAbsolute() || Files.exists(candidate)) {
            return candidate;
        }
        return config.getOutboxDir().resolve(fileNameOrPath);
    }

    private static final class TransferMetrics {
        int retransmissions;
        int gbnEvents;
        int nacksReceived;
        int corruptAcksIgnored;
        int restarts;
    }
}
