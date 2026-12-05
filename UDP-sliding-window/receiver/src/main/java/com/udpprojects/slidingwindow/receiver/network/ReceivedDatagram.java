package com.udpprojects.slidingwindow.receiver.network;

import com.udpprojects.slidingwindow.receiver.protocol.Packet;

import java.net.SocketAddress;

public record ReceivedDatagram(Packet packet, SocketAddress senderAddress) {
}
