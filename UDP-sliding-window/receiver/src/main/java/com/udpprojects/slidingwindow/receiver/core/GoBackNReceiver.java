package com.udpprojects.slidingwindow.receiver.core;

import com.udpprojects.slidingwindow.receiver.config.UDPConfig;
import com.udpprojects.slidingwindow.receiver.exception.CorruptPacketException;
import com.udpprojects.slidingwindow.receiver.exception.ExceptionHandler;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;
import com.udpprojects.slidingwindow.receiver.io.FileAssembler;
import com.udpprojects.slidingwindow.receiver.io.HashUtil;
import com.udpprojects.slidingwindow.receiver.logging.UDPLogger;
import com.udpprojects.slidingwindow.receiver.network.ReceivedDatagram;
import com.udpprojects.slidingwindow.receiver.network.UDPSocketManager;
import com.udpprojects.slidingwindow.receiver.protocol.Packet;
import com.udpprojects.slidingwindow.receiver.protocol.PacketFlags;
import com.udpprojects.slidingwindow.receiver.protocol.StartMetadata;

import java.net.SocketAddress;
import java.net.SocketTimeoutException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Go-Back-N Receiver:
 * - Accepts only in-order packets (seq == expectedSeq).
 * - Discards duplicate (seq < expectedSeq) and out-of-order (seq > expectedSeq) packets
 *   and replies with a cumulative ACK for the highest contiguous sequence received (expectedSeq - 1).
 * - Advertises receiver window size in every ACK header for TCP-style flow control.
 * - Supports multiple concurrent transfers keyed by TransferId.
 */
public class GoBackNReceiver implements AutoCloseable {

    private static final int CLEANUP_POLL_MS = 1_000;
    private static final int MAX_COMPLETED_CACHE = 32;

    private final UDPConfig config;
    private final UDPSocketManager socketManager;
    private final UDPLogger logger;

    private final Map<Integer, TransferSession> activeSessions = new HashMap<>();

