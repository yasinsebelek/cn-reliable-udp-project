package com.udpprojects.stopandwait.receiver.protocol;

import com.udpprojects.stopandwait.receiver.exception.CorruptPacketException;
import com.udpprojects.stopandwait.receiver.exception.ErrorCode;
import com.udpprojects.stopandwait.receiver.exception.UDPException;

import java.nio.ByteBuffer;
import java.util.zip.CRC32;

public final class PacketCodec {

    public static final int HEADER_SIZE = 24;
    private static final int RESERVED_SIZE = 5;
    private static final int CRC_OFFSET = 20;
    private static final int MAX_PAYLOAD_LENGTH = 65535;

    private PacketCodec() {
    }

    public static byte[] encode(Packet packet) throws UDPException {
        byte[] payload = packet.getPayload();
        if (payload.length > MAX_PAYLOAD_LENGTH) {
            throw new UDPException(ErrorCode.INVALID_PACKET, "Payload too large: " + payload.length);
        }

        ByteBuffer buffer = ByteBuffer.allocate(HEADER_SIZE + payload.length);
        buffer.putInt(packet.getTransferId());
        buffer.putInt(packet.getSequenceNumber());
        buffer.putInt(packet.getAckNumber());
        buffer.put(packet.getFlags());
        buffer.putShort((short) payload.length);
        for (int i = 0; i < RESERVED_SIZE; i++) {
            buffer.put((byte) 0);
        }
        buffer.putInt(0); // CRC32 placeholder at offset 20..23
        buffer.put(payload);

        byte[] raw = buffer.array();
        int crc = computeCrc32(raw, 0, payload.length);
        buffer.putInt(CRC_OFFSET, crc);
        return raw;
    }

    public static Packet decode(byte[] data, int offset, int length) throws UDPException {
        if (length < HEADER_SIZE) {
            throw new CorruptPacketException(
                    "Packet too short (" + length + " bytes); expected at least " + HEADER_SIZE
            );
        }

        ByteBuffer buffer = ByteBuffer.wrap(data, offset, length);
        int transferId = buffer.getInt();
        int sequenceNumber = buffer.getInt();
        int ackNumber = buffer.getInt();
        byte flags = buffer.get();
        int payloadLength = Short.toUnsignedInt(buffer.getShort());
        buffer.position(buffer.position() + RESERVED_SIZE);
        int expectedCrc = buffer.getInt();

        if (payloadLength != buffer.remaining()) {
            throw new CorruptPacketException(
                    "Invalid payload length: header=" + payloadLength + ", actual=" + buffer.remaining()
            );
        }

        int actualCrc = computeCrc32(data, offset, payloadLength);
        if (actualCrc != expectedCrc) {
            throw new CorruptPacketException(String.format(
                    "CRC32 mismatch: expected=0x%08X, actual=0x%08X",
                    expectedCrc,
                    actualCrc
            ));
        }

        byte[] payload = new byte[payloadLength];
        buffer.get(payload);
        try {
            return new Packet(transferId, sequenceNumber, ackNumber, flags, payload);
        } catch (IllegalArgumentException e) {
            throw new CorruptPacketException(e.getMessage(), e);
        }
    }

    private static int computeCrc32(byte[] data, int offset, int payloadLength) {
        CRC32 crc32 = new CRC32();
        crc32.update(data, offset, CRC_OFFSET);
        if (payloadLength > 0) {
            crc32.update(data, offset + HEADER_SIZE, payloadLength);
        }
        return (int) crc32.getValue();
    }
}
