package com.udpprojects.stopandwait.sender;

import com.udpprojects.stopandwait.sender.config.UDPConfig;
import com.udpprojects.stopandwait.sender.core.StopAndWaitSender;
import com.udpprojects.stopandwait.sender.exception.ExceptionHandler;
import com.udpprojects.stopandwait.sender.exception.UDPException;
import com.udpprojects.stopandwait.sender.logging.UDPLogger;
import com.udpprojects.stopandwait.sender.network.UDPSocketManager;

import java.io.IOException;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) {
        UDPConfig config;
        try {
            config = UDPConfig.fromArgs(args);
        } catch (UDPException e) {
            ExceptionHandler.handleStartup(e, "Usage: [host] [port] [timeoutMs]  (default: localhost 5000 500)");
            return;
        }

        try (UDPLogger logger = new UDPLogger(config.getLogsDir(), "sender.log");
             UDPSocketManager socketManager = new UDPSocketManager(config);
             Scanner scanner = new Scanner(System.in)) {

            StopAndWaitSender sender = new StopAndWaitSender(config, socketManager, logger);

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                sender.abortActiveTransfer();
                socketManager.close();
            }));

            logger.info(String.format(
                    "UDP Stop-and-Wait Sender started (localPort=%d -> target=%s:%d, chunk=%d B, timeout=%d ms, maxRetries=%d, maxRestarts=%d, outbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getReceiverIp(),
                    config.getReceiverPort(),
                    config.getChunkSize(),
                    config.getTimeoutMs(),
                    config.getMaxRetries(),
                    config.getMaxRestarts(),
                    config.getOutboxDir(),
                    logger.getLogFilePath()
            ));
            System.out.println("Commands:");
            System.out.println("  /file <filename>   Send a file reliably from '" + config.getOutboxDir() + "/' (or a full path)");
            System.out.println("  /list              List files in '" + config.getOutboxDir() + "/'");
            System.out.println("  /exit              Quit");

            while (true) {
                System.out.print("saw> ");
                if (!scanner.hasNextLine()) {
                    break;
                }

                String input = scanner.nextLine().trim();
                if (input.isEmpty()) {
                    continue;
                }
                if (input.equalsIgnoreCase("/exit") || input.equalsIgnoreCase("exit")) {
                    logger.info("UDP Stop-and-Wait Sender stopped by user.");
                    break;
                }

                handleInput(input, sender, config, logger);
            }

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }

    private static void handleInput(String input, StopAndWaitSender sender, UDPConfig config, UDPLogger logger) {
        try {
            if (input.equalsIgnoreCase("/list") || input.equalsIgnoreCase("list")) {
                List<String> files = sender.listOutboxFiles();
                if (files.isEmpty()) {
                    logger.info("Outbox '" + config.getOutboxDir() + "/' is empty.");
                } else {
                    logger.info("Outbox '" + config.getOutboxDir() + "/' files: " + String.join(", ", files));
                }
                return;
            }

            if (input.startsWith("/file ")) {
                String fileName = input.substring("/file ".length()).trim();
                if (fileName.isEmpty()) {
                    logger.warn("Usage: /file <filename>");
                    return;
                }
                sender.sendFile(fileName);
                return;
            }

            logger.warn("Unknown command. Use '/list', '/file <filename>', or '/exit'.");
        } catch (UDPException e) {
            ExceptionHandler.handle(e, logger);
        }
    }
}
