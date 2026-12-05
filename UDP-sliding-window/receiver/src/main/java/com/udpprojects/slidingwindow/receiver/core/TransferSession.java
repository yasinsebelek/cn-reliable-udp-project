package com.udpprojects.slidingwindow.receiver.core;

import com.udpprojects.slidingwindow.receiver.exception.UDPException;
import com.udpprojects.slidingwindow.receiver.io.FileAssembler;

import java.net.SocketAddress;

/**
 * Holds independent per-transfer state keyed by TransferId for Go-Back-N Receiver.
 */
final class TransferSession implements AutoCloseable {

    private final int transferId;
    private final SocketAddress senderAddress;
    private final String fileName;
    private final int senderWindowSize;
    private final FileAssembler fileAssembler;
    private final long startNanos;

    private int expectedSeq;
    private int acceptedDataPackets;
    private int duplicatesIgnored;
    private int outOfOrderIgnored;
    private int corruptPacketsDropped;
    private long lastActivityNanos;

    TransferSession(
            int transferId,
            SocketAddress senderAddress,
            String fileName,
            int senderWindowSize,
            FileAssembler fileAssembler
    ) {
        this.transferId = transferId;
        this.senderAddress = senderAddress;
        this.fileName = fileName;
        this.senderWindowSize = senderWindowSize;
        this.fileAssembler = fileAssembler;
        this.expectedSeq = 1;
        long now = System.nanoTime();
        this.startNanos = now;
        this.lastActivityNanos = now;
    }

    int getTransferId() {
        return transferId;
    }

    SocketAddress getSenderAddress() {
        return senderAddress;
    }

    String getFileName() {
        return fileName;
    }

    int getSenderWindowSize() {
        return senderWindowSize;
    }

    FileAssembler getFileAssembler() {
        return fileAssembler;
    }

    long getStartNanos() {
        return startNanos;
    }

    int getExpectedSeq() {
        return expectedSeq;
    }

    void advanceExpectedSeq() {
        expectedSeq++;
    }

    int getAcceptedDataPackets() {
        return acceptedDataPackets;
    }

    void recordAcceptedDataPacket() {
        acceptedDataPackets++;
    }

    int getDuplicatesIgnored() {
        return duplicatesIgnored;
    }

    void recordDuplicate() {
        duplicatesIgnored++;
    }

    int getOutOfOrderIgnored() {
        return outOfOrderIgnored;
    }

    void recordOutOfOrder() {
        outOfOrderIgnored++;
    }

    int getCorruptPacketsDropped() {
        return corruptPacketsDropped;
    }

    void recordCorrupt() {
        corruptPacketsDropped++;
    }

    void touch() {
        lastActivityNanos = System.nanoTime();
    }

    boolean isExpired(long nowNanos, long idleTimeoutNanos) {
        return (nowNanos - lastActivityNanos) >= idleTimeoutNanos;
    }

    @Override
    public void close() throws UDPException {
        fileAssembler.close();
    }
}
