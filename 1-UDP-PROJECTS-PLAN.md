# UDP Projects --- Development Plan

## 1. Project purpose

We will develop three independent Java applications to understand UDP
communication and compare ordinary UDP with reliability mechanisms
implemented at the application layer.

The three applications will be:

1.  **UDP Default** --- ordinary UDP communication without
    application-level acknowledgments or retransmission.
2.  **UDP Stop-and-Wait** --- reliable transfer using sequence numbers,
    ACKs, timeouts, and retransmissions.
3.  **UDP Sliding Window (Go-Back-N)** --- reliable transfer that allows
    multiple packets to be in flight before acknowledgments arrive.

The three implementations are kept separate so that their behavior can
be tested and compared independently.

> Course requirement note: The assignment describes Reliable File
> Transfer over UDP and asks for Stop-and-Wait first, followed by a
> sliding-window protocol such as Go-Back-N or Selective Repeat. We are
> organizing these as three separate learning implementations: Default
> UDP, Stop-and-Wait, and Sliding Window. The final submission must
> demonstrate that the reliable-transfer requirements are covered across
> the implementations.

## 2. Main directory structure

``` text
UDP-PROJECTS/
│
├── 01-udp-default/
│   ├── sender/
│   └── receiver/
│
├── 02-udp-stop-and-wait/
│   ├── sender/
│   └── receiver/
│
├── 03-udp-sliding-window/
│   ├── sender/
│   └── receiver/
│
├── documentation/
│   ├── project-plan.md
│   ├── protocol-design.md
│   ├── test-plan.md
│   └── results/
│
└── README.md
```

Each `sender` and `receiver` directory will be an independent Java/Maven
project. Each will have its own `pom.xml` and `src/main/java` structure.
We will use the existing directories rather than create duplicate
folders.

## 3. Application 1 --- UDP Default

### Goal

Understand and demonstrate how ordinary UDP communication works before
adding reliability features.

### Sender responsibilities

-   Create a `DatagramSocket`.
-   Read or prepare a message/file data.
-   Create a `DatagramPacket`.
-   Send the datagram to the receiver's IP address and port.
-   Display basic send information.

### Receiver responsibilities

-   Bind a `DatagramSocket` to a port.
-   Wait for incoming datagrams.
-   Read the received data and sender information.
-   Display the received message.
-   Continue receiving until the user stops the application.

### Topics to learn and demonstrate

-   UDP and connectionless communication
-   `DatagramSocket`
-   `DatagramPacket`
-   IP address and port numbers
-   UDP payload versus UDP header
-   Encapsulation and decapsulation
-   Port-based delivery (multiplexing/demultiplexing)
-   UDP socket queues at a conceptual level
-   UDP checksum and error-detection concepts
-   Packet capture with Wireshark

### Deliberately not implemented

-   Application-level ACK
-   Timeout-based retransmission
-   Sequence-number-based ordering
-   Guaranteed delivery

This baseline lets us observe that ordinary UDP does not itself
guarantee delivery, ordering, or duplicate protection.

## 4. Application 2 --- UDP Stop-and-Wait

### Goal

Add reliability at the application layer while sending one data packet
at a time.

### Sender responsibilities

-   Read a file and divide it into data segments.
-   Assign a transfer ID and sequence number.
-   Send one segment.
-   Wait for its ACK.
-   Start a timeout while waiting.
-   Retransmit when the ACK does not arrive before the timeout.
-   Stop after a defined retry limit and report failure clearly.

### Receiver responsibilities

-   Receive and validate packet metadata.
-   Identify the transfer using its transfer ID.
-   Check the expected sequence number.
-   Avoid writing duplicate data more than once.
-   Write accepted data in the correct order.
-   Send the appropriate ACK.
-   Detect transfer completion and verify the reconstructed file.

### Main concepts

-   Packet format
-   Transfer ID
-   Sequence number
-   ACK
-   Timeout
-   Retransmission
-   Duplicate packet handling
-   End-of-transfer handling
-   SHA-256 file-integrity verification

## 5. Application 3 --- UDP Sliding Window (Go-Back-N)

### Goal

Improve transfer efficiency by allowing several packets to be sent
before waiting for all acknowledgments.

### Sender responsibilities

-   Divide the file into numbered segments.
-   Maintain a sending window.
-   Send packets while the window has available space.
-   Process ACKs and move the window forward.
-   Track timeout behavior.
-   On timeout, retransmit the unacknowledged packet range according to
    Go-Back-N.

### Receiver responsibilities

-   Track the next expected sequence number.
-   Accept in-order packets.
-   Discard out-of-order packets according to Go-Back-N behavior.
-   Send cumulative acknowledgments.
-   Write accepted data in the correct order.
-   Detect completion and verify the reconstructed file.

### Main concepts

-   Sliding window
-   Window size
-   Cumulative ACK
-   Sequence-number tracking
-   Go-Back-N retransmission
-   Throughput and protocol efficiency

## 6. Suggested Java class organization

The exact class list will be refined as we design each application. We
will keep responsibilities separate instead of putting all logic in
`Main.java`.

### Default UDP --- Sender

-   `Main`: starts the sender application.
-   `Sender`: coordinates sending.
-   `UDPSocketManager`: owns and manages the UDP socket.
-   `UDPConfig`: stores address and port configuration.

### Default UDP --- Receiver

