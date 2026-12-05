package com.udpprojects.slidingwindow.receiver.exception;

import com.udpprojects.slidingwindow.receiver.logging.UDPLogger;

public final class ExceptionHandler {

    private ExceptionHandler() {
    }

    public static void handle(Throwable throwable, UDPLogger logger) {
        String message = format(throwable);
        if (logger != null) {
            logger.error(message);
        } else {
            System.err.println(message);
        }
    }

    public static void handleStartup(Throwable throwable, String usageHint) {
        System.err.println(format(throwable));
        if (usageHint != null && !usageHint.isBlank()) {
            System.err.println(usageHint);
        }
    }

    private static String format(Throwable throwable) {
        if (throwable instanceof UDPException udpException) {
            return udpException.formatMessage();
        }
        return "[" + ErrorCode.UNEXPECTED_ERROR.getCode() + "] " + throwable.getMessage();
    }
}
