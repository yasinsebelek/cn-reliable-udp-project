package com.udpprojects.proxy.core;

import com.udpprojects.proxy.config.ProxyConfig;
import com.udpprojects.proxy.logging.ProxyLogger;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.SocketException;
import java.util.Arrays;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

public class UdpProxy implements AutoCloseable {

    private final ProxyConfig config;
    private final NetworkRules rules;
    private final ProxyStats stats;
    private final ProxyLogger logger;

    private final DatagramSocket clientSocket;
    private final DatagramSocket serverSocket;
    private final SocketAddress receiverAddress;
    private final ScheduledExecutorService scheduler;

    private volatile SocketAddress lastSenderAddress;
    private volatile boolean running;

    public UdpProxy(ProxyConfig config,
                    NetworkRules rules,
                    ProxyStats stats,
                    ProxyLogger logger)
            throws SocketException {
        this.config = config;
        this.rules = rules;
        this.stats = stats;
        this.logger = logger;

        this.clientSocket = new DatagramSocket(config.getListenPort());
        this.serverSocket = new DatagramSocket();
        this.receiverAddress = new InetSocketAddress(config.getTargetHost(), config.getTargetPort());
        this.scheduler = Executors.newSingleThreadScheduledExecutor();
    }

    public void start() {
        running = true;

        Thread senderToReceiverThread = new Thread(this::forwardSenderToReceiver, "proxy-sender-to-receiver");
        Thread receiverToSenderThread = new Thread(this::forwardReceiverToSender, "proxy-receiver-to-sender");
        senderToReceiverThread.start();
        receiverToSenderThread.start();

        logger.info(String.format(
                "UDP Proxy started: listenPort=%d (for Sender) <-> internalPort=%d -> target=%s:%d | %s",
                clientSocket.getLocalPort(),
                serverSocket.getLocalPort(),
                config.getTargetHost(),
                config.getTargetPort(),
                rules.summary()
        ));
    }

    public int getListenPort() {
        return clientSocket.getLocalPort();
    }

    public int getInternalPort() {
        return serverSocket.getLocalPort();
    }

    private void forwardSenderToReceiver() {
        byte[] buffer = new byte[config.getBufferSize()];
        DatagramPacket incoming = new DatagramPacket(buffer, buffer.length);

        while (running) {
            incoming.setLength(buffer.length);
            try {
                clientSocket.receive(incoming);
            } catch (SocketException e) {
                if (!running || clientSocket.isClosed()) {
                    break;
                }
                logger.error("Sender->Receiver socket error: " + e.getMessage());
                continue;
            } catch (IOException e) {
                logger.error("Sender->Receiver receive error: " + e.getMessage());
                continue;
            }

            lastSenderAddress = incoming.getSocketAddress();
            byte[] payloadCopy = Arrays.copyOfRange(
                    incoming.getData(),
                    incoming.getOffset(),
                    incoming.getOffset() + incoming.getLength()
            );

            processPacket("S->R", payloadCopy, serverSocket, receiverAddress);
        }
    }

    private void forwardReceiverToSender() {
        byte[] buffer = new byte[config.getBufferSize()];
        DatagramPacket incoming = new DatagramPacket(buffer, buffer.length);

        while (running) {
            incoming.setLength(buffer.length);
            try {
                serverSocket.receive(incoming);
            } catch (SocketException e) {
                if (!running || serverSocket.isClosed()) {
                    break;
                }
                logger.error("Receiver->Sender socket error: " + e.getMessage());
                continue;
            } catch (IOException e) {
                logger.error("Receiver->Sender receive error: " + e.getMessage());
                continue;
            }

            SocketAddress senderTarget = lastSenderAddress;
            if (senderTarget == null) {
                logger.warn("[R->S] Received packet from Receiver before any Sender connected; ignored.");
                continue;
            }

            byte[] payloadCopy = Arrays.copyOfRange(
                    incoming.getData(),
                    incoming.getOffset(),
                    incoming.getOffset() + incoming.getLength()
            );

            processPacket("R->S", payloadCopy, clientSocket, senderTarget);
        }
    }

