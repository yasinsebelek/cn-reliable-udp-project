# Protocol Design — Reliable File Transfer over UDP

This document specifies the binary packet format and protocol rules for **Stop-and-Wait** and **Sliding Window (Go-Back-N)**. Both use a **24-byte (64-bit aligned) header** so they can be compared under identical framing overhead, while keeping `WindowSize` exclusively in Sliding Window.

## 1. Binary Packet Format (24-Byte 64-Bit Aligned Header, Big-Endian)

Every UDP datagram carries a fixed **24-byte header** followed by a variable-length payload. With the default `1024`-byte data chunk, a full `DATA` datagram payload is **`24 + 1024 = 1048` bytes** (divisible by 8, well below the `1500`-byte Ethernet MTU).

- **Stop-and-Wait (`UDP-stop-and-wait`):** No window field — bytes `15..19` are `5 B Reserved` (zeros).
- **Sliding Window / Go-Back-N (`UDP-sliding-window`):** Uses bytes `15..16` for 16-bit `WindowSize` (flow control) and bytes `17..19` as `3 B Reserved` (zeros).

```text
Stop-and-Wait (24 B — No Window Field)          Sliding Window / Go-Back-N (24 B — With WindowSize)
 0       1       2       3       4               0       1       2       3       4
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|      Transfer ID (4 B)        |  0..3         |      Transfer ID (4 B)        |  0..3
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|    Sequence Number (4 B)      |  4..7         |    Sequence Number (4 B)      |  4..7
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|       Ack Number (4 B)        |  8..11        |       Ack Number (4 B)        |  8..11
+-------+-------+-------+-------+               +-------+-------+-------+-------+
| Flags |  PayloadLen   |Res[0] |  12..15       | Flags |  PayloadLen   |Win[hi]|  12..15
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|        Reserved[1..4] (4 B)   |  16..19       |Win[lo]|     Reserved (3 B)    |  16..19
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|         CRC32 (4 B)           |  20..23       |         CRC32 (4 B)           |  20..23
+-------+-------+-------+-------+               +-------+-------+-------+-------+
|      Payload (0..1024 B)      |  24..         |      Payload (0..1024 B)      |  24..
+-------------------------------+               +-------------------------------+
```

| Offset | Field | Size | Description |
| --- | --- | --- | --- |
| `0..3` | `TransferId` | 4 bytes (`int`) | Random ID unique per transfer; filters delayed packets from previous transfers |
| `4..7` | `SeqNum` | 4 bytes (`int`) | Sender sequence number (`START = 0`, `DATA = 1..N`, `FIN = N+1` / `1` for empty file) |
| `8..11` | `AckNum` | 4 bytes (`int`) | Receiver acknowledged sequence number |
| `12` | `Flags` | 1 byte (bitmask) | TCP-style 0/1 bit flags (`START`, `DATA`, `FIN`, `ACK`, `ERR`) |
| `13..14` | `PayloadLen` | 2 bytes (unsigned `short`) | Exact byte length of `Payload` (`0..65535`) |
| `15..19` *(Stop-and-Wait)* | `Reserved` | 5 bytes | Zero-filled alignment bytes (Stop-and-Wait has **no** window field) |
| `15..16` *(Go-Back-N)* | `WindowSize` | 2 bytes (unsigned `short`) | Sender/Receiver advertised flow-control window size (**Sliding Window only**) |
| `17..19` *(Go-Back-N)* | `Reserved` | 3 bytes | Zero-filled alignment bytes (`HEADER_SIZE = 24`, `24 + 1024 = 1048`) |
| `20..23` | `CRC32` | 4 bytes (`int`) | Integrity checksum computed over header bytes `[0..19]` + `Payload` |
| `24..` | `Payload` | `PayloadLen` bytes | Type-dependent data |

### Bitmask Flags (`Flags` Byte)

| Bit | Hex | Name | Meaning |
| --- | --- | --- | --- |
| `0` | `0x01` | `START` | Transfer initiation (carries `StartMetadata` payload) |
| `1` | `0x02` | `DATA` | File data segment |
| `2` | `0x04` | `FIN` | End-of-transfer signal |
| `3` | `0x08` | `ACK` | Receiver acknowledgment |
| `4` | `0x10` | `ERR` | Error/control flag (`ACK \| ERR` = `NACK` on `CRC32` mismatch; `FIN \| ERR` = `Abort`) |
| `5..7` | — | Reserved | Always `0` |

### Packet Exchange Table (`DATA | FIN` Piggybacking)

