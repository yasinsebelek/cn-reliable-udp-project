package com.udpprojects.slidingwindow.sender.network;

import com.udpprojects.slidingwindow.sender.config.UDPConfig;
import com.udpprojects.slidingwindow.sender.exception.ErrorCode;
import com.udpprojects.slidingwindow.sender.exception.UDPException;
import com.udpprojects.slidingwindow.sender.protocol.Packet;
import com.udpprojects.slidingwindow.sender.protocol.PacketCodec;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;

public class UDPSocketManager implements AutoCloseable {

    private final DatagramSocket socket;
    private final InetAddress receiverAddress;
    private final int receiverPort;
    private final byte[] receiveBuffer;

    public UDPSocketManager(UDPConfig config) throws UDPException {
        try {
            this.socket = new DatagramSocket();
            this.receiverAddress = InetAddress.getByName(config.getReceiverIp());
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to initialize sender socket: " + e.getMessage(), e);
        }
        this.receiverPort = config.getReceiverPort();
        int bufferSize = Math.max(PacketCodec.HEADER_SIZE + config.getChunkSize(), 2048);
        this.receiveBuffer = new byte[bufferSize];
    }

    public void send(Packet packet) throws UDPException {
        byte[] encoded = PacketCodec.encode(packet);
        DatagramPacket datagram = new DatagramPacket(
                encoded,
                encoded.length,
                receiverAddress,
                receiverPort
        );
        try {
            socket.send(datagram);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: " + e.getMessage(), e);
        }
    }

    public Packet receive(int timeoutMs) throws SocketTimeoutException, UDPException {
        if (timeoutMs <= 0) {
            throw new UDPException(ErrorCode.INVALID_CONFIG, "Timeout must be positive: " + timeoutMs);
        }
        DatagramPacket datagram = new DatagramPacket(receiveBuffer, receiveBuffer.length);
        try {
            socket.setSoTimeout(timeoutMs);
            socket.receive(datagram);
        } catch (SocketTimeoutException e) {
            throw e;
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to receive UDP packet: " + e.getMessage(), e);
        }

        return PacketCodec.decode(datagram.getData(), datagram.getOffset(), datagram.getLength());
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
