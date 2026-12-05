# UDP Projects

Three independent Java/Maven applications comparing ordinary UDP with application-layer reliable transfer protocols:

1. **UDP Default** (`UDP-default/sender`, `UDP-default/receiver`) — plain UDP datagram communication without reliability mechanisms.
2. **UDP Stop-and-Wait** (`UDP-stop-and-wait/sender`, `UDP-stop-and-wait/receiver`) — reliable file transfer using sequence numbers, ACKs, timeouts, retransmissions, and SHA-256 integrity checks.
3. **UDP Sliding Window / Go-Back-N** (`UDP-sliding-window/sender`, `UDP-sliding-window/receiver`) — reliable file transfer supporting multiple in-flight packets with cumulative ACKs and Go-Back-N retransmission.

## Directory Structure

```text
UDP-PROJECTS/
├── UDP-default/
│   ├── sender/          # com.udpprojects.udpdefault.sender   (outbox/)
│   └── receiver/        # com.udpprojects.udpdefault.receiver (inbox/)
├── UDP-stop-and-wait/
│   ├── sender/          # com.udpprojects.stopandwait.sender   (outbox/)
│   └── receiver/        # com.udpprojects.stopandwait.receiver (inbox/)
├── UDP-sliding-window/
│   ├── sender/          # com.udpprojects.slidingwindow.sender   (outbox/)
│   └── receiver/        # com.udpprojects.slidingwindow.receiver (inbox/)
├── documentation/
│   ├── protocol-design.md
│   ├── test-plan.md
│   └── results/
├── 1-UDP-PROJECTS-PLAN.md
└── README.md
```

### File Storage Convention

Each module has its own dedicated file directory so outgoing and received files never mix:

- **Sender (`outbox/`):** place files to be sent here (relative path: `outbox/<filename>`).
- **Receiver (`inbox/`):** received/reconstructed files are saved here (relative path: `inbox/<filename>`).

## Build & Run

Each `sender` and `receiver` folder is an independent Maven project targeting Java 21+:

```bash
cd UDP-default/receiver
mvn package
java -jar target/udp-default-receiver-1.0.0-SNAPSHOT.jar
```
