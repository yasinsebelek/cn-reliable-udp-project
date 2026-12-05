package com.udpprojects.udpdefault.sender;

import com.udpprojects.udpdefault.sender.config.UDPConfig;
import com.udpprojects.udpdefault.sender.core.DefaultSender;
import com.udpprojects.udpdefault.sender.exception.ExceptionHandler;
import com.udpprojects.udpdefault.sender.exception.UDPException;
import com.udpprojects.udpdefault.sender.logging.UDPLogger;
import com.udpprojects.udpdefault.sender.network.UDPSocketManager;

import java.io.IOException;
import java.util.List;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) {
        UDPConfig config;
        try {
            config = UDPConfig.fromArgs(args);
        } catch (UDPException e) {
            ExceptionHandler.handleStartup(e, "Usage: [host] [port]  (default: localhost 5000)");
            return;
        }

        try (UDPLogger logger = new UDPLogger(config.getLogsDir(), "sender.log");
             UDPSocketManager socketManager = new UDPSocketManager(config);
             Scanner scanner = new Scanner(System.in)) {

            DefaultSender sender = new DefaultSender(config, socketManager, logger);

            Runtime.getRuntime().addShutdownHook(new Thread(socketManager::close));

            logger.info(String.format(
                    "UDP Default Sender started (localPort=%d -> target=%s:%d, chunk=%d B, plain unreliable UDP, outbox=\"%s/\", log=\"%s\")",
                    socketManager.getLocalPort(),
                    config.getReceiverIp(),
                    config.getReceiverPort(),
                    config.getChunkSize(),
                    config.getOutboxDir(),
                    logger.getLogFilePath()
            ));
            System.out.println("Commands:");
            System.out.println("  /file <filename>   Send a file over plain UDP from '" + config.getOutboxDir() + "/' (or a full path)");
            System.out.println("  /list              List files in '" + config.getOutboxDir() + "/'");
            System.out.println("  /exit              Quit");

            while (true) {
                System.out.print("udp> ");
                if (!scanner.hasNextLine()) {
                    break;
                }

                String input = scanner.nextLine().trim();
                if (input.isEmpty()) {
                    continue;
                }
                if (input.equalsIgnoreCase("/exit") || input.equalsIgnoreCase("exit")) {
                    logger.info("UDP Default Sender stopped by user.");
                    break;
                }

                handleInput(input, sender, config, logger);
            }

        } catch (UDPException | IOException e) {
            ExceptionHandler.handle(e, null);
        }
    }

    private static void handleInput(String input, DefaultSender sender, UDPConfig config, UDPLogger logger) {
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
