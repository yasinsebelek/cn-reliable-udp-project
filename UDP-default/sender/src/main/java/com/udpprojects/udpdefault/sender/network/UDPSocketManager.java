package com.udpprojects.udpdefault.sender.network;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.exception.ErrorCode;
import com.udpprojects.udpdefault.sender.exception.UDPException;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;

public class UDPSocketManager implements AutoCloseable {

    private final DatagramSocket socket;
    private final InetAddress receiverAddress;
    private final int receiverPort;

    public UDPSocketManager(UDPConfig config) throws UDPException {
        try {
            this.socket = new DatagramSocket();
            this.receiverAddress = InetAddress.getByName(config.getReceiverIp());
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to initialize sender socket: " + e.getMessage(), e);
        }
        this.receiverPort = config.getReceiverPort();
    }

    public void send(byte[] data) throws UDPException {
        DatagramPacket datagram = new DatagramPacket(data, data.length, receiverAddress, receiverPort);
        try {
            socket.send(datagram);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: " + e.getMessage(), e);
        }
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
