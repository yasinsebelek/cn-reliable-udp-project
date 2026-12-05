package com.udpprojects.slidingwindow.receiver.logging;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class UDPLogger implements AutoCloseable {

    private static final DateTimeFormatter TIMESTAMP_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss.SSS");

    private final Path logFilePath;
    private final BufferedWriter writer;
    private boolean closed;

    public UDPLogger(Path logsDir, String fileName) throws IOException {
        Files.createDirectories(logsDir);
        this.logFilePath = logsDir.resolve(fileName);
        this.writer = Files.newBufferedWriter(
                logFilePath,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        );
        writeLineToFile("=== Session started ===");
    }

    public Path getLogFilePath() {
        return logFilePath;
    }

    public synchronized void info(String message) {
        String formatted = format("INFO", message);
        System.out.println(formatted);
        writeLineToFile(formatted);
    }

    public synchronized void warn(String message) {
        String formatted = format("WARN", message);
        System.err.println(formatted);
        writeLineToFile(formatted);
    }

    public synchronized void error(String message) {
        String formatted = format("ERROR", message);
        System.err.println(formatted);
        writeLineToFile(formatted);
    }

    private String format(String level, String message) {
        return LocalDateTime.now().format(TIMESTAMP_FORMAT) + " [" + level + "] " + message;
    }

    private void writeLineToFile(String line) {
        if (closed) {
            return;
        }
        try {
            writer.write(line);
            writer.newLine();
            writer.flush();
        } catch (IOException e) {
            System.err.println("Failed to write to log file '" + logFilePath + "': " + e.getMessage());
        }
    }

    @Override
    public synchronized void close() throws IOException {
        if (closed) {
            return;
        }
        writeLineToFile("=== Session ended ===");
        closed = true;
        writer.close();
    }
}
