package com.udpprojects.proxy;

import com.udpprojects.proxy.config.ProxyConfig;
import com.udpprojects.proxy.core.NetworkRules;
import com.udpprojects.proxy.core.ProxyStats;
import com.udpprojects.proxy.core.UdpProxy;
import com.udpprojects.proxy.logging.ProxyLogger;

import java.io.IOException;
import java.util.Scanner;
import java.util.concurrent.atomic.AtomicBoolean;

public class Main {

    public static void main(String[] args) {
        ProxyConfig config;
        try {
            config = ProxyConfig.fromArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Configuration error: " + e.getMessage());
            System.err.println("Usage: [listenPort] [targetHost] [targetPort]  (default: 5001 localhost 5000)");
            return;
        }

        NetworkRules rules = new NetworkRules();
        ProxyStats stats = new ProxyStats();
        AtomicBoolean stoppedCleanly = new AtomicBoolean(false);

        try (ProxyLogger logger = new ProxyLogger(config.getLogsDir(), "proxy.log");
             UdpProxy proxy = new UdpProxy(config, rules, stats, logger);
             Scanner scanner = new Scanner(System.in)) {

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                if (!stoppedCleanly.get()) {
                    logger.info("Final stats: " + stats.summary());
                    proxy.close();
                }
            }));

            proxy.start();
            printHelp();

            while (true) {
                System.out.print("proxy> ");
                if (!scanner.hasNextLine()) {
                    break;
                }

                String line = scanner.nextLine().trim();
                if (line.isEmpty()) {
                    continue;
                }
                if (line.equalsIgnoreCase("exit") || line.equalsIgnoreCase("/exit")) {
                    stoppedCleanly.set(true);
                    logger.info("Final stats: " + stats.summary());
                    logger.info("UDP Proxy stopped by user.");
                    break;
                }

                handleCommand(line, config, proxy, rules, stats, logger);
            }

        } catch (IOException e) {
            System.err.println("UDP Proxy Error: " + e.getMessage());
        }
    }

    private static void handleCommand(
            String line,
            ProxyConfig config,
            UdpProxy proxy,
            NetworkRules rules,
            ProxyStats stats,
            ProxyLogger logger
    ) {
        String[] parts = line.split("\\s+");
        String cmd = parts[0].toLowerCase();

        try {
            switch (cmd) {
                case "loss" -> {
                    requireArg(parts, "Usage: loss <0-100>  (example: loss 10)");
                    rules.setLossPercent(Double.parseDouble(parts[1]));
                    logger.info("Rules updated: " + rules.summary());
                }
                case "delay" -> {
                    requireArg(parts, "Usage: delay <ms>  (example: delay 80)");
                    rules.setDelayMs(Long.parseLong(parts[1]));
                    logger.info("Rules updated: " + rules.summary());
                }
                case "jitter" -> {
                    requireArg(parts, "Usage: jitter <ms>  (example: jitter 30)");
                    rules.setJitterMs(Long.parseLong(parts[1]));
                    logger.info("Rules updated: " + rules.summary());
                }
                case "dup" -> {
                    requireArg(parts, "Usage: dup <0-100>  (example: dup 5)");
                    rules.setDuplicatePercent(Double.parseDouble(parts[1]));
                    logger.info("Rules updated: " + rules.summary());
                }
                case "corrupt" -> {
                    requireArg(parts, "Usage: corrupt <0-100>  (example: corrupt 10)");
                    rules.setCorruptPercent(Double.parseDouble(parts[1]));
                    logger.info("Rules updated: " + rules.summary());
                }
                case "verbose" -> {
                    requireArg(parts, "Usage: verbose <on|off>");
                    if (parts[1].equalsIgnoreCase("on")) {
                        rules.setVerbose(true);
                    } else if (parts[1].equalsIgnoreCase("off")) {
                        rules.setVerbose(false);
                    } else {
                        throw new IllegalArgumentException("Usage: verbose <on|off>");
                    }
                    logger.info("Rules updated: " + rules.summary());
                }
                case "rules" -> logger.info("Active rules: " + rules.summary());
                case "stats" -> logger.info("Stats: " + stats.summary());
                case "reset" -> {
                    if (parts.length >= 2 && parts[1].equalsIgnoreCase("stats")) {
                        stats.reset();
                        logger.info("Stats reset: " + stats.summary());
                    } else {
                        rules.reset();
                        stats.reset();
                        logger.info("Rules reset: " + rules.summary());
                        logger.info("Stats reset: " + stats.summary());
                    }
                }
                case "clear", "cls" -> clearScreen(config, proxy, rules, stats);
                case "help" -> printHelp();
                default -> logger.warn("Unknown command: '" + line + "'. Type 'help' to see commands.");
            }
        } catch (IllegalArgumentException e) {
            logger.warn(e.getMessage());
        }
    }

    private static void clearScreen(ProxyConfig config, UdpProxy proxy, NetworkRules rules, ProxyStats stats) {
        System.out.print("\033[H\033[2J");
        System.out.print("\n".repeat(40));
        System.out.println("============================================================");
        System.out.printf(
                "UDP Network Proxy | listen=%d <-> internal=%d -> target=%s:%d%n",
                proxy.getListenPort(),
                proxy.getInternalPort(),
                config.getTargetHost(),
                config.getTargetPort()
        );
        System.out.println("Rules: " + rules.summary());
        System.out.println("Stats: " + stats.summary());
        System.out.println("============================================================");
        printHelp();
        System.out.flush();
    }

    private static void requireArg(String[] parts, String usage) {
        if (parts.length < 2) {
            throw new IllegalArgumentException(usage);
        }
    }

    private static void printHelp() {
        System.out.println("Commands:");
        System.out.println("  loss <0-100>    Set packet loss percentage (e.g. loss 10)");
        System.out.println("  delay <ms>      Set fixed packet delay in ms (e.g. delay 80)");
        System.out.println("  jitter <ms>     Set random extra delay in ms (can reorder packets)");
        System.out.println("  dup <0-100>     Set duplicate packet percentage (e.g. dup 5)");
        System.out.println("  corrupt <0-100> Set 1-bit packet corruption percentage (e.g. corrupt 10)");
        System.out.println("  verbose on|off  Toggle per-packet logging (turn off for huge files)");
        System.out.println("  rules           Show active rules");
        System.out.println("  stats           Show packet counters and observed loss %");
        System.out.println("  reset           Reset all rules (to 0) and packet counters ('reset stats' for counters only)");
        System.out.println("  clear           Clear console and show status + commands");
        System.out.println("  exit            Stop proxy");
    }
}