-   `Main`: starts the receiver application.
-   `Receiver`: coordinates receiving.
-   `UDPSocketManager`: owns and manages the UDP socket.
-   `UDPConfig`: stores address and port configuration.

### Stop-and-Wait --- Sender

-   `Main`
-   `Sender`
-   `PacketBuilder`
-   `AckHandler`
-   `TimeoutManager`
-   `RetransmissionManager`
-   `UDPConfig`

### Stop-and-Wait --- Receiver

-   `Main`
-   `Receiver`
-   `PacketHandler`
-   `AckSender`
-   `FileAssembler`
-   `UDPConfig`

### Sliding Window --- Sender

-   `Main`
-   `Sender`
-   `SlidingWindow`
-   `PacketBuilder`
-   `AckHandler`
-   `TimeoutManager`
-   `UDPConfig`

### Sliding Window --- Receiver

-   `Main`
-   `Receiver`
-   `PacketHandler`
-   `AckSender`
-   `ReceiverWindow` or `ExpectedSequenceTracker`
-   `FileAssembler`
-   `UDPConfig`

These are proposed responsibilities, not a requirement to create every
class immediately. We will add classes when their purpose is understood
and needed.

## 7. Development stages

### Stage 0 --- Project setup

-   Keep the three top-level application folders.
-   Make each sender and receiver an independent Java/Maven project.
-   Create package and class skeletons.
-   Confirm that all six applications can be built independently.

### Stage 1 --- Learn UDP fundamentals

-   Study UDP datagrams and connectionless communication.
-   Understand `DatagramSocket` and `DatagramPacket`.
-   Understand IP addresses, ports, send, and receive.
-   Review the lecture slides: UDP header, encapsulation/decapsulation,
    queueing, multiplexing/demultiplexing, and error control.

### Stage 2 --- Implement Default UDP

-   Implement a basic sender and receiver.
-   Send text messages first.
-   Test multiple messages and different ports.
-   Capture packets in Wireshark.
-   Observe behavior under packet loss without adding reliability.

### Stage 3 --- Design the reliable-transfer packet format

-   Define transfer ID and sequence number fields.
-   Define data, ACK, and completion message types.
-   Decide how the final segment and transfer completion are
    represented.
-   Document the packet format before implementation.

### Stage 4 --- Implement Stop-and-Wait

-   Add file segmentation and reassembly.
-   Add ACK handling.
-   Add timeout and retransmission.
-   Handle duplicate packets and receiver unavailability.
-   Verify the final file using SHA-256.

### Stage 5 --- Implement Go-Back-N

-   Add sender and receiver sequence tracking.
-   Add configurable window size.
-   Add cumulative ACK handling.
-   Implement Go-Back-N retransmission after timeout.
-   Verify file reconstruction and SHA-256 integrity.

### Stage 6 --- Testing and comparison

-   Test multiple file sizes.
-   Test artificial packet-loss rates of 0%, 5%, and 10%.
-   Repeat tests under comparable conditions.
-   Record total transfer time, effective throughput, and retransmission
    count.
-   Compare Default UDP, Stop-and-Wait, and Go-Back-N where the
    measurements are meaningful.

## 8. Testing plan

For each test, record: - Initial conditions - File size - Packet size
and relevant configuration - Packet-loss rate - Steps performed -
Expected result - Observed result - Transfer duration - Number of
retransmissions, where applicable - Integrity result

Required packet-loss levels for the reliable-transfer comparison: - 0% -
5% - 10%

Also test: - Small and large files - Receiver not running or becoming
unreachable - Duplicate or delayed packets - Interrupted transfers -
Correct output-file reconstruction

Use the same test files and comparable conditions when comparing
protocols.

## 9. Measurements and comparison

The report should include:

  -----------------------------------------------------------------------
  Measurement                         Meaning
  ----------------------------------- -----------------------------------
  Transfer time                       Time from transfer start to
                                      completion

  Effective throughput                Successfully delivered application
                                      data divided by transfer time

  Retransmission count                Number of data-packet
                                      retransmissions

  Integrity                           Whether sender and receiver SHA-256
                                      digests match

  Packet loss                         Configured and, where measurable,
                                      observed loss
  -----------------------------------------------------------------------

Do not assume one protocol is always faster. Explain results using the
actual test conditions, ACK behavior, timeout choices, window size, and
packet loss.

## 10. Final deliverables

-   Source code for all six applications
-   Build and run instructions
-   Packet-format and design documentation
-   Test scenarios and measurement tables
-   Wireshark captures or relevant screenshots/logs
-   Comparison and analysis
-   Contribution statement for group members
-   Final report of approximately 6--10 pages, excluding appendices
-   Live demonstration of normal operation, at least one error scenario,
    and an interpretation of a measurement

The course brief specifies a presentation of approximately 10--15
minutes during 16--23 December 2026. Screenshots alone are not
sufficient; the application must be run during the demonstration.

## 11. How we will work

We will follow this learning cycle for each feature:

1.  **Understand:** explain the networking concept and why it is needed.
2.  **Design:** decide which class owns the responsibility.
3.  **Implement:** write the code in small steps.
4.  **Test:** run the sender and receiver and check the behavior.
5.  **Analyze:** inspect logs and packets, then document what happened.

We will not write the entire application in one class or paste a
complete solution at once. We will build the system incrementally and
make sure we can explain every important design decision.
