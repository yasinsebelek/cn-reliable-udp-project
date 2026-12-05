<div align="center">

# Reliable File Transfer over UDP

**Plain UDP · Stop-and-Wait ARQ · Go-Back-N Sliding Window · Bidirectional UDP Fault Proxy**

![Java](https://img.shields.io/badge/Java-21%2B-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white)
![Maven](https://img.shields.io/badge/Maven-3.9%2B-C71A36?style=for-the-badge&logo=apachemaven&logoColor=white)
![Dependencies](https://img.shields.io/badge/Runtime_Dependencies-Zero_(Pure_Stdlib)-2EA043?style=for-the-badge)
![Protocol](https://img.shields.io/badge/Header-24B_Binary_%7C_CRC32_%7C_SHA--256-0969DA?style=for-the-badge)
![Wireshark](https://img.shields.io/badge/Packet_Analysis-Wireshark-1679A7?style=for-the-badge&logo=wireshark&logoColor=white)

*A modular Java suite implementing and comparing unreliable UDP against custom application-layer reliable transport protocols — complete with a live packet-loss, delay, jitter, duplication, and 1-bit corruption simulator.*

</div>

---

## Table of Contents

- [Project Purpose](#project-purpose)
- [System Architecture](#system-architecture)
- [Tech Stack & APIs Used](#tech-stack--apis-used)
- [Protocol Comparison](#protocol-comparison)
- [Custom 24-Byte Binary Header](#custom-24-byte-binary-header)
- [How the Protocols Work (Visual Flow)](#how-the-protocols-work-visual-flow)
- [Repository Structure](#repository-structure)
- [Setup & Running](#setup--running)
- [Fault-Injection Testing (UDP Proxy)](#fault-injection-testing-udp-proxy)
- [Testing Across Two Computers (LAN)](#testing-across-two-computers-lan)
- [Wireshark Capture Guide](#wireshark-capture-guide)

---

## Project Purpose

Standard UDP is connectionless and provides no guarantees for delivery, ordering, duplicate suppression, or congestion/flow control. This project builds **three isolated transport implementations** plus a **bidirectional network fault proxy** so each reliability mechanism can be studied, verified in Wireshark, and benchmarked under identical controlled conditions (`0%`, `5%`, and `10%` packet loss):

- **`UDP-default`** — Unreliable file-transfer baseline (raw `1024 B` file streaming, intentionally without ACKs, sequence numbers, CRC32, or retries) to demonstrate silent packet loss and corruption.
- **`UDP-stop-and-wait`** — Reliable file transfer (`W = 1`) featuring a 24-byte binary header (without a window field), `CRC32` + instant `NACK`, `DATA | FIN` piggybacking, two-tier retry/restart recovery, `FIN | ERR` abort, multi-session receiver multiplexing, and local `SHA-256` verification.
- **`UDP-sliding-window`** — Pipelined **Go-Back-N** (`W > 1`) using a 24-byte binary header with a 16-bit `WindowSize` field for TCP-style flow control (`effectiveWindow = min(senderWindow, receiverWindow)`), cumulative ACKs, and window retransmission.
- **`UDP-network-proxy`** — Live two-socket UDP bridge (`5001 <-> 5000`) simulating loss, latency, jitter/reordering, duplication, and 1-bit corruption on both `S->R` data and `R->S` ACK paths without changing sender/receiver code.

---

## System Architecture

```mermaid
flowchart LR
    subgraph SenderApp["Sender Module"]
        OUT["outbox/\n(Source Files)"] --> S["Sender\n(Default / Stop-and-Wait / Go-Back-N)"]
        SLOG["logs/sender.log"]
        S -.-> SLOG
    end

    subgraph ProxyApp["UDP-network-proxy (Optional Fault Simulator)"]
        P1["clientSocket\nPort 5001"] --> PR["NetworkRules\nloss · delay · jitter · dup · corrupt"]
        PR --> P2["serverSocket\nEphemeral Port"]
        P2 -. "ACK / NACK return path" .-> PR
        PR -.-> P1
        PLOG["logs/proxy-N.log\n(5 MB rotating)"]
        PR -.-> PLOG
    end

    subgraph ReceiverApp["Receiver Module"]
        R["Receiver\nPort 5000\n(Multi-Session by TransferId)"] --> PART["inbox/file.id.part\n(Temp Assembly)"]
        PART -- "SHA-256 MATCH" --> IN["inbox/file\n(Verified File)"]
        RLOG["logs/receiver.log"]
        R -.-> RLOG
    end

    S -- "Direct (Port 5000) or via Proxy (Port 5001)" --> P1
    P2 -- "UDP Datagrams (max 1048 B)" --> R
    R -. "ACK / NACK / FIN|ACK" .-> P2
```

---

## Tech Stack & APIs Used

| Category | Technology / API | Role in Project |
| --- | --- | --- |
| **Language** | **Java 21+** | Core implementation across all 7 independent modules |
| **Build Tool** | **Apache Maven 3.9+** | Independent module builds (`pom.xml`) and executable JAR packaging |
| **Networking** | `java.net.DatagramSocket`, `DatagramPacket` | Connectionless UDP I/O, `SO_TIMEOUT` timers, ephemeral & bound ports |
| **Binary Framing** | `java.nio.ByteBuffer` | Big-Endian 24-byte aligned binary header & `StartMetadata` serialization |
| **Integrity** | `java.util.zip.CRC32`, `java.security.MessageDigest` | Per-datagram `CRC32` bit-error checks + end-to-end `SHA-256` file verification |
| **Concurrency** | `ScheduledExecutorService`, `AtomicLong`, `volatile` | Non-blocking delayed/duplicated packet dispatch & thread-safe proxy statistics |
| **File I/O** | `java.nio.file.Files`, `InputStream` / `OutputStream` | Constant-memory (`1 KB`) streaming chunk read/write & atomic `.part` promotion |
| **Inspection & IDE** | **Wireshark**, **IntelliJ IDEA** | Live loopback/LAN packet capture & pre-configured multi-module run toolbar |

---

## Protocol Comparison

| Capability | `UDP-default` | `UDP-stop-and-wait` | `UDP-sliding-window` (Go-Back-N) |
| --- | --- | --- | --- |
| **Header / Framing** | **1 B** type tag (`0x01` START, `0x02` DATA, `0x03` END) + `1024 B` (`1025 B`) | **24 B** binary header (no window field) + `<= 1024 B` (`1048 B`) | **24 B** binary header (with `WindowSize`) + `<= 1024 B` (`1048 B`) |
| **Window Size (`W`)** | Unthrottled (no window) | `1` (no window field in header) | Configurable (default `8`, live `/window <N>`) + Flow Control |
| **ACK Strategy** | None | Per-packet `ACK(seq)` | **Cumulative `ACK(k)`** (`<= k` confirmed at once) |
| **Timeout & Retransmit** | None | Single packet (`500 ms`, `5` retries + `2` restarts) | Single `base` timer → resend `[base..last]` (**Go-Back-N**) |
| **Bit-Error Detection** | OS UDP checksum only | Header + Payload **`CRC32`** + instant **`NACK`** | Header + Payload **`CRC32`** + instant **`NACK`** |
| **File Integrity** | None (prints local `SHA-256` for comparison only) | Local **`SHA-256`** check after immediate `FIN\|ACK` | Local **`SHA-256`** check after immediate `FIN\|ACK` |
| **Concurrent Clients** | Single stream | Multi-session `Map<TransferId, TransferSession>` | Multi-session `Map<TransferId, TransferSession>` |
| **Idle & Abort Cleanup** | None | `FIN\|ERR` Abort + per-session `10 s` idle timeout | `FIN\|ERR` Abort + per-session `10 s` idle timeout |
| **Exception Layer** | Centralized `exception/` | Centralized `exception/` (`ErrorCode`, `UDPException`) | Centralized `exception/` (`ErrorCode`, `UDPException`) |

---

## Custom 24-Byte Binary Header

Both **Stop-and-Wait** and **Go-Back-N** use a fixed **24-byte (64-bit aligned, Big-Endian) header** (`24 B header + 1024 B chunk = 1048 B`, divisible by 8 and well below the `1500 B` Ethernet MTU), differing only in bytes `15..19`:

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

### Bitmask `Flags` (TCP-Style 0/1 Bits)

| Flag Combination | Hex | Direction | Purpose |
| --- | --- | --- | --- |
| `START` | `0x01` | S → R | Transfer metadata (`fileSize`, `totalDataPackets`, `32 B SHA-256`, `fileName`) |
| `START \| ACK` | `0x09` | R → S | Transfer accepted (carries receiver's advertised `WindowSize` in Go-Back-N) |
| `DATA` | `0x02` | S → R | Intermediate file segment (`1024 B`) |
| `DATA \| FIN` | `0x06` | S → R | Final segment + finish (**piggybacking** — saves 1 packet & 1 RTT) |
| `FIN` | `0x04` | S → R | Empty (`0 B`) file completion without `DATA` flag |
| `ACK` | `0x08` | R → S | Segment acknowledgment (cumulative in Go-Back-N) |
| `ACK \| ERR` | `0x18` | R → S | **`NACK`** — `CRC32` mismatch detected; triggers immediate retransmission |
| `FIN \| ACK` | `0x0C` | R → S | Immediate end-of-transfer ACK (network decoupled from local disk `SHA-256`) |
| `FIN \| ERR` | `0x14` | S → R | **`Abort`** — sender canceled/interrupted transfer; deletes `.part` immediately |

See [`documentation/protocol-design.md`](documentation/protocol-design.md) for the complete specification.

---

## How the Protocols Work (Visual Flow)

```mermaid
sequenceDiagram
    participant S as Sender
    participant P as Proxy / Network
    participant R as Receiver

    Note over S,R: Handshake & Flow Control Negotiation
    S->>R: START (id, seq=0, win=8, fileName, fileSize, SHA-256)
    R->>S: START|ACK (id, ack=0, win=16)

    Note over S,R: Go-Back-N Pipelining & Cumulative ACK
    S->>R: DATA (seq=1)
    S->>P: DATA (seq=2)
    P--xR: [DROP]
    S->>R: DATA (seq=3)
    R->>S: ACK (ack=1)
    Note over R: seq=3 out-of-order -> discard, send cumulative ACK(1)
    R->>S: ACK (ack=1)
    Note over S: base=2 timer expires -> Go-Back-N resends [2..3]
    S->>R: DATA (seq=2)
    S->>R: DATA (seq=3)
    R->>S: ACK (ack=2)
    R->>S: ACK (ack=3)

    Note over S,R: Bit Corruption (CRC32 + Instant NACK)
    S->>P: DATA (seq=4)
    P->>R: DATA (seq=4) [1 bit flipped]
    Note over R: CRC32 mismatch -> send NACK immediately
    R->>S: NACK (ACK|ERR, ack=4)
    S->>R: DATA (seq=4) [clean]
    R->>S: ACK (ack=4)

    Note over S,R: Piggybacked Finish & Local SHA-256
    S->>R: DATA|FIN (seq=N)
    R->>S: FIN|ACK (ack=N)
    Note over R: Flush .part -> SHA-256 MATCH -> move to inbox/file
```

---

## Repository Structure

Each application is an **independent Maven project** with isolated `outbox/` (files to send), `inbox/` (verified received files), and `logs/` directories:

```text
cn-reliable-udp-project/
├── UDP-default/
│   ├── sender/                 # com.udpprojects.udpdefault.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.udpdefault.receiver (inbox/, logs/)
├── UDP-stop-and-wait/
│   ├── sender/                 # com.udpprojects.stopandwait.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.stopandwait.receiver (inbox/, logs/)
├── UDP-sliding-window/
│   ├── sender/                 # com.udpprojects.slidingwindow.sender   (outbox/, logs/)
│   └── receiver/               # com.udpprojects.slidingwindow.receiver (inbox/, logs/)
├── UDP-network-proxy/          # com.udpprojects.proxy                  (logs/ 5 MB rotating)
├── documentation/
│   ├── protocol-design.md      # 24-byte header spec & protocol rules
│   ├── test-plan.md            # Test scenarios & comparison tables
│   └── results/                # Wireshark captures (.pcapng) & evidence
├── .idea/runConfigurations/    # 10 ready-to-click IntelliJ run configurations
└── README.md
```

<details>
<summary><strong>Standard Layered Package Organization (Click to expand)</strong></summary>

```text
src/main/java/com/udpprojects/<module>/<role>/
├── Main.java          # Entry point, CLI argument parsing, interactive console & shutdown hook
├── config/            # UDPConfig / ProxyConfig (immutable settings & validation)
├── protocol/          # Framing/Codec (1 B tag in Default; 24 B header + CRC32 in SAW/GBN; SlidingWindow in GBN)
├── network/           # UDPSocketManager, ReceivedDatagram (receivers)
├── io/                # HashUtil (SHA-256), FileAssembler (.part assembly in SAW/GBN)
├── core/              # Default/StopAndWait/GoBackN Sender & Receiver, TransferSession, UdpProxy
├── exception/         # ErrorCode, UDPException, CorruptPacketException, ExceptionHandler
└── logging/           # UDPLogger / ProxyLogger (timestamped console + file logs)
```

</details>

---

## Setup & Running

### Prerequisites
- **JDK 21+** (`java -version`)
- **Apache Maven 3.9+** (`mvn -version`) or **IntelliJ IDEA** (bundled Maven)
- **Wireshark** *(optional, for packet analysis)*

### Option 1 — IntelliJ IDEA (Recommended)
Open the repository root in IntelliJ IDEA. All 7 modules and **10 toolbar Run Configurations** load automatically:

<details>
<summary><strong>View All 10 Pre-Configured Run Configurations</strong></summary>

| Run Configuration | Default Target / Port | Description |
| --- | --- | --- |
| `00 - UDP Network Proxy` | Listen `5001` → `localhost:5000` | Bidirectional fault-injection proxy |
| `01 - UDP Default - Receiver` | Listen `5000` | Plain UDP receiver |
| `01 - UDP Default - Sender` | `localhost:5000` | Plain UDP sender (direct) |
| `01 - UDP Default - Sender (via Proxy 5001)` | `localhost:5001` | Plain UDP sender via Proxy |
| `02 - Stop-and-Wait - Receiver` | Listen `5000` | Stop-and-Wait receiver |
| `02 - Stop-and-Wait - Sender` | `localhost:5000` | Stop-and-Wait sender (direct) |
| `02 - Stop-and-Wait - Sender (via Proxy 5001)` | `localhost:5001` | Stop-and-Wait sender via Proxy |
| `03 - Sliding Window - Receiver` | Listen `5000` (`win=16`) | Go-Back-N receiver |
| `03 - Sliding Window - Sender` | `localhost:5000` (`win=8`) | Go-Back-N sender (direct) |
| `03 - Sliding Window - Sender (via Proxy 5001)` | `localhost:5001` (`win=8`) | Go-Back-N sender via Proxy |

</details>

### Option 2 — Build & Run from Terminal (Maven)

<details>
<summary><strong>View Maven Build & CLI Execution Commands</strong></summary>

```bash
# 1. UDP Default
cd UDP-default/receiver && mvn package
java -jar target/udp-default-receiver-1.0.0-SNAPSHOT.jar 5000

cd UDP-default/sender && mvn package
java -jar target/udp-default-sender-1.0.0-SNAPSHOT.jar localhost 5000

# 2. UDP Stop-and-Wait (Sender args: [host] [port] [timeoutMs])
cd UDP-stop-and-wait/receiver && mvn package
java -jar target/udp-stop-and-wait-receiver-1.0.0-SNAPSHOT.jar 5000

cd UDP-stop-and-wait/sender && mvn package
java -jar target/udp-stop-and-wait-sender-1.0.0-SNAPSHOT.jar localhost 5000 500

# 3. UDP Sliding Window / Go-Back-N
#    Receiver args: [port] [advertisedWindow]
#    Sender args:   [host] [port] [windowSize] [timeoutMs]
cd UDP-sliding-window/receiver && mvn package
java -jar target/udp-sliding-window-receiver-1.0.0-SNAPSHOT.jar 5000 16

cd UDP-sliding-window/sender && mvn package
java -jar target/udp-sliding-window-sender-1.0.0-SNAPSHOT.jar localhost 5000 8 500

# 4. UDP Network Proxy (args: [listenPort] [targetHost] [targetPort])
cd UDP-network-proxy && mvn package
java -jar target/udp-network-proxy-1.0.0-SNAPSHOT.jar 5001 localhost 5000
```

</details>

### Interactive Sender Commands
All three senders share the same file-transfer CLI (place source files inside `<module>/sender/outbox/`):

| Command | Available In | Action |
| --- | --- | --- |
| `/list` | All Senders (`udp>`, `saw>`, `gbn>`) | List available files in `outbox/` |
| `/file <filename>` | All Senders (`udp>`, `saw>`, `gbn>`) | Send a file from `outbox/` (or an absolute path) |
| `/window <1-65535>` | Go-Back-N Sender (`gbn>`) | Change sender window size live (e.g. `/window 4`, `/window 16`) |
| `/exit` | All Senders (`udp>`, `saw>`, `gbn>`) | Close cleanly |

---

## Fault-Injection Testing (UDP Proxy)

Run any protocol through **`UDP-network-proxy`** to test `0%`, `5%`, `10%` loss, latency, jitter, duplication, or `CRC32` + `NACK` corruption:

1. Start **Receiver** (`port 5000`).
2. Start **`00 - UDP Network Proxy`** (`5001 → localhost:5000`) and apply live rules:
   ```text
   proxy> verbose off
   proxy> loss 10
   proxy> delay 20
   proxy> corrupt 5
   ```
3. Start **Sender (via Proxy 5001)** and transfer a file:
   ```text
   gbn> /file sample.bin
   ```
4. Inspect live stats in Proxy (`stats`), and check Sender/Receiver logs for **duration, effective throughput (`KB/s`), retransmissions, Go-Back-N events, NACKs, duplicates, and `SHA-256 MATCH`**.

| Proxy Command | Effect |
| --- | --- |
| `loss <0-100>` | Drop percentage on both `S->R` and `R->S` packets |
| `delay <ms>` | Fixed artificial latency (ms) |
| `jitter <ms>` | Random extra delay (`0..jitter` ms) causing packet reordering |
| `dup <0-100>` | Duplicate packet percentage |
| `corrupt <0-100>` | Flip 1 random bit in packet payload/header (triggers `CRC32` + `NACK`) |
| `verbose on\|off` | Toggle per-packet console logging (`off` recommended for large files) |
| `rules` / `stats` / `reset` / `clear` / `exit` | Inspect/reset counters, clear console, or stop proxy |

---

## Testing Across Two Computers (LAN)

1. Find the Receiver machine's LAN IP (e.g. `192.168.1.42`) and allow UDP port `5000` through its firewall.
2. Start **Receiver** on Computer B:
   ```bash
   java -jar target/udp-sliding-window-receiver-1.0.0-SNAPSHOT.jar 5000 16
   ```
3. Start **Sender** on Computer A targeting Computer B's IP:
   ```bash
   java -jar target/udp-sliding-window-sender-1.0.0-SNAPSHOT.jar 192.168.1.42 5000 8 500
   ```

---

## Wireshark Capture Guide

| Setup | Interface | Display Filter |
| --- | --- | --- |
| Local (`localhost`) direct | `Loopback: lo0` (macOS) / `Npcap Loopback` (Windows) | `udp.port == 5000` |
| Local (`localhost`) via Proxy | `Loopback: lo0` (macOS) / `Npcap Loopback` (Windows) | `udp.port == 5001 \|\| udp.port == 5000` |
| Two computers (LAN) | Active `Wi-Fi (en0)` / `Ethernet` | `udp.port == 5000` |

Save `.pcapng` captures and screenshots under [`documentation/results/`](documentation/results/).
