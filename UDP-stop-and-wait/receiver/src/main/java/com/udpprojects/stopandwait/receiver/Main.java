package com.udpprojects.stopandwait.receiver;

import com.udpprojects.stopandwait.receiver.config.UDPConfig;
import com.udpprojects.stopandwait.receiver.core.StopAndWaitReceiver;
import com.udpprojects.stopandwait.receiver.exception.ExceptionHandler;
import com.udpprojects.stopandwait.receiver.exception.UDPException;
import com.udpprojects.stopandwait.receiver.logging.UDPLogger;
import com.udpprojects.stopandwait.receiver.network.UDPSocketManager;

import java.io.IOException;

public class Main {

    public static void main(String[] args) {
        UDPConfig config;
        try {
            config = UDPConfig.fromArgs(args);
        } catch (UDPException e) {
            ExceptionHandler.handleStartup(e, "Usage: [port]  (default: 5000)");
            return;
        }

        try (UDPLogger logger = new UDPLogger(config.getLogsDir(), "receiver.log");
             UDPSocketManager socketManager = new UDPSocketManager(config);
             StopAndWaitReceiver receiver = new StopAndWaitReceiver(config, socketManager, logger)) {

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("UDP Stop-and-Wait Receiver stopping...");
                socketManager.close();
            }));

            logger.info(String.format(
                    "UDP Stop-and-Wait Receiver listening on port %d (concurrent sessions enabled, buffer=%d bytes, idleTimeout=%d ms, inbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getBufferSize(),
                    config.getIdleTimeoutMs(),
                    config.getInboxDir(),
                    logger.getLogFilePath()
            ));

            receiver.startListening();
            logger.info("UDP Stop-and-Wait Receiver stopped.");

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }
}
