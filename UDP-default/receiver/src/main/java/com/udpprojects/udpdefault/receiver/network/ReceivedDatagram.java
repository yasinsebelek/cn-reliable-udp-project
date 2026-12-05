package com.udpprojects.udpdefault.receiver.network;

import com.udpprojects.udpdefault.receiver.protocol.Packet;

import java.net.SocketAddress;

public record ReceivedDatagram(Packet packet, SocketAddress senderAddress) {
}
