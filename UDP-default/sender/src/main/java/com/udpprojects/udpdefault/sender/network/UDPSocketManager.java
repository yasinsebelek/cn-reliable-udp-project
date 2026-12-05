package com.udpprojects.udpdefault.sender.network;

import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketException;

public class UDPSocketManager implements AutoCloseable {

    private final DatagramSocket socket;

    public UDPSocketManager() throws UDPException {
        try {
            this.socket = new DatagramSocket();
        } catch (SocketException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to open UDP socket: " + e.getMessage(), e);
        }
    }

    public void send(DatagramPacket packet) throws UDPException {
        try {
            socket.send(packet);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: " + e.getMessage(), e);
        }
    }

    public int getLocalPort() {
        return socket.getLocalPort();
    }

    @Override
    public void close() {
        if (!socket.isClosed()) {
            socket.close();
        }
    }
}
