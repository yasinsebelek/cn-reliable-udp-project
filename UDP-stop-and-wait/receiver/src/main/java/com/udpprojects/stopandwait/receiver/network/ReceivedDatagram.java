package com.udpprojects.stopandwait.receiver.network;

import com.udpprojects.stopandwait.receiver.protocol.Packet;

import java.net.SocketAddress;

public record ReceivedDatagram(Packet packet, SocketAddress senderAddress) {
}
