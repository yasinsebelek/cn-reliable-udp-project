package com.udpprojects.slidingwindow.receiver.exception;

import java.net.SocketAddress;

public class CorruptPacketException extends UDPException {

    private final SocketAddress senderAddress;

    public CorruptPacketException(String message) {
        this(null, message, null);
    }

    public CorruptPacketException(String message, Throwable cause) {
        this(null, message, cause);
    }

    public CorruptPacketException(SocketAddress senderAddress, String message, Throwable cause) {
        super(ErrorCode.CORRUPT_PACKET, message, cause);
        this.senderAddress = senderAddress;
    }

    public SocketAddress getSenderAddress() {
        return senderAddress;
    }

    public CorruptPacketException withSenderAddress(SocketAddress address) {
        return new CorruptPacketException(address, getMessage(), this);
    }
}
