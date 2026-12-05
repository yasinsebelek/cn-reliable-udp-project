# Test Plan

> To be updated and executed in Stage 6.

## 1. Test Environment & Conditions

- File sizes:
- Segment / packet size:
- Timeout & retry limit:
- Window size (Go-Back-N):
- Simulated packet-loss rates: `0%`, `5%`, `10%`

## 2. Scenarios

1. Normal transfer (small & large files)
2. Packet loss at `0%`, `5%`, and `10%`
3. Receiver not running / unreachable
4. Duplicate or delayed packets
5. Interrupted transfer
6. SHA-256 file integrity verification

## 3. Measurements

| Protocol | File Size | Loss Rate | Transfer Time | Effective Throughput | Retransmissions | SHA-256 Match |
| --- | --- | --- | --- | --- | --- | --- |
| Default UDP | | | | | N/A | |
| Stop-and-Wait | | | | | | |
| Go-Back-N | | | | | | |
