package com.udpprojects.udpdefault.receiver.network;

import com.udpprojects.udpdefault.receiver.config.UDPConfig;
import com.udpprojects.udpdefault.receiver.exception.ErrorCode;
import com.udpprojects.udpdefault.receiver.exception.UDPException;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;

public class UDPSocketManager implements AutoCloseable {

    private final DatagramSocket socket;

    public UDPSocketManager(UDPConfig config) throws UDPException {
        try {
            this.socket = new DatagramSocket(config.getReceiverPort());
        } catch (SocketException e) {
            throw new UDPException(
                    ErrorCode.NETWORK_ERROR,
                    "Failed to bind UDP receiver socket on port " + config.getReceiverPort() + ": " + e.getMessage(),
                    e
            );
        }
    }

    public void receive(DatagramPacket packet) throws UDPException {
        try {
            socket.receive(packet);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to receive UDP packet: " + e.getMessage(), e);
        }
    }

    public int getLocalPort() {
        return socket.getLocalPort();
    }

    public boolean isClosed() {
        return socket.isClosed();
    }

    @Override
    public void close() {
        if (!socket.isClosed()) {
            socket.close();
        }
    }
}
