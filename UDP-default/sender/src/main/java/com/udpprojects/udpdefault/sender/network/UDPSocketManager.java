package com.udpprojects.udpdefault.sender.network;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

public class UDPSocketManager implements AutoCloseable {

    private static final int PREFERRED_SEND_BUFFER_BYTES = 1024 * 1024;
    private static final int MAX_ENOBUFS_RETRIES = 50;

    private final DatagramSocket socket;
    private final InetAddress receiverAddress;
    private final int receiverPort;

    public UDPSocketManager(UDPConfig config) throws UDPException {
        try {
            this.socket = new DatagramSocket();
            this.socket.setSendBufferSize(PREFERRED_SEND_BUFFER_BYTES);
            this.receiverAddress = InetAddress.getByName(config.getReceiverIp());
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to initialize sender socket: " + e.getMessage(), e);
        }
        this.receiverPort = config.getReceiverPort();
    }

    public void send(byte[] data) throws UDPException {
        DatagramPacket datagram = new DatagramPacket(data, data.length, receiverAddress, receiverPort);
        for (int attempt = 0; attempt < MAX_ENOBUFS_RETRIES; attempt++) {
            try {
                socket.send(datagram);
                return;
            } catch (IOException e) {
                if (e.getMessage() != null && e.getMessage().contains("No buffer space available")) {
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        throw new UDPException(ErrorCode.NETWORK_ERROR, "Interrupted while sending UDP packet.", ie);
                    }
                    continue;
                }
                throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: " + e.getMessage(), e);
            }
        }
        throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: OS send buffer stayed full.");
    }

    public int getLocalPort() {
        return socket.getLocalPort();
    }

    public String getReceiverHostAddress() {
        return receiverAddress.getHostAddress();
    }

    public int getReceiverPort() {
        return receiverPort;
    }

    @Override
    public void close() {
        if (!socket.isClosed()) {
            socket.close();
        }
    }
}