    private final Map<Integer, Integer> completedTransfers =
            new LinkedHashMap<>(MAX_COMPLETED_CACHE, 0.75f, false) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Integer, Integer> eldest) {
                    return size() > MAX_COMPLETED_CACHE;
                }
            };

    private long lastCleanupNanos = System.nanoTime();

    public GoBackNReceiver(UDPConfig config, UDPSocketManager socketManager, UDPLogger logger) {
        this.config = config;
        this.socketManager = socketManager;
        this.logger = logger;
    }

    public void startListening() throws UDPException {
        while (!socketManager.isClosed()) {
            int timeoutMs = activeSessions.isEmpty() ? 0 : CLEANUP_POLL_MS;
            ReceivedDatagram received;
            try {
                received = socketManager.receive(timeoutMs);
            } catch (SocketTimeoutException e) {
                cleanupExpiredSessions(true);
                continue;
            } catch (CorruptPacketException e) {
                handleCorruptPacket(e);
                cleanupExpiredSessions(false);
                continue;
            } catch (UDPException e) {
                if (socketManager.isClosed()) {
                    break;
                }
                ExceptionHandler.handle(e, logger);
                continue;
            }

            try {
                handlePacket(received.packet(), received.senderAddress());
            } catch (UDPException e) {
                ExceptionHandler.handle(e, logger);
            }
            cleanupExpiredSessions(false);
        }
    }

    private void cleanupExpiredSessions(boolean force) throws UDPException {
        if (activeSessions.isEmpty()) {
            return;
        }
        long now = System.nanoTime();
        if (!force && (now - lastCleanupNanos) < CLEANUP_POLL_MS * 1_000_000L) {
            return;
        }
        lastCleanupNanos = now;

        long idleTimeoutNanos = config.getIdleTimeoutMs() * 1_000_000L;
        Iterator<Map.Entry<Integer, TransferSession>> it = activeSessions.entrySet().iterator();
        while (it.hasNext()) {
            TransferSession session = it.next().getValue();
            if (session.isExpired(now, idleTimeoutNanos)) {
                it.remove();
                session.close();
                logger.warn(String.format(
                        "[TRANSFER TIMEOUT] id=%d | from %s | file=\"%s\" | No packets for %d ms -> incomplete '.part' deleted (active=%d)",
                        session.getTransferId(),
                        session.getSenderAddress(),
                        session.getFileName(),
                        config.getIdleTimeoutMs(),
                        activeSessions.size()
                ));
            }
        }
    }

    private void handleCorruptPacket(CorruptPacketException e) throws UDPException {
        SocketAddress senderAddress = e.getSenderAddress();
        List<TransferSession> matching = activeSessions.values().stream()
                .filter(s -> s.getSenderAddress().equals(senderAddress))
                .toList();

        if (matching.size() == 1) {
            TransferSession session = matching.get(0);
            session.recordCorrupt();
            session.touch();
            socketManager.send(
                    Packet.nack(session.getTransferId(), session.getExpectedSeq(), config.getAdvertisedWindow()),
                    senderAddress
            );
            logger.warn(String.format(
                    "[CORRUPT] id=%d | from %s | %s -> sent NACK (expectedSeq=%d)",
                    session.getTransferId(),
                    senderAddress,
                    e.formatMessage(),
                    session.getExpectedSeq()
            ));
        } else {
            logger.warn(String.format(
                    "[CORRUPT] from %s | %s -> discarded (matchingSessions=%d, no unambiguous NACK)",
                    senderAddress,
                    e.formatMessage(),
                    matching.size()
            ));
        }
    }

    private void handlePacket(Packet packet, SocketAddress senderAddress) throws UDPException {
        if (packet.hasFlag(PacketFlags.START)) {
            handleStart(packet, senderAddress);
            return;
        }

        if (packet.hasFlag(PacketFlags.DATA) || packet.hasFlag(PacketFlags.FIN)) {
            handleDataOrFin(packet, senderAddress);
            return;
        }

        logger.warn("Ignored unexpected packet with flags=" + PacketFlags.describe(packet.getFlags()));
    }

    private void handleStart(Packet packet, SocketAddress senderAddress) throws UDPException {
        int transferId = packet.getTransferId();
        int advertisedWindow = config.getAdvertisedWindow();

        TransferSession existing = activeSessions.get(transferId);
        if (existing != null) {
            existing.recordDuplicate();
            existing.touch();
            logger.warn(String.format(
                    "[DUPLICATE] id=%d | from %s | flags=START | seq=0 | re-sending START|ACK (win=%d)",
                    transferId,
                    senderAddress,
                    advertisedWindow
            ));
            socketManager.send(Packet.startAck(transferId, advertisedWindow), senderAddress);
            return;
        }

        if (completedTransfers.containsKey(transferId)) {
            logger.warn(String.format(
                    "[DUPLICATE] id=%d | from %s | flags=START (already completed) | ignored",
                    transferId,
                    senderAddress
            ));
            return;
        }

        StartMetadata metadata;
        try {
            metadata = StartMetadata.decode(packet.getPayload());
        } catch (IllegalArgumentException e) {
            logger.warn("[CORRUPT] Invalid START metadata from " + senderAddress + " ignored: " + e.getMessage());
            return;
        }

        FileAssembler assembler = new FileAssembler(config.getInboxDir());
        assembler.start(transferId, metadata.getFileName(), metadata.getSha256());

        TransferSession session = new TransferSession(
                transferId,
                senderAddress,
                metadata.getFileName(),
                packet.getWindowSize(),
                assembler
        );
        activeSessions.put(transferId, session);

        socketManager.send(Packet.startAck(transferId, advertisedWindow), senderAddress);

        logger.info(String.format(
                Locale.US,
                "[TRANSFER START] id=%d | from %s | file=\"%s\" (%d bytes, %d data packets, senderWin=%d, receiverWin=%d) | activeTransfers=%d | expectedSha256=%s",
                transferId,
                senderAddress,
                metadata.getFileName(),
                metadata.getFileSize(),
                metadata.getTotalDataPackets(),
                packet.getWindowSize(),
                advertisedWindow,
                activeSessions.size(),
                HashUtil.toHex(metadata.getSha256())
        ));
    }

    private void handleDataOrFin(Packet packet, SocketAddress senderAddress) throws UDPException {
        int transferId = packet.getTransferId();
        int seq = packet.getSequenceNumber();
        int advertisedWindow = config.getAdvertisedWindow();

        // Explicit transfer abort from sender (FIN | ERR)
        if (packet.hasFlag(PacketFlags.FIN) && packet.hasFlag(PacketFlags.ERR)) {
            TransferSession aborted = activeSessions.remove(transferId);
            if (aborted != null) {
                aborted.close();
                logger.warn(String.format(
                        "[TRANSFER ABORTED] id=%d | from %s | file=\"%s\" | Sender sent FIN|ERR -> incomplete '.part' deleted (active=%d)",
                        transferId,
                        senderAddress,
                        aborted.getFileName(),
                        activeSessions.size()
                ));
            }
            return;
        }

        // Duplicate final DATA|FIN / FIN after transfer already completed
        Integer completedFinSeq = completedTransfers.get(transferId);
        if (completedFinSeq != null && packet.hasFlag(PacketFlags.FIN) && seq == completedFinSeq) {
            logger.warn(String.format(
                    "[DUPLICATE] id=%d | from %s | flags=%s | seq=%d (already completed) | re-sending FIN|ACK",
                    transferId,
                    senderAddress,
                    PacketFlags.describe(packet.getFlags()),
                    seq
            ));
            socketManager.send(Packet.finAck(transferId, seq, advertisedWindow), senderAddress);
            return;
        }

        TransferSession session = activeSessions.get(transferId);
        if (session == null) {
            return;
        }

        session.touch();
        int expectedSeq = session.getExpectedSeq();

        if (seq == expectedSeq) {
            if (packet.hasFlag(PacketFlags.DATA) && packet.getPayload().length > 0) {
                session.getFileAssembler().append(packet.getPayload());
                session.recordAcceptedDataPacket();
            }
            session.advanceExpectedSeq();

            if (packet.hasFlag(PacketFlags.FIN)) {
                finalizeSession(session, seq, senderAddress);
            } else {
                socketManager.send(Packet.ack(transferId, seq, advertisedWindow), senderAddress);
            }
            return;
        }

        // Go-Back-N cumulative ACK rule: for both duplicate (seq < expectedSeq) and out-of-order (seq > expectedSeq),
        // discard the packet and re-send the highest contiguous ACK (expectedSeq - 1).
        Packet cumulativeAck = expectedSeq == 1
                ? Packet.startAck(transferId, advertisedWindow)
                : Packet.ack(transferId, expectedSeq - 1, advertisedWindow);
        socketManager.send(cumulativeAck, senderAddress);

        if (seq < expectedSeq) {
            session.recordDuplicate();
            logger.warn(String.format(
                    "[DUPLICATE] id=%d | from %s | seq=%d (expected=%d) | not written, sent cumulative ACK(%d)",
                    transferId,
                    senderAddress,
                    seq,
                    expectedSeq,
                    cumulativeAck.getAckNumber()
            ));
        } else {
            session.recordOutOfOrder();
            logger.warn(String.format(
                    "[OUT-OF-ORDER] id=%d | from %s | seq=%d (expected=%d) | discarded (GBN), sent cumulative ACK(%d)",
                    transferId,
                    senderAddress,
                    seq,
                    expectedSeq,
                    cumulativeAck.getAckNumber()
            ));
        }
    }

    private void finalizeSession(TransferSession session, int finSeq, SocketAddress senderAddress) throws UDPException {
        int transferId = session.getTransferId();
        activeSessions.remove(transferId);

        // 1. Transport layer complete: acknowledge FIN immediately without blocking the network on disk I/O
        completedTransfers.put(transferId, finSeq);
        socketManager.send(Packet.finAck(transferId, finSeq, config.getAdvertisedWindow()), senderAddress);

        // 2. Storage/application layer: flush file and verify end-to-end SHA-256 locally
        FileAssembler.VerificationResult result = session.getFileAssembler().finishAndVerify();
        long durationMs = Math.max(1, (System.nanoTime() - session.getStartNanos()) / 1_000_000);
        double throughputKBps = (result.bytesWritten() / 1024.0) / (durationMs / 1000.0);

        if (result.hashMatched()) {
            logger.info(String.format(
                    Locale.US,
                    "[TRANSFER COMPLETE] id=%d | from %s | saved=\"%s\" (%d bytes, %d data packets, senderWin=%d) | duration=%d ms (%.2f s) | throughput=%.2f KB/s | duplicates=%d | outOfOrder=%d | corrupt=%d | activeTransfers=%d | sha256=MATCH (%s)",
                    transferId,
                    senderAddress,
                    result.finalPath(),
                    result.bytesWritten(),
                    session.getAcceptedDataPackets(),
                    session.getSenderWindowSize(),
                    durationMs,
                    durationMs / 1000.0,
                    throughputKBps,
                    session.getDuplicatesIgnored(),
                    session.getOutOfOrderIgnored(),
                    session.getCorruptPacketsDropped(),
                    activeSessions.size(),
                    HashUtil.toHex(result.actualSha256())
            ));
        } else {
            logger.error(String.format(
                    Locale.US,
                    "[TRANSFER CORRUPT] id=%d | from %s | file=\"%s\" discarded | bytes=%d | sha256=MISMATCH (actual=%s)",
                    transferId,
                    senderAddress,
                    result.finalPath(),
                    result.bytesWritten(),
                    HashUtil.toHex(result.actualSha256())
            ));
        }
    }

    @Override
    public void close() throws UDPException {
        for (TransferSession session : activeSessions.values()) {
            session.close();
        }
        activeSessions.clear();
    }
}
