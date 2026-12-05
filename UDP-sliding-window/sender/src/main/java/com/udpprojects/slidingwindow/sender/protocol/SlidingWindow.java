package com.udpprojects.slidingwindow.sender.protocol;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Go-Back-N sender sliding window:
 * Tracks [base .. nextSeqNum - 1] in flight, capped by effectiveWindowSize = min(senderWindow, receiverWindow).
 */
public class SlidingWindow {

    private final int maxWindowSize;
    private int effectiveWindowSize;
    private int base;
    private int nextSeqNum;
    private final Map<Integer, Packet> inFlight;

    public SlidingWindow(int maxWindowSize, int receiverAdvertisedWindow) {
        if (maxWindowSize <= 0) {
            throw new IllegalArgumentException("Window size must be positive: " + maxWindowSize);
        }
        this.maxWindowSize = maxWindowSize;
        this.effectiveWindowSize = maxWindowSize;
        this.base = 1;
        this.nextSeqNum = 1;
        this.inFlight = new LinkedHashMap<>();
        updateReceiverWindow(receiverAdvertisedWindow);
    }

    public boolean canSendMore() {
        return (nextSeqNum - base) < effectiveWindowSize;
    }

    public boolean isEmpty() {
        return inFlight.isEmpty();
    }

    public void addPacket(Packet packet) {
        if (packet.getSequenceNumber() != nextSeqNum) {
            throw new IllegalStateException(
                    "Expected nextSeqNum=" + nextSeqNum + " but got seq=" + packet.getSequenceNumber()
            );
        }
        inFlight.put(nextSeqNum, packet);
        nextSeqNum++;
    }

    /**
     * Applies a cumulative ACK up to ackNum.
     * Removes all packets with seq <= ackNum and advances base = ackNum + 1.
     * Returns true if the window advanced.
     */
    public boolean acknowledgeUpTo(int ackNum) {
        if (ackNum < base) {
            return false;
        }
        int clampedAck = Math.min(ackNum, nextSeqNum - 1);
        if (clampedAck < base) {
            return false;
        }

        Iterator<Map.Entry<Integer, Packet>> it = inFlight.entrySet().iterator();
        while (it.hasNext()) {
            if (it.next().getKey() <= clampedAck) {
                it.remove();
            } else {
                break;
            }
        }
        base = clampedAck + 1;
        return true;
    }

    public void updateReceiverWindow(int advertisedWindow) {
        if (advertisedWindow > 0) {
            this.effectiveWindowSize = Math.max(1, Math.min(maxWindowSize, advertisedWindow));
        }
    }

    public List<Packet> getUnacknowledgedPackets() {
        return List.copyOf(inFlight.values());
    }

    public int getBase() {
        return base;
    }

    public int getNextSeqNum() {
        return nextSeqNum;
    }

    public int getEffectiveWindowSize() {
        return effectiveWindowSize;
    }

    public int getInFlightCount() {
        return inFlight.size();
    }
}
