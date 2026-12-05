package com.udpprojects.slidingwindow.receiver.network;

import com.udpprojects.slidingwindow.receiver.config.UDPConfig;
import com.udpprojects.slidingwindow.receiver.exception.CorruptPacketException;
import com.udpprojects.slidingwindow.receiver.exception.ErrorCode;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;
import com.udpprojects.slidingwindow.receiver.protocol.Packet;
import com.udpprojects.slidingwindow.receiver.protocol.PacketCodec;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.SocketAddress;
import java.net.SocketException;
import java.net.SocketTimeoutException;

public class UDPSocketManager implements AutoCloseable {

    private final DatagramSocket socket;
    private final byte[] receiveBuffer;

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
        this.receiveBuffer = new byte[config.getBufferSize()];
    }

    public ReceivedDatagram receive(int timeoutMs) throws SocketTimeoutException, UDPException {
        DatagramPacket datagram = new DatagramPacket(receiveBuffer, receiveBuffer.length);
        try {
            socket.setSoTimeout(timeoutMs);
            socket.receive(datagram);
        } catch (SocketTimeoutException e) {
            throw e;
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to receive UDP packet: " + e.getMessage(), e);
        }

        SocketAddress senderAddress = datagram.getSocketAddress();
        try {
            Packet packet = PacketCodec.decode(datagram.getData(), datagram.getOffset(), datagram.getLength());
            return new ReceivedDatagram(packet, senderAddress);
        } catch (CorruptPacketException e) {
            throw e.withSenderAddress(senderAddress);
        }
    }

    public void send(Packet packet, SocketAddress destination) throws UDPException {
        byte[] encoded = PacketCodec.encode(packet);
        DatagramPacket datagram = new DatagramPacket(encoded, encoded.length, destination);
        try {
            socket.send(datagram);
        } catch (IOException e) {
            throw new UDPException(ErrorCode.NETWORK_ERROR, "Failed to send UDP packet: " + e.getMessage(), e);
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
