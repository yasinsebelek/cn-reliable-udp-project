package com.udpprojects.udpdefault.receiver;

import com.udpprojects.udpdefault.receiver.config.UDPConfig;
import com.udpprojects.udpdefault.receiver.core.Receiver;
import com.udpprojects.udpdefault.receiver.exception.ExceptionHandler;
import com.udpprojects.udpdefault.receiver.exception.UDPException;
import com.udpprojects.udpdefault.receiver.logging.UDPLogger;
import com.udpprojects.udpdefault.receiver.network.UDPSocketManager;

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
             Receiver receiver = new Receiver(config, socketManager, logger)) {

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("UDP Receiver stopping...");
                socketManager.close();
            }));

            logger.info(String.format(
                    "UDP Default Receiver is listening on port %d (buffer=%d bytes, inbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getBufferSize(),
                    config.getInboxDir(),
                    logger.getLogFilePath()
            ));

            receiver.startListening();
            logger.info("UDP Receiver stopped.");

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }
}
