package com.udpprojects.slidingwindow.sender.protocol;

public final class Packet {

    private static final byte[] EMPTY_PAYLOAD = new byte[0];

    private final int transferId;
    private final int sequenceNumber;
    private final int ackNumber;
    private final byte flags;
    private final int windowSize;
    private final byte[] payload;

    public Packet(int transferId, int sequenceNumber, int ackNumber, byte flags, int windowSize, byte[] payload) {
        if (!PacketFlags.isValid(flags)) {
            throw new IllegalArgumentException(
                    String.format("Invalid packet flags: 0x%02X", Byte.toUnsignedInt(flags))
            );
        }
        if (windowSize < 0 || windowSize > 65535) {
            throw new IllegalArgumentException("Window size must be between 0 and 65535: " + windowSize);
        }
        this.transferId = transferId;
        this.sequenceNumber = sequenceNumber;
        this.ackNumber = ackNumber;
        this.flags = flags;
        this.windowSize = windowSize;
        this.payload = payload != null ? payload : EMPTY_PAYLOAD;
    }

    public static Packet start(int transferId, int windowSize, byte[] metadataPayload) {
        return new Packet(transferId, 0, 0, PacketFlags.START, windowSize, metadataPayload);
    }

    public static Packet data(int transferId, int sequenceNumber, int windowSize, byte[] chunk) {
        return new Packet(transferId, sequenceNumber, 0, PacketFlags.DATA, windowSize, chunk);
    }

    public static Packet dataFin(int transferId, int sequenceNumber, int windowSize, byte[] chunk) {
        return new Packet(
                transferId,
                sequenceNumber,
                0,
                (byte) (PacketFlags.DATA | PacketFlags.FIN),
                windowSize,
                chunk
        );
    }

    public static Packet fin(int transferId, int sequenceNumber, int windowSize) {
        return new Packet(transferId, sequenceNumber, 0, PacketFlags.FIN, windowSize, EMPTY_PAYLOAD);
    }

    public static Packet abort(int transferId, int sequenceNumber) {
        return new Packet(
                transferId,
                sequenceNumber,
                0,
                (byte) (PacketFlags.FIN | PacketFlags.ERR),
                0,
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

    public int getWindowSize() {
        return windowSize;
    }

    public boolean hasFlag(byte flag) {
        return PacketFlags.has(flags, flag);
    }

    public byte[] getPayload() {
        return payload;
    }
}
