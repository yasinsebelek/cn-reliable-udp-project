package com.udpprojects.udpdefault.sender.exception;

public enum ErrorCode {

    INVALID_CONFIG("CONFIG_ERROR"),
    PAYLOAD_TOO_LARGE("PAYLOAD_TOO_LARGE"),
    FILE_NOT_FOUND("FILE_NOT_FOUND"),
    FILE_IO_ERROR("FILE_IO_ERROR"),
    NETWORK_ERROR("NETWORK_ERROR"),
    UNEXPECTED_ERROR("UNEXPECTED_ERROR");

    private final String code;

    ErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
