package com.udpprojects.stopandwait.sender.protocol;

import jdk.jfr.DataAmount;

public final class Packet {

    private static final byte[] EMPTY_PAYLOAD = new byte[0];

    private final int transferId;
    private final int sequenceNumber;
    private final int ackNumber;
    private final byte flags;
    private final byte[] payload;

    public Packet(int transferId,
                  int sequenceNumber,
                  int ackNumber,
                  byte flags,
                  byte[] payload) {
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

    public static Packet start(int transferId, byte[] metadataPayload) {
        return new Packet(transferId, 0, 0, PacketFlags.START, metadataPayload);
    }

    public static Packet data(int transferId, int sequenceNumber, byte[] chunk) {
        return new Packet(transferId, sequenceNumber, 0, PacketFlags.DATA, chunk);
    }

    public static Packet dataFin(int transferId, int sequenceNumber, byte[] chunk) {
        return new Packet(
                transferId,
                sequenceNumber,
                0,
                (byte) (PacketFlags.DATA | PacketFlags.FIN),
                chunk
        );
    }

    public static Packet fin(int transferId, int sequenceNumber) {
        return new Packet(transferId, sequenceNumber, 0, PacketFlags.FIN, EMPTY_PAYLOAD);
    }

    public static Packet abort(int transferId, int sequenceNumber) {
        return new Packet(
                transferId,
                sequenceNumber,
                0,
                (byte) (PacketFlags.FIN | PacketFlags.ERR),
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