    private void processPacket(String direction, byte[] payload, DatagramSocket outSocket, SocketAddress destination) {
        stats.recordReceived();
        ThreadLocalRandom random = ThreadLocalRandom.current();

        if (shouldTrigger(random, rules.getLossPercent())) {
            stats.recordDropped();
            if (rules.isVerbose()) {
                logger.info(String.format("[%s] [DROP] %d bytes -> %s", direction, payload.length, destination));
            }
            return;
        }

        long totalDelayMs = computeDelayMs(random);
        if (totalDelayMs > 0) {
            stats.recordDelayed();
        }

        int corruptedByteIndex = -1;
        if (payload.length > 0 && shouldTrigger(random, rules.getCorruptPercent())) {
            corruptedByteIndex = random.nextInt(payload.length);
            int bitMask = 1 << random.nextInt(8);
            payload[corruptedByteIndex] ^= (byte) bitMask;
            stats.recordCorrupted();
        }

        boolean duplicate = shouldTrigger(random, rules.getDuplicatePercent());
        if (duplicate) {
            stats.recordDuplicated();
        }

        dispatch(direction, payload, outSocket, destination, totalDelayMs, false, corruptedByteIndex);

        if (duplicate) {
            long duplicateDelayMs = totalDelayMs + 5 + random.nextLong(15);
            dispatch(direction, payload, outSocket, destination, duplicateDelayMs, true, corruptedByteIndex);
        }
    }

    private void dispatch(
            String direction,
            byte[] payload,
            DatagramSocket outSocket,
            SocketAddress destination,
            long delayMs,
            boolean isDuplicate,
            int corruptedByteIndex
    ) {
        Runnable sendTask = () -> {
            if (!running || outSocket.isClosed()) {
                return;
            }
            try {
                DatagramPacket outPacket = new DatagramPacket(payload, payload.length, destination);
                outSocket.send(outPacket);
                stats.recordForwarded();

                if (rules.isVerbose()) {
                    String tag = buildActionTag(isDuplicate, delayMs, corruptedByteIndex);
                    logger.info(String.format("[%s] [%s] %d bytes -> %s", direction, tag, payload.length, destination));
                }
            } catch (IOException e) {
                if (running) {
                    logger.error("[" + direction + "] Forward failed: " + e.getMessage());
                }
            }
        };

        if (delayMs <= 0) {
            sendTask.run();
        } else {
            scheduler.schedule(sendTask, delayMs, TimeUnit.MILLISECONDS);
        }
    }

    private static String buildActionTag(boolean isDuplicate, long delayMs, int corruptedByteIndex) {
        StringBuilder tag = new StringBuilder();
        if (corruptedByteIndex >= 0) {
            tag.append("CORRUPT@").append(corruptedByteIndex);
        }
        if (isDuplicate) {
            if (!tag.isEmpty()) tag.append('+');
            tag.append("DUP");
        } else if (delayMs > 0) {
            if (!tag.isEmpty()) tag.append('+');
            tag.append("DELAY ").append(delayMs).append("ms");
        }
        return tag.isEmpty() ? "FWD" : tag.toString();
    }

    private long computeDelayMs(ThreadLocalRandom random) {
        long base = rules.getDelayMs();
        long jitter = rules.getJitterMs();
        long extra = jitter > 0 ? random.nextLong(jitter + 1) : 0;
        return base + extra;
    }

    private static boolean shouldTrigger(ThreadLocalRandom random, double percent) {
        if (percent <= 0.0) {
            return false;
        }
        if (percent >= 100.0) {
            return true;
        }
        return random.nextDouble(100.0) < percent;
    }

    @Override
    public void close() {
        running = false;
        if (!clientSocket.isClosed()) {
            clientSocket.close();
        }
        if (!serverSocket.isClosed()) {
            serverSocket.close();
        }
        scheduler.shutdownNow();
    }
}
