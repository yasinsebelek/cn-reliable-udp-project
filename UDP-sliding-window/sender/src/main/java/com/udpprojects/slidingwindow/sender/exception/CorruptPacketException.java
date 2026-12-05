package com.udpprojects.slidingwindow.sender.exception;

public class CorruptPacketException extends UDPException {

    public CorruptPacketException(String message) {
        super(ErrorCode.CORRUPT_PACKET, message);
    }

    public CorruptPacketException(String message, Throwable cause) {
        super(ErrorCode.CORRUPT_PACKET, message, cause);
    }
}
