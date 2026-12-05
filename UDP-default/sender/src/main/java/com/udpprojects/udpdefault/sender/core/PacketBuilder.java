package com.udpprojects.udpdefault.sender.core;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

public class PacketBuilder {

    public static final byte[] FILE_START_PREFIX = "FILE_START:".getBytes(StandardCharsets.UTF_8);
    public static final byte[] FILE_DATA_PREFIX = "FILE_DATA:".getBytes(StandardCharsets.UTF_8);
    public static final byte[] FILE_END_PAYLOAD = "FILE_END".getBytes(StandardCharsets.UTF_8);

    private final UDPConfig config;
    private final InetAddress receiverAddress;

    public PacketBuilder(UDPConfig config) throws UDPException {
        this.config = config;
        try {
            this.receiverAddress = InetAddress.getByName(config.getReceiverIp());
        } catch (UnknownHostException e) {
            throw new UDPException(
                    ErrorCode.NETWORK_ERROR,
                    "Unknown receiver host: " + config.getReceiverIp(),
                    e
            );
        }
    }

    public DatagramPacket buildMessagePacket(String message) throws UDPException {
        byte[] data = message.getBytes(StandardCharsets.UTF_8);
        return buildPacket(data, data.length);
    }

    public DatagramPacket buildFileStartPacket(String fileName) throws UDPException {
        byte[] nameBytes = fileName.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[FILE_START_PREFIX.length + nameBytes.length];
        System.arraycopy(FILE_START_PREFIX, 0, payload, 0, FILE_START_PREFIX.length);
        System.arraycopy(nameBytes, 0, payload, FILE_START_PREFIX.length, nameBytes.length);
        return buildPacket(payload, payload.length);
    }

    public DatagramPacket buildFileDataPacket(byte[] chunk, int chunkLength) throws UDPException {
        if (chunkLength < 0 || chunkLength > chunk.length) {
            throw new UDPException(ErrorCode.PAYLOAD_TOO_LARGE, "Invalid chunk length: " + chunkLength);
        }
        byte[] payload = new byte[FILE_DATA_PREFIX.length + chunkLength];
        System.arraycopy(FILE_DATA_PREFIX, 0, payload, 0, FILE_DATA_PREFIX.length);
        System.arraycopy(chunk, 0, payload, FILE_DATA_PREFIX.length, chunkLength);
        return buildPacket(payload, payload.length);
    }

    public DatagramPacket buildFileEndPacket() throws UDPException {
        return buildPacket(FILE_END_PAYLOAD, FILE_END_PAYLOAD.length);
    }

    public int getMaxFileChunkSize() throws UDPException {
        int maxChunk = config.getBufferSize() - FILE_DATA_PREFIX.length;
        if (maxChunk <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Buffer size is too small for file data header.");
        }
        return maxChunk;
    }

    private DatagramPacket buildPacket(byte[] data, int length) throws UDPException {
        if (length > config.getBufferSize()) {
            throw new UDPException(
                    ErrorCode.PAYLOAD_TOO_LARGE,
                    "Payload size (" + length + " bytes) exceeds BUFFER_SIZE (" + config.getBufferSize() + " bytes)."
            );
        }
        return new DatagramPacket(data, length, receiverAddress, config.getReceiverPort());
    }
}
