package com.udpprojects.udpdefault.receiver.exception;

public enum ErrorCode {

    INVALID_CONFIG("CONFIG_ERROR"),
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
