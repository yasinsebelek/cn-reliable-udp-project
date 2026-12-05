package com.udpprojects.slidingwindow.receiver.protocol;

/**
 * 1-byte bitmask flags (TCP-style 0/1 bits):
 * Bit 0 (0x01) : START
 * Bit 1 (0x02) : DATA
 * Bit 2 (0x04) : FIN
 * Bit 3 (0x08) : ACK
 * Bit 4 (0x10) : ERR  (ACK|ERR = NACK, FIN|ERR = Abort)
 * Bit 5..7     : reserved (0)
 */
public final class PacketFlags {

    public static final byte START = 1 << 0; // 0x01
    public static final byte DATA  = 1 << 1; // 0x02
    public static final byte FIN   = 1 << 2; // 0x04
    public static final byte ACK   = 1 << 3; // 0x08
    public static final byte ERR   = 1 << 4; // 0x10

    private static final int VALID_MASK = START | DATA | FIN | ACK | ERR;

    private PacketFlags() {
    }

    public static boolean has(byte flags, byte flag) {
        return (flags & flag) != 0;
    }

    public static boolean isValid(byte flags) {
        int unsigned = Byte.toUnsignedInt(flags);
        return unsigned != 0 && (unsigned & ~VALID_MASK) == 0;
    }

    public static String describe(byte flags) {
        StringBuilder sb = new StringBuilder();
        appendIfSet(sb, flags, START, "START");
        appendIfSet(sb, flags, DATA, "DATA");
        appendIfSet(sb, flags, FIN, "FIN");
        appendIfSet(sb, flags, ACK, "ACK");
        appendIfSet(sb, flags, ERR, "ERR");
        return sb.isEmpty() ? "NONE" : sb.toString();
    }

    private static void appendIfSet(StringBuilder sb, byte flags, byte flag, String name) {
        if (has(flags, flag)) {
            if (!sb.isEmpty()) {
                sb.append('|');
            }
            sb.append(name);
        }
    }
}