| Step | Direction | `Flags` | `SeqNum` | `AckNum` | `Payload` |
| --- | --- | --- | --- | --- | --- |
| Start | S → R | `START` (`0x01`) | `0` | `0` | `fileSize(8B) + totalPackets(4B) + sha256(32B) + nameLen(2B) + fileName` |
| Start ACK | R → S | `START \| ACK` (`0x09`) | `0` | `0` | Empty |
| Intermediate Data | S → R | `DATA` (`0x02`) | `1..N-1` | `0` | Raw file chunk (`1024` B) |
| Data ACK | R → S | `ACK` (`0x08`) | `0` | `1..N-1` | Empty |
| Corrupt NACK | R → S | `ACK \| ERR` (`0x18`) | `0` | `expectedSeq` | Empty (triggers immediate retransmission) |
| Final Data + Finish | S → R | `DATA \| FIN` (`0x06`) | `N` | `0` | Final file chunk (`<= 1024` B) |
| Empty File Finish | S → R | `FIN` (`0x04`) | `1` | `0` | Empty (`0`-byte file completion without `DATA` flag) |
| Transfer Abort | S → R | `FIN \| ERR` (`0x14`) | `lastSeq` | `0` | Empty (sender cancels transfer; receiver deletes `.part` immediately) |
| Finish ACK | R → S | `FIN \| ACK` (`0x0C`) | `0` | `N` (or `1`) | Empty (sent immediately once final packet passes `CRC32` + sequence checks) |

> Piggybacking `FIN` onto the last `DATA` packet (`DATA | FIN`) saves one extra packet and one full RTT per transfer.

## 2. Two-Layer Integrity Protection

1. **Per-Datagram Integrity (`CRC32` + Instant `NACK`):** Every packet's header (`[0..19]`) and payload are verified with `CRC32` on arrival. When a transfer is active and a corrupted packet arrives, Receiver discards it and immediately replies with `NACK` (`ACK | ERR`, `ackNum = expectedSeq`) so Sender retransmits without waiting for the full timeout.
2. **End-to-End File Integrity (`SHA-256`, decoupled from network ACK):** Sender sends the 32-byte SHA-256 digest in `START`. Once the final `DATA | FIN` (or `FIN`) segment passes `CRC32` and sequence validation, Receiver immediately replies with `FIN | ACK` so the network protocol never blocks on local disk I/O. Receiver then closes `.part`, computes `SHA-256`, promotes the file to its final name on match, or deletes it and logs `MISMATCH`.

## 3. Stop-and-Wait Protocol Rules

- **Window size:** `1` (at most one unacknowledged packet in flight).
- **Sender:**
  - Sends `START (0)` → `DATA (1..N-1)` → `DATA | FIN (N)`, waiting for matching `ACK` within `SO_TIMEOUT` (`500 ms`).
  - Retransmits immediately on `NACK` (`ACK | ERR`) or after `SO_TIMEOUT`, up to `maxRetries = 5` per packet.
  - If a packet still fails after `5` retries, sends `FIN | ERR` abort and restarts the entire transfer from `START` with a fresh `transferId` up to `maxRestarts = 2` times before reporting failure and staying open for new commands.
- **Receiver:**
  - Supports **multiple concurrent transfers** via `Map<Integer, TransferSession>` keyed by `TransferId` (multiplexing transfers from multiple senders or ports simultaneously without interference).
  - Writes each session to its own temporary `inbox/<filename>.<transferId>.part` and tracks per-session `expectedSeq`:
    - `seq == expectedSeq`: write chunk, `expectedSeq++`, send `ACK(seq)` (or on final packet, immediately send `FIN | ACK` and then verify `SHA-256` locally).
    - `seq < expectedSeq` (duplicate): do not write again, re-send `ACK(seq)`.
    - `seq > expectedSeq` (out-of-order): do not write, re-send last confirmed `ACK`.
  - Applies a per-session idle timeout (`10 s`): if one sender disconnects mid-transfer, only that session's `.part` is deleted while other active transfers continue uninterrupted.
  - Caches recently completed transfers (`TransferId`) so retransmitted `DATA | FIN` packets still receive `FIN | ACK`.

## 4. Sliding Window (Go-Back-N) Protocol Rules

- **Header compatibility:** Uses the exact same **24-byte header** (`24 + 1024 = 1048 B`), utilizing bytes `15..16` for `WindowSize` (16-bit TCP-style flow control).
- **Flow control:** Sender configures `windowSize` (default `8`, changeable live via `/window <N>`); Receiver advertises `advertisedWindow` (default `16`) in `START | ACK` and `ACK` headers. Sender caps in-flight packets to `effectiveWindow = min(senderWindow, receiverWindow)`.
- **Sender (`GoBackNSender` + `SlidingWindow`):**
  - Pipelines up to `effectiveWindow` packets `[base .. nextSeqNum - 1]` simultaneously without waiting for individual ACKs.
  - Runs a single timer for the oldest unacknowledged packet (`base`).
  - Slides `base` forward on **cumulative ACKs** (`ackNum >= base`) and restarts the timer for the new `base`.
  - On `base` timeout or `NACK (ACK | ERR)` for `base`, retransmits the entire unacknowledged window `[base .. nextSeqNum - 1]` (**Go-Back-N**), up to `maxRetries = 5` consecutive retries at the same `base` and `maxRestarts = 2` full restarts.
- **Receiver (`GoBackNReceiver`):**
  - Supports multiple concurrent transfers via `Map<Integer, TransferSession>`.
  - Accepts only in-order packets (`seq == expectedSeq`).
  - Discards duplicate (`seq < expectedSeq`) and out-of-order (`seq > expectedSeq`) packets and sends a **cumulative ACK** for `expectedSeq - 1`.
  - Sends immediate `FIN | ACK` on final packet and verifies end-to-end `SHA-256` locally.
