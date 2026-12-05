# Reliable File Transfer over UDP (Java)

A modular Java/Maven project suite built for the **Computer Networks** course to study, implement, and compare plain UDP against application-layer reliable file transfer protocols (**Stop-and-Wait ARQ** and **Go-Back-N Sliding Window**), accompanied by a custom bidirectional **UDP Network Proxy** for controlled loss, delay, jitter, duplication, and 1-bit corruption experiments.

> Zero third-party runtime dependencies — implemented purely with the Java Standard Library (`DatagramSocket`, `DatagramPacket`, `ByteBuffer`, `CRC32`, `MessageDigest`).

---

## 1. Project Purpose & Overview

Ordinary UDP is connectionless and offers no delivery, ordering, or duplication guarantees. This repository isolates three progressive implementations plus a live network fault-injection proxy so each mechanism can be observed, captured in Wireshark, and measured under identical conditions (`0%`, `5%`, and `10%` artificial packet loss):

1. **`UDP-default` (Baseline — Plain UDP):** Unreliable text messaging and raw file chunk streaming with intentionally **no** ACKs, sequence numbers, timeouts, or retransmissions — demonstrating silent packet loss and lack of ordering guarantees.
2. **`UDP-stop-and-wait` (Stop-and-Wait ARQ, `W = 1`):** Reliable file transfer allowing at most one unacknowledged packet in flight, using a custom 24-byte binary header, `CRC32`, instant `NACK`, `DATA | FIN` piggybacking, two-tier retry/restart recovery, multi-session receiver multiplexing, and end-to-end `SHA-256` verification.
3. **`UDP-sliding-window` (Go-Back-N Sliding Window, `W > 1`):** Pipelined reliable file transfer built on the exact same 24-byte header, activating the 16-bit `WindowSize` field for TCP-style flow control (`effectiveWindow = min(senderWindow, receiverWindow)`), cumulative ACKs, single base timer, and Go-Back-N window retransmission.
4. **`UDP-network-proxy` (Bidirectional Network Simulator):** A lightweight two-socket UDP bridge (`5001 <-> 5000`) that injects live configurable `loss`, `delay`, `jitter`, `duplicate`, and 1-bit `corrupt` faults on both data and ACK directions without modifying sender or receiver code.

---

## 2. Protocol Comparison at a Glance

| Feature | `UDP-default` | `UDP-stop-and-wait` | `UDP-sliding-window` (Go-Back-N) |
| --- | --- | --- | --- |
| **Framing** | Text prefix (`FILE_START:`, `FILE_DATA:`, `FILE_END`) | 24-byte binary header + `<= 1024 B` payload (`1048 B`) | Same 24-byte binary header + `<= 1024 B` payload (`1048 B`) |
| **Window Size (`W`)** | None (unthrottled) | `1` | Configurable (default `8`, live `/window <N>`) + Flow Control |
| **ACK Strategy** | None | Per-packet `ACK(seq)` | **Cumulative `ACK(k)`** (`<= k` confirmed) |
| **Retransmission** | None | Single-packet timeout (`500 ms`) or instant `NACK` | Single `base` timer → resend `[base..last]` (**Go-Back-N**) |
| **Recovery Policy** | None | `5` retries/packet + `2` full restarts + `FIN\|ERR` Abort | `5` retries/base + `2` full restarts + `FIN\|ERR` Abort |
| **Packet Integrity** | OS UDP checksum only | Header + Payload **`CRC32`** + instant **`NACK`** | Header + Payload **`CRC32`** + instant **`NACK`** |
| **File Integrity** | None | Local **`SHA-256`** check after immediate `FIN\|ACK` | Local **`SHA-256`** check after immediate `FIN\|ACK` |
| **Concurrent Clients** | Single stream | Multi-session `Map<TransferId, TransferSession>` | Multi-session `Map<TransferId, TransferSession>` |
| **Error Handling** | Centralized `exception/` | Centralized `exception/` (`ErrorCode`, `UDPException`) | Centralized `exception/` (`ErrorCode`, `UDPException`) |

---

## 3. Custom 24-Byte Binary Header (Stop-and-Wait & Go-Back-N)

Both reliable protocols share a **24-byte, 64-bit aligned, Big-Endian** header (`24 + 1024 = 1048` bytes total datagram payload, divisible by 8 and well below the standard `1500`-byte Ethernet MTU):

```text
 0               1               2               3               4
+---------------+---------------+---------------+---------------+
|                    Transfer ID (4 B, int)                     |  0..3
+---------------+---------------+---------------+---------------+
|                  Sequence Number (4 B, int)                   |  4..7
+---------------+---------------+---------------+---------------+
|                    Ack Number (4 B, int)                      |  8..11
+---------------+---------------+---------------+---------------+
|  Flags (1 B)  |       Payload Length (2 B)    | WindowSize[hi]|  12..15
+---------------+---------------+---------------+---------------+
| WindowSize[lo]|             Reserved (3 B)                    |  16..19
+---------------+---------------+---------------+---------------+
|                      CRC32 (4 B, int)                         |  20..23
+---------------+---------------+---------------+---------------+
|                    Payload (0..1024 B)                        |  24..
+---------------------------------------------------------------+
```

