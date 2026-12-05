package com.udpprojects.slidingwindow.receiver.exception;

import java.util.Objects;

public class UDPException extends Exception {

    private final ErrorCode errorCode;

    public UDPException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode cannot be null");
    }

    public UDPException(ErrorCode errorCode, String message, Throwable cause) {
        super(message, cause);
        this.errorCode = Objects.requireNonNull(errorCode, "errorCode cannot be null");
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public String formatMessage() {
        return "[" + errorCode.getCode() + "] " + getMessage();
    }
}
