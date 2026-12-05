package com.udpprojects.udpdefault.receiver;

import com.udpprojects.udpdefault.receiver.config.UDPConfig;
import com.udpprojects.udpdefault.receiver.core.DefaultReceiver;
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
             DefaultReceiver receiver = new DefaultReceiver(config, socketManager, logger)) {

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                logger.info("UDP Default Receiver stopping...");
                socketManager.close();
            }));

            logger.info(String.format(
                    "UDP Default Receiver listening on port %d (plain unreliable UDP, buffer=%d bytes, inbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getBufferSize(),
                    config.getInboxDir(),
                    logger.getLogFilePath()
            ));

            receiver.startListening();
            logger.info("UDP Default Receiver stopped.");

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }
}
