package com.udpprojects.slidingwindow.receiver.exception;

public enum ErrorCode {

    INVALID_CONFIG("CONFIG_ERROR"),
    FILE_IO_ERROR("FILE_IO_ERROR"),
    NETWORK_ERROR("NETWORK_ERROR"),
    INVALID_PACKET("INVALID_PACKET"),
    CORRUPT_PACKET("CORRUPT_PACKET"),
    HASH_MISMATCH("HASH_MISMATCH"),
    UNEXPECTED_ERROR("UNEXPECTED_ERROR");

    private final String code;

    ErrorCode(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
