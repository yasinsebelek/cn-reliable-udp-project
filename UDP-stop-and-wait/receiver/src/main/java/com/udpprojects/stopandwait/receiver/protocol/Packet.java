package com.udpprojects.stopandwait.receiver.protocol;

public final class Packet {

    private static final byte[] EMPTY_PAYLOAD = new byte[0];

    private final int transferId;
    private final int sequenceNumber;
    private final int ackNumber;
    private final byte flags;
    private final byte[] payload;

    public Packet(int transferId, int sequenceNumber, int ackNumber, byte flags, byte[] payload) {
        if (!PacketFlags.isValid(flags)) {
            throw new IllegalArgumentException(
                    String.format("Invalid packet flags: 0x%02X", Byte.toUnsignedInt(flags))
            );
        }
        this.transferId = transferId;
        this.sequenceNumber = sequenceNumber;
        this.ackNumber = ackNumber;
        this.flags = flags;
        this.payload = payload != null ? payload : EMPTY_PAYLOAD;
    }

    public static Packet startAck(int transferId) {
        return new Packet(transferId, 0, 0, (byte) (PacketFlags.START | PacketFlags.ACK), EMPTY_PAYLOAD);
    }

    public static Packet ack(int transferId, int ackNumber) {
        return new Packet(transferId, 0, ackNumber, PacketFlags.ACK, EMPTY_PAYLOAD);
    }

    public static Packet nack(int transferId, int expectedSequenceNumber) {
        return new Packet(
                transferId,
                0,
                expectedSequenceNumber,
                (byte) (PacketFlags.ACK | PacketFlags.ERR),
                EMPTY_PAYLOAD
        );
    }

    public static Packet finAck(int transferId, int ackNumber) {
        return new Packet(
                transferId,
                0,
                ackNumber,
                (byte) (PacketFlags.FIN | PacketFlags.ACK),
                EMPTY_PAYLOAD
        );
    }

    public int getTransferId() {
        return transferId;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public int getAckNumber() {
        return ackNumber;
    }

    public byte getFlags() {
        return flags;
    }

    public boolean hasFlag(byte flag) {
        return PacketFlags.has(flags, flag);
    }

    public byte[] getPayload() {
        return payload;
    }
}
