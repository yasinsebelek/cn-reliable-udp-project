package com.udpprojects.slidingwindow.receiver;

import com.udpprojects.slidingwindow.receiver.config.UDPConfig;
import com.udpprojects.slidingwindow.receiver.core.GoBackNReceiver;
import com.udpprojects.slidingwindow.receiver.exception.ExceptionHandler;
import com.udpprojects.slidingwindow.receiver.exception.UDPException;
import com.udpprojects.slidingwindow.receiver.logging.UDPLogger;
import com.udpprojects.slidingwindow.receiver.network.UDPSocketManager;

import java.io.IOException;

public class Main {

    public static void main(String[] args) {
        UDPConfig config;
        try {
            config = UDPConfig.fromArgs(args);
        } catch (UDPException e) {
            ExceptionHandler.handleStartup(e, "Usage: [port] [advertisedWindow]  (default: 5000 16)");
            return;
        }

        try (UDPLogger logger = new UDPLogger(config.getLogsDir(), "receiver.log");
             UDPSocketManager socketManager = new UDPSocketManager(config);
             GoBackNReceiver receiver = new GoBackNReceiver(config, socketManager, logger)) {

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("UDP Sliding Window Receiver stopping...");
                socketManager.close();
            }));

            logger.info(String.format(
                    "UDP Sliding Window (Go-Back-N) Receiver listening on port %d (advertisedWindow=%d, concurrent sessions enabled, buffer=%d bytes, idleTimeout=%d ms, inbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getAdvertisedWindow(),
                    config.getBufferSize(),
                    config.getIdleTimeoutMs(),
                    config.getInboxDir(),
                    logger.getLogFilePath()
            ));

            receiver.startListening();
            logger.info("UDP Sliding Window Receiver stopped.");

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }
}