### Bitmask `Flags` (TCP-style 0/1 bits)

| Combination | Hex | Direction | Meaning |
| --- | --- | --- | --- |
| `START` | `0x01` | S → R | Transfer initiation (`fileSize`, `totalDataPackets`, `32 B SHA-256`, `fileName`) |
| `START \| ACK` | `0x09` | R → S | Transfer accepted (carries receiver's advertised `WindowSize` in Go-Back-N) |
| `DATA` | `0x02` | S → R | Intermediate file segment (`1024 B`) |
| `DATA \| FIN` | `0x06` | S → R | Final file segment + end-of-transfer (**piggybacking** — saves 1 packet & 1 RTT) |
| `FIN` | `0x04` | S → R | End-of-transfer for empty (`0`-byte) files |
| `ACK` | `0x08` | R → S | Packet acknowledgment (cumulative in Go-Back-N) |
| `ACK \| ERR` | `0x18` | R → S | **`NACK`** — `CRC32` mismatch detected; triggers immediate retransmission |
| `FIN \| ACK` | `0x0C` | R → S | Final packet acknowledged immediately (network decoupled from disk `SHA-256`) |
| `FIN \| ERR` | `0x14` | S → R | **`Abort`** — sender canceled/interrupted transfer; receiver deletes `.part` immediately |

For full protocol details, see [`documentation/protocol-design.md`](documentation/protocol-design.md).

---

## 4. Repository & Package Structure

Each `sender`, `receiver`, and `proxy` directory is an **independent Maven project** with its own `pom.xml`, dedicated storage (`outbox/` or `inbox/`), and `logs/` directory:

```text
UDP-PROJECTS/
├── UDP-default/
│   ├── sender/                 # com.udpprojects.udpdefault.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.udpdefault.receiver (inbox/, logs/)
├── UDP-stop-and-wait/
│   ├── sender/                 # com.udpprojects.stopandwait.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.stopandwait.receiver (inbox/, logs/)
├── UDP-sliding-window/
│   ├── sender/                 # com.udpprojects.slidingwindow.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.slidingwindow.receiver (inbox/, logs/)
├── UDP-network-proxy/          # com.udpprojects.proxy                  (logs/ rotating 5 MB)
├── documentation/
│   ├── protocol-design.md      # 24-byte header spec & protocol rules
│   ├── test-plan.md            # Test scenarios & measurement tables
│   └── results/                # Wireshark captures (.pcapng), screenshots, logs
├── .idea/runConfigurations/    # Pre-configured IntelliJ one-click run configs
├── 1-UDP-PROJECTS-PLAN.md      # Staged development plan
├── 2-CN-PROJECTS.pdf           # Course project specification
└── README.md
```

### Standard Package Layout (Stop-and-Wait & Sliding Window)
- `config/` — `UDPConfig` (CLI parsing & parameter validation)
- `protocol/` — `PacketFlags`, `Packet`, `StartMetadata`, `PacketCodec`, `SlidingWindow` *(GBN sender)*
- `network/` — `UDPSocketManager`, `ReceivedDatagram` *(receivers)*
- `io/` — `HashUtil` (`SHA-256`), `FileAssembler` (`<file>.<transferId>.part` temp assembly)
- `core/` — `StopAndWaitSender` / `StopAndWaitReceiver`, `GoBackNSender` / `GoBackNReceiver`, `TransferSession`
- `exception/` — `ErrorCode`, `UDPException`, `CorruptPacketException`, `ExceptionHandler`
- `logging/` — `UDPLogger` (timestamped console + file logs)

---

## 5. Prerequisites & Setup

- **Java Development Kit (JDK):** Java **21** or newer (tested with JDK 21 & JDK 24/25)
- **Apache Maven:** `3.9+` *(or IntelliJ IDEA bundled Maven)*
- **IDE (recommended):** IntelliJ IDEA — opening the repository root automatically loads all 7 modules and 10 ready-to-run toolbar configurations
- **Optional:** Wireshark (for packet capture and header inspection)

### Verify Installation
```bash
java -version
mvn -version
```

---

## 6. How to Build & Run

### Option A — IntelliJ IDEA (One-Click Toolbar)
Open the root project folder in IntelliJ IDEA. The top toolbar includes pre-configured Run Configurations:

| Run Configuration | Target / Port | Description |
| --- | --- | --- |
| `00 - UDP Network Proxy` | Listen `5001` → `localhost:5000` | Fault-injection proxy |
| `01 - UDP Default - Receiver` | Listen `5000` | Plain UDP receiver |
| `01 - UDP Default - Sender` | `localhost:5000` | Plain UDP sender (direct) |
| `01 - UDP Default - Sender (via Proxy 5001)` | `localhost:5001` | Plain UDP sender via Proxy |
| `02 - Stop-and-Wait - Receiver` | Listen `5000` | Stop-and-Wait receiver |
| `02 - Stop-and-Wait - Sender` | `localhost:5000` | Stop-and-Wait sender (direct) |
| `02 - Stop-and-Wait - Sender (via Proxy 5001)` | `localhost:5001` | Stop-and-Wait sender via Proxy |
| `03 - Sliding Window - Receiver` | Listen `5000` | Go-Back-N receiver (`advertisedWindow=16`) |
| `03 - Sliding Window - Sender` | `localhost:5000` | Go-Back-N sender (`window=8`, direct) |
| `03 - Sliding Window - Sender (via Proxy 5001)` | `localhost:5001` | Go-Back-N sender via Proxy |

### Option B — Command Line (Maven)
Each module builds into an executable JAR independently:

```bash
# Example: build & run Stop-and-Wait Receiver (port 5000)
cd UDP-stop-and-wait/receiver
mvn package
java -jar target/udp-stop-and-wait-receiver-1.0.0-SNAPSHOT.jar 5000

# Example: build & run Stop-and-Wait Sender (host, port, timeoutMs)
cd UDP-stop-and-wait/sender
mvn package
java -jar target/udp-stop-and-wait-sender-1.0.0-SNAPSHOT.jar localhost 5000 500

# Example: build & run Go-Back-N Receiver (port, advertisedWindow)
cd UDP-sliding-window/receiver
mvn package
java -jar target/udp-sliding-window-receiver-1.0.0-SNAPSHOT.jar 5000 16

# Example: build & run Go-Back-N Sender (host, port, windowSize, timeoutMs)
cd UDP-sliding-window/sender
mvn package
java -jar target/udp-sliding-window-sender-1.0.0-SNAPSHOT.jar localhost 5000 8 500

# Example: build & run UDP Network Proxy (listenPort, targetHost, targetPort)
cd UDP-network-proxy
mvn package
java -jar target/udp-network-proxy-1.0.0-SNAPSHOT.jar 5001 localhost 5000
```

### Interactive Console Commands

- **Default Sender:** `<message>` (plain UTF-8 text), `/list`, `/file <filename>`, `/exit`
- **Stop-and-Wait Sender:** `/list`, `/file <filename>`, `/exit`
- **Go-Back-N Sender:** `/list`, `/window <1-65535>`, `/file <filename>`, `/exit`
- **UDP Network Proxy:**
  - `loss <0-100>` — drop percentage (e.g. `loss 5`, `loss 10`)
  - `delay <ms>` — fixed latency in ms (e.g. `delay 20`)
  - `jitter <ms>` — random extra delay in ms (simulates out-of-order delivery)
  - `dup <0-100>` — packet duplication percentage
  - `corrupt <0-100>` — 1-bit flip corruption percentage (tests `CRC32` + `NACK`)
  - `verbose on|off` — toggle per-packet logs (turn `off` for large files)
  - `rules` / `stats` / `reset` / `clear` / `exit`

> Place files to send in `<module>/sender/outbox/` (e.g. `UDP-stop-and-wait/sender/outbox/sample.pdf`). Received files are saved into `<module>/receiver/inbox/` only after verification completes.

---

## 7. Running Controlled Fault-Injection Tests

To test `10%` packet loss or `15%` 1-bit corruption on Stop-and-Wait or Go-Back-N:

1. Start **Receiver** (`port 5000`).
2. Start **`00 - UDP Network Proxy`** (`5001 → localhost:5000`) and configure live rules:
   ```text
   proxy> verbose off
   proxy> loss 10
   proxy> delay 20
   ```
   *(For 1-bit corruption testing, run `corrupt 15`.)*
3. Start **Sender (via Proxy 5001)** and send a file from `outbox/`:
   ```text
   gbn> /file sample.bin
   ```
4. Check Sender/Receiver logs for **transfer duration, effective throughput (`KB/s`), retransmissions, NACKs, duplicates, and `SHA-256 MATCH`**, and type `stats` in Proxy to inspect **observed packet loss (`%`)**.

---

## 8. Running Across Two Different Computers (LAN)

1. Find the Receiver computer's local IP address (e.g. `192.168.1.42`).
2. On the **Receiver** computer, allow UDP port `5000` through the firewall and start Receiver:
   ```bash
   java -jar target/udp-sliding-window-receiver-1.0.0-SNAPSHOT.jar 5000
   ```
3. On the **Sender** computer, pass the Receiver's IP address as the first argument:
   ```bash
   java -jar target/udp-sliding-window-sender-1.0.0-SNAPSHOT.jar 192.168.1.42 5000 8 500
   ```

---

## 9. Wireshark Packet Capture Guide

- **Same computer (`localhost`):** Select **`Loopback: lo0`** (macOS) or **`Npcap Loopback Adapter`** (Windows).
- **Two computers (LAN):** Select your active Wi-Fi (`en0`) or Ethernet interface.
- **Display Filters:**
  - Direct test: `udp.port == 5000`
  - Via Proxy (observe dropped/delayed packets live): `udp.port == 5001 || udp.port == 5000`

Save `.pcapng` evidence captures into [`documentation/results/`](documentation/results/).
